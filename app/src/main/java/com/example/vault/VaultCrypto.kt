package com.example.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class SegmentedFileHeader(
  val chunkSize: Int,
  val plainLength: Long,
  val chunkCount: Int,
)

data class EncryptedFileResult(
  val plainLength: Long,
  val sha256Hex: String,
  val chunkCount: Int,
)

object VaultCrypto {

  private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
  private const val KEYSTORE_ALIAS = "lumina_vault_master_key_v1"
  private const val AES_GCM = "AES/GCM/NoPadding"
  private const val GCM_TAG_BITS = 128
  private const val IV_LEN = 12
  private const val TAG_LEN = 16

  const val DEFAULT_CHUNK_SIZE = 256 * 1024 // 256 KB per seekable segment
  private val MAGIC = "LUMVLT01".toByteArray(Charsets.US_ASCII) // 8 bytes
  const val HEADER_SIZE = 24 // 8 magic + 4 version + 4 chunkSize + 8 plainLength

  private val secureRandom = SecureRandom()

  fun randomBytes(length: Int): ByteArray = ByteArray(length).also { secureRandom.nextBytes(it) }

  fun generateDek(): ByteArray = randomBytes(32)

  fun generateRecoveryCode(): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val raw = randomBytes(20)
    return buildString {
      raw.forEachIndexed { index, b ->
        if (index > 0 && index % 4 == 0) append('-')
        append(alphabet[(b.toInt() and 0xFF) % alphabet.length])
      }
    }
  }

  fun wrapWithKeystore(dek: ByteArray): ByteArray {
    val key = getOrCreateKeystoreKey()
    val cipher = Cipher.getInstance(AES_GCM)
    cipher.init(Cipher.ENCRYPT_MODE, key)
    val iv = cipher.iv
    val encrypted = cipher.doFinal(dek)
    return ByteArray(1 + iv.size + encrypted.size).apply {
      this[0] = iv.size.toByte()
      System.arraycopy(iv, 0, this, 1, iv.size)
      System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
    }
  }

  fun unwrapWithKeystore(wrapped: ByteArray): ByteArray {
    val key = getOrCreateKeystoreKey()
    val ivLen = wrapped[0].toInt() and 0xFF
    val iv = wrapped.copyOfRange(1, 1 + ivLen)
    val ct = wrapped.copyOfRange(1 + ivLen, wrapped.size)
    val cipher = Cipher.getInstance(AES_GCM)
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
    return cipher.doFinal(ct)
  }

  private fun getOrCreateKeystoreKey(): SecretKey {
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
    if (existing != null) return existing
    val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec =
      KeyGenParameterSpec.Builder(
          KEYSTORE_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    keyGen.init(spec)
    return keyGen.generateKey()
  }

  fun encryptBytes(plain: ByteArray, keyBytes: ByteArray, aad: ByteArray? = null): ByteArray {
    val iv = randomBytes(IV_LEN)
    val cipher = Cipher.getInstance(AES_GCM)
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
    if (aad != null) cipher.updateAAD(aad)
    val ct = cipher.doFinal(plain)
    return ByteArray(IV_LEN + ct.size).apply {
      System.arraycopy(iv, 0, this, 0, IV_LEN)
      System.arraycopy(ct, 0, this, IV_LEN, ct.size)
    }
  }

  fun decryptBytes(payload: ByteArray, keyBytes: ByteArray, aad: ByteArray? = null): ByteArray {
    require(payload.size > IV_LEN + TAG_LEN) { "Corrupted encrypted payload" }
    val iv = payload.copyOfRange(0, IV_LEN)
    val ct = payload.copyOfRange(IV_LEN, payload.size)
    val cipher = Cipher.getInstance(AES_GCM)
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
    if (aad != null) cipher.updateAAD(aad)
    return cipher.doFinal(ct)
  }

  fun encryptStreamToSegmentedFile(
    input: InputStream,
    destFile: File,
    dek: ByteArray,
    chunkSize: Int = DEFAULT_CHUNK_SIZE,
  ): EncryptedFileResult {
    destFile.parentFile?.mkdirs()
    val digest = MessageDigest.getInstance("SHA-256")
    val keySpec = SecretKeySpec(dek, "AES")
    var totalPlain = 0L
    var chunkIndex = 0

    RandomAccessFile(destFile, "rw").use { raf ->
      raf.setLength(0L)
      // Placeholder header; plainLength written once stream completes
      raf.write(ByteArray(HEADER_SIZE))

      val buffer = ByteArray(chunkSize)
      while (true) {
        var readTotal = 0
        while (readTotal < chunkSize) {
          val n = input.read(buffer, readTotal, chunkSize - readTotal)
          if (n <= 0) break
          readTotal += n
        }
        if (readTotal <= 0) break

        digest.update(buffer, 0, readTotal)
        totalPlain += readTotal

        val iv = randomBytes(IV_LEN)
        val aad = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(chunkIndex).array()
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aad)
        val encrypted = cipher.doFinal(buffer, 0, readTotal)

        raf.write(iv)
        val lenBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(encrypted.size).array()
        raf.write(lenBuf)
        raf.write(encrypted)

        chunkIndex++
      }

      // Write finalized header
      raf.seek(0L)
      val header =
        ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
          put(MAGIC)
          putInt(1)
          putInt(chunkSize)
          putLong(totalPlain)
        }
      raf.write(header.array())
    }

    // Verification pass: read header and decrypt first & last chunk to verify integrity
    verifySegmentedFile(destFile, dek, chunkIndex)

    val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
    return EncryptedFileResult(
      plainLength = totalPlain,
      sha256Hex = shaHex,
      chunkCount = chunkIndex,
    )
  }

  private fun verifySegmentedFile(file: File, dek: ByteArray, expectedChunks: Int) {
    val header = readSegmentedHeader(file)
    require(header.chunkCount == expectedChunks) { "Chunk count mismatch during verification" }
    if (expectedChunks > 0) {
      readAndDecryptChunk(file, dek, 0, header)
      if (expectedChunks > 1) {
        readAndDecryptChunk(file, dek, expectedChunks - 1, header)
      }
    }
  }

  fun readSegmentedHeader(file: File): SegmentedFileHeader {
    RandomAccessFile(file, "r").use { raf ->
      val raw = ByteArray(HEADER_SIZE)
      raf.readFully(raw)
      val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
      val magic = ByteArray(8)
      bb.get(magic)
      require(magic.contentEquals(MAGIC)) { "Invalid Vault file magic" }
      val version = bb.getInt()
      require(version == 1) { "Unsupported Vault file version: $version" }
      val chunkSize = bb.getInt()
      val plainLength = bb.getLong()
      val count =
        if (plainLength == 0L) 0 else ((plainLength + chunkSize - 1) / chunkSize).toInt()
      return SegmentedFileHeader(chunkSize = chunkSize, plainLength = plainLength, chunkCount = count)
    }
  }

  /**
   * Computes exact byte offset in the encrypted file for chunkIndex.
   * Each full chunk occupies (chunkSize + TAG_LEN) ciphertext + IV_LEN + 4-byte length prefix.
   */
  fun chunkFileOffset(chunkSize: Int, chunkIndex: Int): Long {
    val fullChunkDiskBytes = IV_LEN.toLong() + 4L + chunkSize.toLong() + TAG_LEN.toLong()
    return HEADER_SIZE.toLong() + chunkIndex.toLong() * fullChunkDiskBytes
  }

  fun readAndDecryptChunk(
    file: File,
    dek: ByteArray,
    chunkIndex: Int,
    header: SegmentedFileHeader,
  ): ByteArray {
    RandomAccessFile(file, "r").use { raf ->
      val offset = chunkFileOffset(header.chunkSize, chunkIndex)
      raf.seek(offset)
      val iv = ByteArray(IV_LEN)
      raf.readFully(iv)
      val lenBytes = ByteArray(4)
      raf.readFully(lenBytes)
      val ctLen = ByteBuffer.wrap(lenBytes).order(ByteOrder.LITTLE_ENDIAN).getInt()
      val ct = ByteArray(ctLen)
      raf.readFully(ct)

      val aad = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(chunkIndex).array()
      val cipher = Cipher.getInstance(AES_GCM)
      cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(dek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
      cipher.updateAAD(aad)
      return cipher.doFinal(ct)
    }
  }

  fun decryptSegmentedFileToStream(file: File, dek: ByteArray, output: OutputStream) {
    val header = readSegmentedHeader(file)
    for (idx in 0 until header.chunkCount) {
      val plain = readAndDecryptChunk(file, dek, idx, header)
      output.write(plain)
    }
  }
}

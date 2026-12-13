package com.example

import com.example.vault.Argon2id
import com.example.vault.VaultCrypto
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VaultCryptoAndArgon2Test {

  @Test
  fun argon2idIsDeterministicAndSaltSensitive() {
    val salt1 = ByteArray(16) { it.toByte() }
    val salt2 = ByteArray(16) { (it + 1).toByte() }

    val k1 = Argon2id.deriveKey("secret123".toCharArray(), salt1, memoryCostKiB = 1024, iterations = 2)
    val k1Repeat =
      Argon2id.deriveKey("secret123".toCharArray(), salt1, memoryCostKiB = 1024, iterations = 2)
    val k2 = Argon2id.deriveKey("secret123".toCharArray(), salt2, memoryCostKiB = 1024, iterations = 2)

    assertEquals(32, k1.size)
    assertArrayEquals(k1, k1Repeat)
    assertFalse(k1.contentEquals(k2))
  }

  @Test
  fun segmentedAesGcmSupportsRandomAccessChunkSeekAndFullDecrypt() {
    val dek = ByteArray(32) { (it * 7).toByte() }
    // Create 600 KB payload (> 2 chunks at 256 KB chunkSize)
    val plain = ByteArray(600 * 1024) { ((it * 31) and 0xFF).toByte() }

    val tempFile: File = Files.createTempFile("vault_test", ".vlt").toFile()
    try {
      val encRes =
        VaultCrypto.encryptStreamToSegmentedFile(
          input = ByteArrayInputStream(plain),
          destFile = tempFile,
          dek = dek,
        )
      assertEquals(plain.size.toLong(), encRes.plainLength)
      assertEquals(3, encRes.chunkCount)

      val header = VaultCrypto.readSegmentedHeader(tempFile)
      // Random access seek directly to middle chunk (chunk 1) and final chunk (chunk 2)
      val chunk1 = VaultCrypto.readAndDecryptChunk(tempFile, dek, 1, header)
      assertArrayEquals(
        plain.copyOfRange(VaultCrypto.DEFAULT_CHUNK_SIZE, VaultCrypto.DEFAULT_CHUNK_SIZE * 2),
        chunk1,
      )

      val chunk2 = VaultCrypto.readAndDecryptChunk(tempFile, dek, 2, header)
      assertArrayEquals(
        plain.copyOfRange(VaultCrypto.DEFAULT_CHUNK_SIZE * 2, plain.size),
        chunk2,
      )

      // Full stream decrypt
      val out = ByteArrayOutputStream()
      VaultCrypto.decryptSegmentedFileToStream(tempFile, dek, out)
      assertArrayEquals(plain, out.toByteArray())
    } finally {
      tempFile.delete()
    }
  }
}

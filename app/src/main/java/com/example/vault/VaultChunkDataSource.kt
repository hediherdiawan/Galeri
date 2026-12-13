package com.example.vault

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.File
import java.io.IOException
import kotlin.math.min

/**
 * Media3 DataSource that decrypts AES-256-GCM 256KB chunks on-the-fly in memory,
 * supporting instant playback start and arbitrary seeking with ZERO unencrypted temp files.
 */
@UnstableApi
class VaultChunkDataSource(
  private val fileResolver: (Uri) -> File?,
  private val dekProvider: () -> ByteArray?,
) : BaseDataSource(/* isNetwork = */ false) {

  private var dataSpec: DataSpec? = null
  private var targetFile: File? = null
  private var header: SegmentedFileHeader? = null
  private var currentPosition: Long = 0L
  private var bytesRemaining: Long = 0L
  private var opened: Boolean = false

  private var cachedChunkIndex: Int = -1
  private var cachedChunkBytes: ByteArray? = null

  override fun open(dataSpec: DataSpec): Long {
    this.dataSpec = dataSpec
    transferInitializing(dataSpec)

    val file =
      fileResolver(dataSpec.uri)
        ?: throw IOException("Vault media not found for ${dataSpec.uri}")
    val dek = dekProvider() ?: throw IOException("Vault is locked")
    if (dek.isEmpty()) throw IOException("Missing Vault encryption key")

    val hdr = VaultCrypto.readSegmentedHeader(file)
    targetFile = file
    header = hdr

    if (dataSpec.position > hdr.plainLength) {
      throw IOException("Seek position beyond EOF")
    }

    currentPosition = dataSpec.position
    bytesRemaining =
      if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
        min(dataSpec.length, hdr.plainLength - currentPosition)
      } else {
        hdr.plainLength - currentPosition
      }

    opened = true
    transferStarted(dataSpec)
    return bytesRemaining
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    if (length == 0) return 0
    if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

    val file = targetFile ?: return C.RESULT_END_OF_INPUT
    val hdr = header ?: return C.RESULT_END_OF_INPUT
    val dek = dekProvider() ?: throw IOException("Vault locked during playback")

    val chunkIdx = (currentPosition / hdr.chunkSize).toInt()
    val offsetInChunk = (currentPosition % hdr.chunkSize).toInt()

    val plainChunk =
      if (cachedChunkIndex == chunkIdx && cachedChunkBytes != null) {
        cachedChunkBytes!!
      } else {
        val decrypted = VaultCrypto.readAndDecryptChunk(file, dek, chunkIdx, hdr)
        cachedChunkIndex = chunkIdx
        cachedChunkBytes = decrypted
        decrypted
      }

    val availableInChunk = plainChunk.size - offsetInChunk
    if (availableInChunk <= 0) return C.RESULT_END_OF_INPUT

    val toRead = min(length.toLong(), min(availableInChunk.toLong(), bytesRemaining)).toInt()
    System.arraycopy(plainChunk, offsetInChunk, buffer, offset, toRead)
    currentPosition += toRead
    bytesRemaining -= toRead
    bytesTransferred(toRead)
    return toRead
  }

  override fun getUri(): Uri? = dataSpec?.uri

  override fun close() {
    cachedChunkBytes?.fill(0)
    cachedChunkBytes = null
    cachedChunkIndex = -1
    targetFile = null
    header = null
    dataSpec = null
    if (opened) {
      opened = false
      transferEnded()
    }
  }
}

package com.example.vault

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.LruCache
import com.example.data.local.MediaItemEntity
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class VaultItem(
  val id: String,
  val displayName: String,
  val mimeType: String,
  val isVideo: Boolean,
  val durationMs: Long,
  val plainSizeBytes: Long,
  val width: Int,
  val height: Int,
  val addedAtMillis: Long,
  val sha256Hex: String,
)

data class VaultState(
  val isInitialized: Boolean = false,
  val isUnlocked: Boolean = false,
  val biometricEnabled: Boolean = true,
  val failedAttempts: Int = 0,
  val lockoutUntilMillis: Long = 0L,
  val items: List<VaultItem> = emptyList(),
)

class VaultManager(private val context: Context) {

  private val vaultDir = File(context.filesDir, "vault").apply {
    mkdirs()
    val nomedia = File(this, ".nomedia")
    if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
  }
  private val mediaDir = File(vaultDir, "media").apply { mkdirs() }
  private val thumbDir = File(vaultDir, "thumbs").apply { mkdirs() }
  private val metaFile = File(vaultDir, "vault_config.json")
  private val indexFile = File(vaultDir, "vault_index.enc")

  // Strictly in-memory thumbnail cache; wiped immediately on lock()
  private val memoryThumbCache =
    object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
      override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

  private var activeDek: ByteArray? = null

  private val _state = MutableStateFlow(loadInitialState())
  val state: StateFlow<VaultState> = _state.asStateFlow()

  private fun loadInitialState(): VaultState {
    if (!metaFile.exists()) {
      return VaultState(isInitialized = false, isUnlocked = false)
    }
    return runCatching {
      val json = JSONObject(metaFile.readText())
      VaultState(
        isInitialized = true,
        isUnlocked = false,
        biometricEnabled = json.optBoolean("biometricEnabled", true),
        failedAttempts = json.optInt("failedAttempts", 0),
        lockoutUntilMillis = json.optLong("lockoutUntilMillis", 0L),
        items = emptyList(),
      )
    }.getOrDefault(VaultState(isInitialized = false, isUnlocked = false))
  }

  fun currentDekOrNull(): ByteArray? = activeDek?.copyOf()

  fun resolveEncryptedFile(id: String): File? {
    val file = File(mediaDir, "$id.vlt")
    return if (file.exists()) file else null
  }

  /**
   * Initializes Vault with PIN/password + optional Biometric Keystore wrap + Recovery Code.
   * Returns the generated 20-character formatted Recovery Code so the user can save it.
   */
  suspend fun setupVault(password: CharArray, enableBiometric: Boolean): String =
    withContext(Dispatchers.IO) {
      val dek = VaultCrypto.generateDek()
      val salt = VaultCrypto.randomBytes(16)
      val recoverySalt = VaultCrypto.randomBytes(16)
      val recoveryCode = VaultCrypto.generateRecoveryCode()

      val pwdKey = Argon2id.deriveKey(password = password, salt = salt)
      val recKey = Argon2id.deriveKey(password = recoveryCode.toCharArray(), salt = recoverySalt)

      val wrappedByPassword = VaultCrypto.encryptBytes(dek, pwdKey)
      val wrappedByRecovery = VaultCrypto.encryptBytes(dek, recKey)
      val wrappedByKeystore = VaultCrypto.wrapWithKeystore(dek)

      pwdKey.fill(0)
      recKey.fill(0)

      val config =
        JSONObject().apply {
          put("version", 1)
          put("biometricEnabled", enableBiometric)
          put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
          put("recoverySalt", Base64.encodeToString(recoverySalt, Base64.NO_WRAP))
          put("wrappedByPassword", Base64.encodeToString(wrappedByPassword, Base64.NO_WRAP))
          put("wrappedByRecovery", Base64.encodeToString(wrappedByRecovery, Base64.NO_WRAP))
          put("wrappedByKeystore", Base64.encodeToString(wrappedByKeystore, Base64.NO_WRAP))
          put("failedAttempts", 0)
          put("lockoutUntilMillis", 0L)
        }
      metaFile.writeText(config.toString())

      activeDek = dek
      saveEncryptedIndex(emptyList(), dek)
      _state.value =
        VaultState(
          isInitialized = true,
          isUnlocked = true,
          biometricEnabled = enableBiometric,
          failedAttempts = 0,
          lockoutUntilMillis = 0L,
          items = emptyList(),
        )
      recoveryCode
    }

  suspend fun unlockWithPassword(password: CharArray): Result<Unit> =
    withContext(Dispatchers.IO) {
      val now = System.currentTimeMillis()
      val current = _state.value
      if (current.lockoutUntilMillis > now) {
        val secs = ((current.lockoutUntilMillis - now) / 1000L).coerceAtLeast(1L)
        return@withContext Result.failure(IllegalStateException("Too many attempts. Wait ${secs}s."))
      }

      if (!metaFile.exists()) {
        return@withContext Result.failure(IllegalStateException("Vault is not configured."))
      }

      val config = JSONObject(metaFile.readText())
      val salt = Base64.decode(config.getString("salt"), Base64.NO_WRAP)
      val wrapped = Base64.decode(config.getString("wrappedByPassword"), Base64.NO_WRAP)
      val pwdKey = Argon2id.deriveKey(password = password, salt = salt)

      val dek =
        try {
          VaultCrypto.decryptBytes(wrapped, pwdKey)
        } catch (_: Throwable) {
          recordFailedAttempt(config)
          return@withContext Result.failure(IllegalArgumentException("Incorrect PIN or password."))
        } finally {
          pwdKey.fill(0)
        }

      // Refresh Keystore copy automatically if biometrics were re-enrolled on phone
      runCatching {
        val refreshedKeystore = VaultCrypto.wrapWithKeystore(dek)
        config.put("wrappedByKeystore", Base64.encodeToString(refreshedKeystore, Base64.NO_WRAP))
      }
      resetLockout(config)

      activeDek = dek
      val items = loadEncryptedIndex(dek)
      _state.value =
        _state.value.copy(
          isInitialized = true,
          isUnlocked = true,
          failedAttempts = 0,
          lockoutUntilMillis = 0L,
          items = items,
        )
      Result.success(Unit)
    }

  suspend fun unlockWithRecoveryCode(code: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      if (!metaFile.exists()) {
        return@withContext Result.failure(IllegalStateException("Vault is not configured."))
      }
      val normalized = code.trim().uppercase()
      val config = JSONObject(metaFile.readText())
      val salt = Base64.decode(config.getString("recoverySalt"), Base64.NO_WRAP)
      val wrapped = Base64.decode(config.getString("wrappedByRecovery"), Base64.NO_WRAP)
      val recKey = Argon2id.deriveKey(password = normalized.toCharArray(), salt = salt)

      val dek =
        try {
          VaultCrypto.decryptBytes(wrapped, recKey)
        } catch (_: Throwable) {
          return@withContext Result.failure(IllegalArgumentException("Invalid recovery code."))
        } finally {
          recKey.fill(0)
        }

      resetLockout(config)
      activeDek = dek
      val items = loadEncryptedIndex(dek)
      _state.value =
        _state.value.copy(
          isInitialized = true,
          isUnlocked = true,
          failedAttempts = 0,
          lockoutUntilMillis = 0L,
          items = items,
        )
      Result.success(Unit)
    }

  suspend fun unlockAfterBiometricSuccess(): Result<Unit> =
    withContext(Dispatchers.IO) {
      if (!metaFile.exists()) {
        return@withContext Result.failure(IllegalStateException("Vault is not configured."))
      }
      val config = JSONObject(metaFile.readText())
      val wrapped = Base64.decode(config.getString("wrappedByKeystore"), Base64.NO_WRAP)
      val dek =
        runCatching { VaultCrypto.unwrapWithKeystore(wrapped) }
          .getOrElse {
            return@withContext Result.failure(
              IllegalStateException("Fingerprint key changed. Unlock with your PIN or password.")
            )
          }

      resetLockout(config)
      activeDek = dek
      val items = loadEncryptedIndex(dek)
      _state.value =
        _state.value.copy(
          isInitialized = true,
          isUnlocked = true,
          failedAttempts = 0,
          lockoutUntilMillis = 0L,
          items = items,
        )
      Result.success(Unit)
    }

  fun lock() {
    activeDek?.fill(0)
    activeDek = null
    memoryThumbCache.evictAll()
    _state.value = _state.value.copy(isUnlocked = false, items = emptyList())
  }

  private fun recordFailedAttempt(config: JSONObject) {
    val attempts = config.optInt("failedAttempts", 0) + 1
    val delayMs =
      when {
        attempts >= 6 -> 60_000L
        attempts == 5 -> 30_000L
        attempts >= 3 -> 15_000L
        else -> 0L
      }
    val lockoutUntil = if (delayMs > 0) System.currentTimeMillis() + delayMs else 0L
    config.put("failedAttempts", attempts)
    config.put("lockoutUntilMillis", lockoutUntil)
    metaFile.writeText(config.toString())
    _state.value =
      _state.value.copy(failedAttempts = attempts, lockoutUntilMillis = lockoutUntil)
  }

  private fun resetLockout(config: JSONObject) {
    config.put("failedAttempts", 0)
    config.put("lockoutUntilMillis", 0L)
    metaFile.writeText(config.toString())
  }

  suspend fun setBiometricEnabled(enabled: Boolean) =
    withContext(Dispatchers.IO) {
      if (!metaFile.exists()) return@withContext
      val config = JSONObject(metaFile.readText())
      config.put("biometricEnabled", enabled)
      metaFile.writeText(config.toString())
      _state.value = _state.value.copy(biometricEnabled = enabled)
    }

  suspend fun importMediaIntoVault(
    items: List<MediaItemEntity>,
  ): Result<List<MediaItemEntity>> =
    withContext(Dispatchers.IO) {
      val dek = activeDek ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
      val resolver = context.contentResolver
      val importedOriginals = mutableListOf<MediaItemEntity>()
      val currentVaultItems = loadEncryptedIndex(dek).toMutableList()

      for (media in items) {
        val id = UUID.randomUUID().toString()
        val destFile = File(mediaDir, "$id.vlt")
        val uri = Uri.parse(media.contentUri)

        val result =
          runCatching {
            resolver.openInputStream(uri)?.use { input ->
              VaultCrypto.encryptStreamToSegmentedFile(input, destFile, dek)
            } ?: error("Cannot open media stream")
          }

        if (result.isFailure) {
          destFile.delete()
          continue
        }

        val encResult = result.getOrThrow()
        // Generate & encrypt thumbnail strictly inside Vault
        generateEncryptedThumbnail(uri, media.isVideo, id, dek)

        currentVaultItems.add(
          0,
          VaultItem(
            id = id,
            displayName = media.displayName,
            mimeType = media.mimeType,
            isVideo = media.isVideo,
            durationMs = media.durationMs,
            plainSizeBytes = encResult.plainLength,
            width = media.width,
            height = media.height,
            addedAtMillis = System.currentTimeMillis(),
            sha256Hex = encResult.sha256Hex,
          ),
        )
        importedOriginals.add(media)
      }

      saveEncryptedIndex(currentVaultItems, dek)
      _state.value = _state.value.copy(items = currentVaultItems)
      Result.success(importedOriginals)
    }

  private fun generateEncryptedThumbnail(
    uri: Uri,
    isVideo: Boolean,
    vaultId: String,
    dek: ByteArray,
  ) {
    runCatching {
      val bitmap: Bitmap? =
        if (isVideo) {
          val mmr = MediaMetadataRetriever()
          try {
            mmr.setDataSource(context, uri)
            mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
          } finally {
            mmr.release()
          }
        } else {
          context.contentResolver.openInputStream(uri)?.use { input ->
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeStream(input, null, opts)
          }
        }

      if (bitmap != null) {
        val scaled = scaleCenterBitmap(bitmap, 320)
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        val encBytes = VaultCrypto.encryptBytes(baos.toByteArray(), dek)
        File(thumbDir, "$vaultId.thb").writeBytes(encBytes)
        memoryThumbCache.put(vaultId, scaled)
        if (scaled !== bitmap) bitmap.recycle()
      }
    }
  }

  private fun scaleCenterBitmap(src: Bitmap, maxDim: Int): Bitmap {
    val ratio = minOf(maxDim.toFloat() / src.width, maxDim.toFloat() / src.height)
    if (ratio >= 1f) return src
    return Bitmap.createScaledBitmap(
      src,
      (src.width * ratio).toInt().coerceAtLeast(1),
      (src.height * ratio).toInt().coerceAtLeast(1),
      true,
    )
  }

  suspend fun loadThumbnailBitmap(vaultId: String): Bitmap? =
    withContext(Dispatchers.IO) {
      memoryThumbCache.get(vaultId)?.let { return@withContext it }
      val dek = activeDek ?: return@withContext null
      val thumbFile = File(thumbDir, "$vaultId.thb")
      if (!thumbFile.exists()) return@withContext null
      runCatching {
        val plain = VaultCrypto.decryptBytes(thumbFile.readBytes(), dek)
        val bmp = BitmapFactory.decodeByteArray(plain, 0, plain.size)
        plain.fill(0)
        if (bmp != null) memoryThumbCache.put(vaultId, bmp)
        bmp
      }.getOrNull()
    }

  suspend fun loadFullImageBitmap(vaultId: String): Bitmap? =
    withContext(Dispatchers.IO) {
      val dek = activeDek ?: return@withContext null
      val file = File(mediaDir, "$vaultId.vlt")
      if (!file.exists()) return@withContext null
      runCatching {
        val baos = ByteArrayOutputStream()
        VaultCrypto.decryptSegmentedFileToStream(file, dek, baos)
        val bytes = baos.toByteArray()
        val opts =
          BitmapFactory.Options().apply {
            inJustDecodeBounds = true
          }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / sample > 2048 || opts.outHeight / sample > 2048) {
          sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        bytes.fill(0)
        bmp
      }.getOrNull()
    }

  suspend fun restoreItemToGallery(vaultId: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      val dek = activeDek ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
      val currentItems = loadEncryptedIndex(dek).toMutableList()
      val target =
        currentItems.firstOrNull { it.id == vaultId }
          ?: return@withContext Result.failure(IllegalArgumentException("Item not found"))
      val file = File(mediaDir, "$vaultId.vlt")
      if (!file.exists()) return@withContext Result.failure(IllegalStateException("Encrypted file missing"))

      val resolver: ContentResolver = context.contentResolver
      val collection =
        if (target.isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
      val baseDir =
        if (target.isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
      val values =
        ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, target.displayName)
          put(MediaStore.MediaColumns.MIME_TYPE, target.mimeType)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/Lumina Restored")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
          }
        }
      val destUri =
        resolver.insert(collection, values)
          ?: return@withContext Result.failure(IllegalStateException("Unable to create gallery entry"))

      val writeOk =
        runCatching {
          resolver.openOutputStream(destUri)?.use { out ->
            VaultCrypto.decryptSegmentedFileToStream(file, dek, out)
          }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.update(
              destUri,
              ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
              null,
              null,
            )
          }
          true
        }.getOrDefault(false)

      if (!writeOk) {
        runCatching { resolver.delete(destUri, null, null) }
        return@withContext Result.failure(IllegalStateException("Failed restoring item"))
      }

      file.delete()
      File(thumbDir, "$vaultId.thb").delete()
      memoryThumbCache.remove(vaultId)
      currentItems.removeAll { it.id == vaultId }
      saveEncryptedIndex(currentItems, dek)
      _state.value = _state.value.copy(items = currentItems)
      Result.success(Unit)
    }

  suspend fun deleteVaultItem(vaultId: String) =
    withContext(Dispatchers.IO) {
      val dek = activeDek ?: return@withContext
      File(mediaDir, "$vaultId.vlt").delete()
      File(thumbDir, "$vaultId.thb").delete()
      memoryThumbCache.remove(vaultId)
      val updated = loadEncryptedIndex(dek).filterNot { it.id == vaultId }
      saveEncryptedIndex(updated, dek)
      _state.value = _state.value.copy(items = updated)
    }

  suspend fun exportEncryptedBackup(destUri: Uri): Result<Int> =
    withContext(Dispatchers.IO) {
      val dek = activeDek ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
      if (!metaFile.exists()) return@withContext Result.failure(IllegalStateException("No Vault config"))

      val items = loadEncryptedIndex(dek)
      runCatching {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
          DataOutputStream(out).use { dos ->
            dos.write("LUMNABKP1".toByteArray(Charsets.US_ASCII))
            val configBytes = metaFile.readBytes()
            dos.writeInt(configBytes.size)
            dos.write(configBytes)

            val indexBytes = if (indexFile.exists()) indexFile.readBytes() else ByteArray(0)
            dos.writeInt(indexBytes.size)
            dos.write(indexBytes)

            dos.writeInt(items.size)
            for (item in items) {
              val idBytes = item.id.toByteArray(Charsets.UTF_8)
              dos.writeInt(idBytes.size)
              dos.write(idBytes)

              val mFile = File(mediaDir, "${item.id}.vlt")
              val mBytes = if (mFile.exists()) mFile.readBytes() else ByteArray(0)
              dos.writeInt(mBytes.size)
              dos.write(mBytes)

              val tFile = File(thumbDir, "${item.id}.thb")
              val tBytes = if (tFile.exists()) tFile.readBytes() else ByteArray(0)
              dos.writeInt(tBytes.size)
              dos.write(tBytes)
            }
          }
        } ?: error("Cannot open destination URI")
        items.size
      }
    }

  suspend fun importEncryptedBackup(srcUri: Uri): Result<Int> =
    withContext(Dispatchers.IO) {
      runCatching {
        context.contentResolver.openInputStream(srcUri)?.use { input ->
          DataInputStream(input).use { dis ->
            val magic = ByteArray(9)
            dis.readFully(magic)
            require(magic.contentEquals("LUMNABKP1".toByteArray(Charsets.US_ASCII))) {
              "Invalid backup file format"
            }
            val configLen = dis.readInt()
            val configBytes = ByteArray(configLen).also { dis.readFully(it) }
            metaFile.writeBytes(configBytes)

            val indexLen = dis.readInt()
            if (indexLen > 0) {
              val indexBytes = ByteArray(indexLen).also { dis.readFully(it) }
              indexFile.writeBytes(indexBytes)
            }

            val count = dis.readInt()
            for (i in 0 until count) {
              val idLen = dis.readInt()
              val id = String(ByteArray(idLen).also { dis.readFully(it) }, Charsets.UTF_8)
              val mLen = dis.readInt()
              val mBytes = ByteArray(mLen).also { dis.readFully(it) }
              if (mLen > 0) File(mediaDir, "$id.vlt").writeBytes(mBytes)
              val tLen = dis.readInt()
              val tBytes = ByteArray(tLen).also { dis.readFully(it) }
              if (tLen > 0) File(thumbDir, "$id.thb").writeBytes(tBytes)
            }
            lock()
            _state.value = loadInitialState()
            count
          }
        } ?: error("Cannot read backup URI")
      }
    }

  private fun saveEncryptedIndex(items: List<VaultItem>, dek: ByteArray) {
    val arr = JSONArray()
    items.forEach { item ->
      arr.put(
        JSONObject().apply {
          put("id", item.id)
          put("displayName", item.displayName)
          put("mimeType", item.mimeType)
          put("isVideo", item.isVideo)
          put("durationMs", item.durationMs)
          put("plainSizeBytes", item.plainSizeBytes)
          put("width", item.width)
          put("height", item.height)
          put("addedAtMillis", item.addedAtMillis)
          put("sha256Hex", item.sha256Hex)
        }
      )
    }
    val enc = VaultCrypto.encryptBytes(arr.toString().toByteArray(Charsets.UTF_8), dek)
    FileOutputStream(indexFile).use { it.write(enc) }
  }

  private fun loadEncryptedIndex(dek: ByteArray): List<VaultItem> {
    if (!indexFile.exists()) return emptyList()
    val rawEnc = FileInputStream(indexFile).use { it.readBytes() }
    val plain = VaultCrypto.decryptBytes(rawEnc, dek)
    val arr = JSONArray(String(plain, Charsets.UTF_8))
    plain.fill(0)
    return List(arr.length()) { idx ->
      val o = arr.getJSONObject(idx)
      VaultItem(
        id = o.getString("id"),
        displayName = o.getString("displayName"),
        mimeType = o.getString("mimeType"),
        isVideo = o.getBoolean("isVideo"),
        durationMs = o.getLong("durationMs"),
        plainSizeBytes = o.getLong("plainSizeBytes"),
        width = o.getInt("width"),
        height = o.getInt("height"),
        addedAtMillis = o.getLong("addedAtMillis"),
        sha256Hex = o.optString("sha256Hex", ""),
      )
    }
  }
}

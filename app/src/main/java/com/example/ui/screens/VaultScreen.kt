package com.example.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.RestorePage
import androidx.compose.material.icons.outlined.ScreenshotMonitor
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.ui.components.LuminaTopBar
import com.example.ui.components.formatDurationShort
import com.example.vault.VaultItem
import com.example.vault.VaultState
import kotlinx.coroutines.delay

@Composable
fun VaultScreen(
  vaultState: VaultState,
  loadThumbnail: suspend (String) -> Bitmap?,
  onSetupVault: (pin: String, enableBiometric: Boolean, onRecoveryCode: (String) -> Unit) -> Unit,
  onUnlockPassword: (pin: String, onError: (String) -> Unit) -> Unit,
  onUnlockRecovery: (code: String, onError: (String) -> Unit) -> Unit,
  onUnlockBiometricSuccess: (onError: (String) -> Unit) -> Unit,
  onLockVault: () -> Unit,
  onImportPickedMedia: (List<MediaItemEntity>) -> Unit,
  onOpenVaultPhoto: (VaultItem) -> Unit,
  onOpenVaultVideo: (VaultItem) -> Unit,
  onRestoreToGallery: (String) -> Unit,
  onDeleteVaultItem: (String) -> Unit,
  onExportBackup: (Uri) -> Unit,
  onImportBackup: (Uri) -> Unit,
  onSuppressAutoLock: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val activity = context as? Activity
  val fragmentActivity = context as? FragmentActivity

  // Block screenshots and screen recording whenever Vault screen is visible
  DisposableEffect(Unit) {
    val window = activity?.window
    window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
  }

  var generatedRecoveryCode by remember { mutableStateOf<String?>(null) }
  var selectedVaultItemMenu by remember { mutableStateOf<VaultItem?>(null) }

  val exportBackupLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
      onResult = { uri -> if (uri != null) onExportBackup(uri) },
    )

  val importBackupLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocument(),
      onResult = { uri -> if (uri != null) onImportBackup(uri) },
    )

  val pickForVaultLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickMultipleVisualMedia(),
      onResult = { uris ->
        if (uris.isNotEmpty()) {
          val entities =
            uris.mapIndexed { idx, uri ->
              val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
              val isVid = mime.startsWith("video/")
              MediaItemEntity(
                id = -(System.currentTimeMillis() + idx),
                contentUri = uri.toString(),
                displayName = "Vault_Item_${System.currentTimeMillis()}_$idx",
                mimeType = mime,
                isVideo = isVid,
                durationMs = 0L,
                sizeBytes = 0L,
                width = 0,
                height = 0,
                dateAddedSeconds = System.currentTimeMillis() / 1000L,
                dateTakenMillis = System.currentTimeMillis(),
                dayBucket = "",
                bucketId = "",
                bucketDisplayName = "Picked",
                relativePath = "",
              )
            }
          onImportPickedMedia(entities)
        }
      },
    )

  Column(
    modifier = modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LuminaTopBar(
      title = stringResource(R.string.vault_title),
      subtitle = stringResource(R.string.vault_subtitle),
      onSettingsClick = onOpenSettings,
      modifier = Modifier.widthIn(max = 880.dp),
    )

    if (!vaultState.isInitialized) {
      VaultSetupContent(
        onCreateVault = { pin, bio ->
          onSetupVault(pin, bio) { code -> generatedRecoveryCode = code }
        },
        onRestoreBackup = { importBackupLauncher.launch(arrayOf("*/*")) },
      )
    } else if (!vaultState.isUnlocked) {
      VaultLockContent(
        vaultState = vaultState,
        onUnlockPassword = onUnlockPassword,
        onUnlockRecovery = onUnlockRecovery,
        onRequestBiometric = { onError ->
          if (fragmentActivity == null) {
            onError("Biometric prompt unavailable")
          } else {
            val manager = BiometricManager.from(fragmentActivity)
            val canAuth =
              manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                  BiometricManager.Authenticators.BIOMETRIC_WEAK
              )
            if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
              onError("No fingerprint enrolled on this device. Use your PIN or password.")
            } else {
              val executor = ContextCompat.getMainExecutor(fragmentActivity)
              val prompt =
                BiometricPrompt(
                  fragmentActivity,
                  executor,
                  object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                      result: BiometricPrompt.AuthenticationResult
                    ) {
                      onUnlockBiometricSuccess(onError)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                      onError(errString.toString())
                    }
                  },
                )
              val info =
                BiometricPrompt.PromptInfo.Builder()
                  .setTitle("Unlock Lumina Vault")
                  .setSubtitle("Use your device fingerprint")
                  .setNegativeButtonText("Use PIN/Password")
                  .build()
              onSuppressAutoLock()
              prompt.authenticate(info)
            }
          }
        },
      )
    } else {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 112.dp),
        modifier = Modifier.widthIn(max = 880.dp).fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = {
                onSuppressAutoLock()
                pickForVaultLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
              },
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("vault_add_button"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Text(" ${stringResource(R.string.vault_add_media)}")
            }
            OutlinedButton(
              onClick = onLockVault,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("vault_lock_button"),
            ) {
              Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
              Text(" ${stringResource(R.string.vault_lock_now)}")
            }
          }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilledTonalButton(
              onClick = {
                onSuppressAutoLock()
                exportBackupLauncher.launch("lumina_vault_backup.luminavault")
              },
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
              Text(" ${stringResource(R.string.vault_export_backup)}")
            }
            OutlinedButton(
              onClick = {
                onSuppressAutoLock()
                importBackupLauncher.launch(arrayOf("*/*"))
              },
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Outlined.RestorePage, contentDescription = null, modifier = Modifier.size(18.dp))
              Text(" ${stringResource(R.string.vault_import_backup)}")
            }
          }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
          Surface(
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
              )
              Text(
                text = stringResource(R.string.vault_warning_uninstall),
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        }

        if (vaultState.items.isEmpty()) {
          item(span = { GridItemSpan(maxLineSpan) }) {
            Surface(
              shape = MaterialTheme.shapes.large,
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            ) {
              Text(
                text = stringResource(R.string.vault_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
              )
            }
          }
        } else {
          items(vaultState.items, key = { it.id }) { item ->
            VaultEncryptedThumbnailTile(
              item = item,
              loadThumbnail = loadThumbnail,
              onClick = {
                if (item.isVideo) onOpenVaultVideo(item) else onOpenVaultPhoto(item)
              },
              onLongClick = { selectedVaultItemMenu = item },
            )
          }
        }
      }
    }
  }

  generatedRecoveryCode?.let { code ->
    AlertDialog(
      onDismissRequest = { generatedRecoveryCode = null },
      title = { Text(stringResource(R.string.vault_recovery_saved_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(stringResource(R.string.vault_recovery_saved_desc))
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = code,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(14.dp),
            )
          }
          Text(
            text = stringResource(R.string.vault_warning_uninstall),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      },
      confirmButton = {
        TextButton(onClick = { generatedRecoveryCode = null }) {
          Text(stringResource(R.string.action_continue))
        }
      },
    )
  }

  selectedVaultItemMenu?.let { item ->
    AlertDialog(
      onDismissRequest = { selectedVaultItemMenu = null },
      title = { Text(item.displayName) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FilledTonalButton(
            onClick = {
              selectedVaultItemMenu = null
              onRestoreToGallery(item.id)
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Outlined.Restore, contentDescription = null)
            Text(" ${stringResource(R.string.vault_restore_to_gallery)}")
          }
          OutlinedButton(
            onClick = {
              selectedVaultItemMenu = null
              onDeleteVaultItem(item.id)
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Text(" ${stringResource(R.string.trash_delete_forever)}")
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { selectedVaultItemMenu = null }) {
          Text(stringResource(R.string.action_close))
        }
      },
    )
  }
}

@Composable
private fun VaultSetupContent(
  onCreateVault: (String, Boolean) -> Unit,
  onRestoreBackup: () -> Unit,
) {
  var pin by remember { mutableStateOf("") }
  var confirmPin by remember { mutableStateOf("") }
  var enableBio by remember { mutableStateOf(true) }
  var errorText by remember { mutableStateOf<String?>(null) }

  val shortMsg = stringResource(R.string.vault_pin_too_short)
  val mismatchMsg = stringResource(R.string.vault_pin_mismatch)

  Column(
    modifier =
      Modifier.widthIn(max = 560.dp)
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Card(
      shape = MaterialTheme.shapes.extraLarge,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Text(stringResource(R.string.vault_setup_title), style = MaterialTheme.typography.headlineSmall)
        Text(
          stringResource(R.string.vault_setup_desc),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
          value = pin,
          onValueChange = { pin = it; errorText = null },
          label = { Text(stringResource(R.string.vault_pin_label)) },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("vault_setup_pin"),
        )
        OutlinedTextField(
          value = confirmPin,
          onValueChange = { confirmPin = it; errorText = null },
          label = { Text(stringResource(R.string.vault_pin_confirm_label)) },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("vault_setup_confirm_pin"),
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth().clickable { enableBio = !enableBio },
        ) {
          Checkbox(checked = enableBio, onCheckedChange = { enableBio = it })
          Text(
            text = stringResource(R.string.vault_enable_biometric),
            style = MaterialTheme.typography.bodyMedium,
          )
        }

        if (errorText != null) {
          Text(text = errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Button(
          onClick = {
            when {
              pin.length < 4 -> errorText = shortMsg
              pin != confirmPin -> errorText = mismatchMsg
              else -> onCreateVault(pin, enableBio)
            }
          },
          modifier = Modifier.fillMaxWidth().height(52.dp).testTag("vault_create_button"),
        ) {
          Text(stringResource(R.string.vault_create_button))
        }

        OutlinedButton(
          onClick = onRestoreBackup,
          modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
          Text(stringResource(R.string.vault_import_backup))
        }
      }
    }

    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Row(
        modifier = Modifier.padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Outlined.ScreenshotMonitor, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.vault_screenshot_blocked), style = MaterialTheme.typography.bodySmall)
      }
    }
  }
}

@Composable
private fun VaultLockContent(
  vaultState: VaultState,
  onUnlockPassword: (String, (String) -> Unit) -> Unit,
  onUnlockRecovery: (String, (String) -> Unit) -> Unit,
  onRequestBiometric: ((String) -> Unit) -> Unit,
) {
  var pin by remember { mutableStateOf("") }
  var recoveryMode by remember { mutableStateOf(false) }
  var errorMsg by remember { mutableStateOf<String?>(null) }
  var remainingSecs by remember { mutableLongStateOf(0L) }

  LaunchedEffect(vaultState.lockoutUntilMillis) {
    while (true) {
      val rem = (vaultState.lockoutUntilMillis - System.currentTimeMillis()) / 1000L
      remainingSecs = rem.coerceAtLeast(0L)
      if (rem <= 0L) break
      delay(500L)
    }
  }

  Column(
    modifier =
      Modifier.widthIn(max = 520.dp)
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 20.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Card(
      shape = MaterialTheme.shapes.extraLarge,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = Icons.Outlined.Lock,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(44.dp),
        )
        Text(stringResource(R.string.vault_unlock_title), style = MaterialTheme.typography.headlineSmall)

        OutlinedTextField(
          value = pin,
          onValueChange = { pin = it; errorMsg = null },
          label = {
            Text(
              stringResource(
                if (recoveryMode) R.string.vault_recovery_code_label else R.string.vault_pin_label
              )
            )
          },
          visualTransformation =
            if (recoveryMode) androidx.compose.ui.text.input.VisualTransformation.None
            else PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("vault_unlock_input"),
        )

        if (remainingSecs > 0L) {
          Text(
            text = "Locked out for ${remainingSecs}s due to repeated incorrect attempts.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
          )
        } else if (errorMsg != null) {
          Text(text = errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Button(
          enabled = remainingSecs == 0L && pin.isNotBlank(),
          onClick = {
            if (recoveryMode) {
              onUnlockRecovery(pin) { errorMsg = it }
            } else {
              onUnlockPassword(pin) { errorMsg = it }
            }
          },
          modifier = Modifier.fillMaxWidth().height(52.dp).testTag("vault_unlock_button"),
        ) {
          Text(stringResource(R.string.vault_unlock_button))
        }

        if (vaultState.biometricEnabled && !recoveryMode) {
          OutlinedButton(
            onClick = { onRequestBiometric { errorMsg = it } },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vault_biometric_button"),
          ) {
            Icon(Icons.Outlined.Fingerprint, contentDescription = null)
            Text(" ${stringResource(R.string.vault_biometric_button)}")
          }
        }

        TextButton(onClick = { recoveryMode = !recoveryMode; pin = ""; errorMsg = null }) {
          Text(
            if (recoveryMode) stringResource(R.string.vault_unlock_button)
            else stringResource(R.string.vault_recovery_button)
          )
        }
      }
    }
  }
}

@Composable
private fun VaultEncryptedThumbnailTile(
  item: VaultItem,
  loadThumbnail: suspend (String) -> Bitmap?,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
) {
  val bmpState by produceState<Bitmap?>(initialValue = null, item.id) {
    value = loadThumbnail(item.id)
  }

  Box(
    modifier =
      Modifier.fillMaxWidth()
        .aspectRatio(1f)
        .clip(MaterialTheme.shapes.medium)
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .clickable(onClick = onClick)
        .testTag("vault_item_${item.id}")
  ) {
    val bmp = bmpState
    if (bmp != null) {
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = item.displayName,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(
        imageVector = Icons.Outlined.Lock,
        contentDescription = item.displayName,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.align(Alignment.Center),
      )
    }

    if (item.isVideo) {
      Surface(
        color = Color.Black.copy(alpha = 0.65f),
        shape = MaterialTheme.shapes.extraSmall,
        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
          if (item.durationMs > 0) {
            Text(
              text = formatDurationShort(item.durationMs),
              style = MaterialTheme.typography.labelSmall,
              color = Color.White,
            )
          }
        }
      }
    }

    IconButton(
      onClick = onLongClick,
      modifier = Modifier.align(Alignment.TopEnd).size(36.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.Restore,
        contentDescription = stringResource(R.string.vault_restore_to_gallery),
        tint = Color.White,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Composable
fun VaultPhotoViewerScreen(
  vaultItem: VaultItem,
  loadFullBitmap: suspend (String) -> Bitmap?,
  onRestoreToGallery: () -> Unit,
  onDelete: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler { onBack() }
  val activity = LocalContext.current as? Activity
  DisposableEffect(Unit) {
    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
  }

  val bmpState by produceState<Bitmap?>(initialValue = null, vaultItem.id) {
    value = loadFullBitmap(vaultItem.id)
  }

  Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
    val bmp = bmpState
    if (bmp != null) {
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = vaultItem.displayName,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
    }

    Row(
      modifier =
        Modifier.fillMaxWidth()
          .align(Alignment.TopCenter)
          .background(Color.Black.copy(alpha = 0.55f))
          .padding(top = 36.dp, bottom = 10.dp, start = 12.dp, end = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = Color.White)
      }
      Text(
        text = vaultItem.displayName,
        color = Color.White,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.weight(1f),
      )
      IconButton(onClick = onRestoreToGallery, modifier = Modifier.minimumInteractiveComponentSize()) {
        Icon(Icons.Outlined.Restore, contentDescription = stringResource(R.string.vault_restore_to_gallery), tint = Color.White)
      }
      IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
        Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.trash_delete_forever), tint = Color.White)
      }
    }
  }
}

package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.editor.AiEnhanceMode
import com.example.editor.CropAspectRatio
import com.example.editor.EditParams
import com.example.editor.ImageEditEngine
import com.example.editor.PhotoFilterPreset
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun PhotoEditorScreen(
  imageUri: Uri,
  onSavedCopy: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler { onBack() }

  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var faceRects by remember { mutableStateOf<List<RectF>>(emptyList()) }
  var isProcessing by remember { mutableStateOf(false) }
  var isSaving by remember { mutableStateOf(false) }
  var isComparingOriginal by remember { mutableStateOf(false) }
  var selectedTab by remember { mutableIntStateOf(0) } // 0=AI, 1=Crop, 2=Adjust, 3=Filters

  val undoStack = remember { mutableStateListOf<EditParams>() }
  val redoStack = remember { mutableStateListOf<EditParams>() }
  var params by remember { mutableStateOf(EditParams()) }

  fun commitParams(next: EditParams) {
    if (next != params) {
      undoStack.add(params)
      redoStack.clear()
      params = next
    }
  }

  LaunchedEffect(imageUri) {
    isProcessing = true
    val loaded = ImageEditEngine.loadEditableBitmap(context, imageUri, maxDimension = 1200)
    sourceBitmap = loaded
    previewBitmap = loaded
    if (loaded != null) {
      faceRects = ImageEditEngine.detectNormalizedFaceRects(loaded)
    }
    isProcessing = false
  }

  LaunchedEffect(sourceBitmap, params) {
    val src = sourceBitmap ?: return@LaunchedEffect
    isProcessing = true
    previewBitmap = ImageEditEngine.renderEditedBitmap(src, params, faceRects)
    isProcessing = false
  }

  Surface(
    modifier = Modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
  ) {
    Column(
      modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // Top toolbar
      Row(
        modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_back_button"),
        ) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
        }
        Text(
          text = stringResource(R.string.editor_title),
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = {
            if (undoStack.isNotEmpty()) {
              redoStack.add(params)
              params = undoStack.removeAt(undoStack.lastIndex)
            }
          },
          enabled = undoStack.isNotEmpty(),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_undo_button"),
        ) {
          Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.editor_undo))
        }
        IconButton(
          onClick = {
            if (redoStack.isNotEmpty()) {
              undoStack.add(params)
              params = redoStack.removeAt(redoStack.lastIndex)
            }
          },
          enabled = redoStack.isNotEmpty(),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_redo_button"),
        ) {
          Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.editor_redo))
        }
        Button(
          enabled = !isSaving && sourceBitmap != null,
          onClick = {
            scope.launch {
              isSaving = true
              val fullSrc = ImageEditEngine.loadEditableBitmap(context, imageUri, maxDimension = 3072)
              if (fullSrc != null) {
                val fullFaces = ImageEditEngine.detectNormalizedFaceRects(fullSrc)
                val rendered = ImageEditEngine.renderEditedBitmap(fullSrc, params, fullFaces)
                val saved = ImageEditEngine.saveBitmapAsCopy(context, rendered)
                isSaving = false
                if (saved.isSuccess) {
                  Toast.makeText(context, R.string.editor_saved_toast, Toast.LENGTH_SHORT).show()
                  onSavedCopy()
                } else {
                  Toast.makeText(context, R.string.editor_save_failed, Toast.LENGTH_SHORT).show()
                }
              } else {
                isSaving = false
              }
            }
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_save_copy_button"),
        ) {
          Text(stringResource(R.string.editor_save_copy))
        }
      }

      // Preview canvas + Hold to Compare
      Box(
        modifier =
          Modifier.weight(1f)
            .fillMaxWidth()
            .background(Color.Black)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
      ) {
        val displayed = if (isComparingOriginal) sourceBitmap else previewBitmap
        if (displayed != null) {
          Image(
            bitmap = displayed.asImageBitmap(),
            contentDescription = stringResource(R.string.editor_title),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
          )
        }

        if (isProcessing || isSaving) {
          CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        if (isComparingOriginal) {
          Surface(
            color = Color.Black.copy(alpha = 0.72f),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
          ) {
            Text(
              text = stringResource(R.string.editor_comparing),
              style = MaterialTheme.typography.labelLarge,
              color = Color.White,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
          }
        }

        Surface(
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
          shape = MaterialTheme.shapes.large,
          modifier =
            Modifier.align(Alignment.BottomEnd)
              .padding(8.dp)
              .pointerInput(Unit) {
                detectTapGestures(
                  onPress = {
                    isComparingOriginal = true
                    tryAwaitRelease()
                    isComparingOriginal = false
                  }
                )
              }
              .testTag("editor_compare_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Outlined.Compare, contentDescription = null)
            Text(
              text = stringResource(R.string.editor_compare_hold),
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }

      // Tool controls panel
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
          TabRow(selectedTabIndex = selectedTab) {
            Tab(
              selected = selectedTab == 0,
              onClick = { selectedTab = 0 },
              text = { Text(stringResource(R.string.editor_tab_ai)) },
            )
            Tab(
              selected = selectedTab == 1,
              onClick = { selectedTab = 1 },
              text = { Text(stringResource(R.string.editor_tab_crop)) },
            )
            Tab(
              selected = selectedTab == 2,
              onClick = { selectedTab = 2 },
              text = { Text(stringResource(R.string.editor_tab_adjust)) },
            )
            Tab(
              selected = selectedTab == 3,
              onClick = { selectedTab = 3 },
              text = { Text(stringResource(R.string.editor_tab_filter)) },
            )
          }

          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            when (selectedTab) {
              0 -> {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Button(
                    onClick = {
                      commitParams(
                        params.copy(
                          aiMode =
                            if (params.aiMode == AiEnhanceMode.AUTO_ENHANCE) AiEnhanceMode.NONE
                            else AiEnhanceMode.AUTO_ENHANCE
                        )
                      )
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_auto_enhance_button"),
                  ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                    Text(" ${stringResource(R.string.editor_auto_enhance)}")
                  }
                  Text(
                    text = stringResource(R.string.editor_original_safe),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                Row(
                  modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  val modes =
                    listOf(
                      AiEnhanceMode.NIGHT_PHOTO to R.string.editor_night_photo,
                      AiEnhanceMode.REDUCE_NOISE to R.string.editor_reduce_noise,
                      AiEnhanceMode.SHARPEN to R.string.editor_sharpen,
                      AiEnhanceMode.BRIGHTEN_FACE to R.string.editor_brighten_face,
                    )
                  modes.forEach { (mode, labelRes) ->
                    FilterChip(
                      selected = params.aiMode == mode,
                      onClick = {
                        commitParams(
                          params.copy(
                            aiMode = if (params.aiMode == mode) AiEnhanceMode.NONE else mode
                          )
                        )
                      },
                      label = { Text(stringResource(labelRes)) },
                      modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                  }
                }

                LabeledSlider(
                  label = "${stringResource(R.string.editor_strength)}: ${(params.aiStrength * 100).roundToInt()}%",
                  value = params.aiStrength,
                  range = 0f..1f,
                  onValueChange = { params = params.copy(aiStrength = it) },
                  onChangeFinished = { commitParams(params) },
                )
              }

              1 -> {
                Row(
                  modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedButton(
                    onClick = {
                      commitParams(params.copy(rotationDegrees = (params.rotationDegrees + 90) % 360))
                    },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                  ) {
                    Icon(Icons.Outlined.RotateRight, contentDescription = null)
                    Text(" ${stringResource(R.string.editor_rotate_90)}")
                  }
                  CropAspectRatio.entries.forEach { ratio ->
                    FilterChip(
                      selected = false,
                      onClick = {
                        val rect =
                          when (ratio) {
                            CropAspectRatio.FREE -> RectF(0f, 0f, 1f, 1f)
                            CropAspectRatio.SQUARE -> RectF(0.125f, 0.125f, 0.875f, 0.875f)
                            CropAspectRatio.FOUR_THREE -> RectF(0.05f, 0.125f, 0.95f, 0.875f)
                            CropAspectRatio.SIXTEEN_NINE -> RectF(0f, 0.22f, 1f, 0.78f)
                          }
                        commitParams(params.copy(cropRect = rect))
                      },
                      label = { Text(ratio.label) },
                      modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                  }
                }

                LabeledSlider(
                  label = "${stringResource(R.string.editor_straighten)}: ${params.straightenDegrees.roundToInt()}°",
                  value = params.straightenDegrees,
                  range = -45f..45f,
                  onValueChange = { params = params.copy(straightenDegrees = it) },
                  onChangeFinished = { commitParams(params) },
                )
              }

              2 -> {
                LabeledSlider(
                  label = stringResource(R.string.editor_brightness),
                  value = params.brightness,
                  range = -0.5f..0.5f,
                  onValueChange = { params = params.copy(brightness = it) },
                  onChangeFinished = { commitParams(params) },
                )
                LabeledSlider(
                  label = stringResource(R.string.editor_contrast),
                  value = params.contrast,
                  range = 0.5f..1.8f,
                  onValueChange = { params = params.copy(contrast = it) },
                  onChangeFinished = { commitParams(params) },
                )
                LabeledSlider(
                  label = stringResource(R.string.editor_saturation),
                  value = params.saturation,
                  range = 0f..2f,
                  onValueChange = { params = params.copy(saturation = it) },
                  onChangeFinished = { commitParams(params) },
                )
                LabeledSlider(
                  label = stringResource(R.string.editor_sharpness),
                  value = params.sharpness,
                  range = 0f..1f,
                  onValueChange = { params = params.copy(sharpness = it) },
                  onChangeFinished = { commitParams(params) },
                )
              }

              3 -> {
                Row(
                  modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  PhotoFilterPreset.entries.forEach { preset ->
                    FilterChip(
                      selected = params.filter == preset,
                      onClick = { commitParams(params.copy(filter = preset)) },
                      label = { Text(preset.label) },
                      modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                  }
                }
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                  onClick = { commitParams(EditParams()) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Text(stringResource(R.string.editor_reset))
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LabeledSlider(
  label: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  onChangeFinished: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Slider(
      value = value,
      onValueChange = onValueChange,
      onValueChangeFinished = onChangeFinished,
      valueRange = range,
    )
  }
}

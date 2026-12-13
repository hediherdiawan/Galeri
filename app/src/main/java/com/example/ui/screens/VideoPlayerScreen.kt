package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.ui.components.formatDurationShort
import com.example.vault.VaultChunkDataSource
import com.example.vault.VaultManager
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
  title: String,
  mediaUri: Uri,
  isVaultVideo: Boolean,
  initialPositionMs: Long,
  vaultManager: VaultManager,
  onSavePosition: (Long) -> Unit,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val activity = context as? Activity
  val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

  BackHandler { onBack() }

  // Enforce FLAG_SECURE for Vault video playback & restore portrait orientation on exit
  DisposableEffect(isVaultVideo) {
    val window = activity?.window
    if (isVaultVideo && window != null) {
      window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    onDispose {
      if (isVaultVideo && window != null) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
      }
      activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
  }

  val exoPlayer = remember(mediaUri, isVaultVideo) {
    val factory: DataSource.Factory =
      if (isVaultVideo) {
        DataSource.Factory {
          VaultChunkDataSource(
            fileResolver = { uri -> vaultManager.resolveEncryptedFile(uri.host ?: uri.lastPathSegment ?: "") },
            dekProvider = { vaultManager.currentDekOrNull() },
          )
        }
      } else {
        DefaultDataSource.Factory(context)
      }
    val mediaSource =
      ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(mediaUri))
    ExoPlayer.Builder(context).build().apply {
      setMediaSource(mediaSource)
      if (initialPositionMs > 0L) {
        seekTo(initialPositionMs)
      }
      prepare()
      playWhenReady = true
    }
  }

  var isPlaying by remember { mutableStateOf(true) }
  var currentPosition by remember { mutableLongStateOf(initialPositionMs) }
  var durationMs by remember { mutableLongStateOf(0L) }
  var isScrubbing by remember { mutableStateOf(false) }
  var scrubPosition by remember { mutableLongStateOf(0L) }
  var playbackSpeed by remember { mutableFloatStateOf(1f) }
  var speedMenuExpanded by remember { mutableStateOf(false) }
  var controlsVisible by remember { mutableStateOf(true) }
  var isLandscape by remember { mutableStateOf(false) }
  var seekFeedbackText by remember { mutableStateOf<String?>(null) }
  var gestureHud by remember { mutableStateOf<Pair<Boolean, Int>?>(null) } // true=brightness, false=volume
  var brightnessLevel by remember {
    mutableFloatStateOf(
      activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
    )
  }

  DisposableEffect(exoPlayer) {
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          if (exoPlayer.duration > 0) {
            durationMs = exoPlayer.duration
          }
        }
      }
    exoPlayer.addListener(listener)
    onDispose {
      onSavePosition(exoPlayer.currentPosition)
      exoPlayer.removeListener(listener)
      exoPlayer.release()
    }
  }

  LaunchedEffect(exoPlayer) {
    while (true) {
      if (!isScrubbing) {
        currentPosition = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
      }
      delay(250L)
    }
  }

  LaunchedEffect(seekFeedbackText) {
    if (seekFeedbackText != null) {
      delay(750L)
      seekFeedbackText = null
    }
  }

  LaunchedEffect(gestureHud) {
    if (gestureHud != null) {
      delay(900L)
      gestureHud = null
    }
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(Color.Black)
        .pointerInput(Unit) {
          detectTapGestures(
            onTap = { controlsVisible = !controlsVisible },
            onDoubleTap = { tapOffset ->
              val isLeft = tapOffset.x < size.width / 2f
              val delta = if (isLeft) -10_000L else 10_000L
              val target = (exoPlayer.currentPosition + delta).coerceIn(0L, durationMs.coerceAtLeast(1L))
              exoPlayer.seekTo(target)
              currentPosition = target
              seekFeedbackText = if (isLeft) "-10s" else "+10s"
            },
          )
        }
        .pointerInput(Unit) {
          detectVerticalDragGestures { change, dragAmount ->
            change.consume()
            val isLeft = change.position.x < size.width / 2f
            val deltaFraction = -dragAmount / (size.height.coerceAtLeast(1) * 0.8f)
            if (isLeft) {
              brightnessLevel = (brightnessLevel + deltaFraction).coerceIn(0.05f, 1f)
              activity?.window?.let { win ->
                val lp = win.attributes
                lp.screenBrightness = brightnessLevel
                win.attributes = lp
              }
              gestureHud = true to (brightnessLevel * 100f).roundToInt()
            } else {
              val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
              val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
              val step =
                if (deltaFraction > 0.02f) 1 else if (deltaFraction < -0.02f) -1 else 0
              if (step != 0) {
                val nextVol = (curVol + step).coerceIn(0, maxVol)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                gestureHud = false to ((nextVol * 100f) / maxVol).roundToInt()
              } else {
                gestureHud = false to ((curVol * 100f) / maxVol).roundToInt()
              }
            }
          }
        }
  ) {
    AndroidView(
      factory = { ctx ->
        PlayerView(ctx).apply {
          useController = false
          player = exoPlayer
        }
      },
      update = { view -> view.player = exoPlayer },
      modifier = Modifier.fillMaxSize(),
    )

    // Double-tap 10s feedback pill
    seekFeedbackText?.let { feedback ->
      Surface(
        color = Color.Black.copy(alpha = 0.7f),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.align(Alignment.Center),
      ) {
        Text(
          text = feedback,
          style = MaterialTheme.typography.headlineMedium,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )
      }
    }

    // Brightness / Volume swipe HUD
    gestureHud?.let { (isBright, pct) ->
      Surface(
        color = Color.Black.copy(alpha = 0.72f),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.align(Alignment.Center),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = if (isBright) Icons.Outlined.Brightness6 else Icons.Outlined.VolumeUp,
            contentDescription = null,
            tint = Color.White,
          )
          Text(
            text =
              "${stringResource(if (isBright) R.string.player_brightness else R.string.player_volume)} $pct%",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
          )
        }
      }
    }

    AnimatedVisibility(
      visible = controlsVisible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.TopCenter),
    ) {
      Surface(color = Color.Black.copy(alpha = 0.58f), modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("player_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
              tint = Color.White,
            )
          }
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )

          Box {
            TextButton(
              onClick = { speedMenuExpanded = true },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("player_speed_button"),
            ) {
              Text("${playbackSpeed}x", color = Color.White)
            }
            DropdownMenu(
              expanded = speedMenuExpanded,
              onDismissRequest = { speedMenuExpanded = false },
            ) {
              listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                DropdownMenuItem(
                  text = { Text("${spd}x") },
                  onClick = {
                    playbackSpeed = spd
                    exoPlayer.playbackParameters = PlaybackParameters(spd)
                    speedMenuExpanded = false
                  },
                )
              }
            }
          }

          IconButton(
            onClick = {
              isLandscape = !isLandscape
              activity?.requestedOrientation =
                if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("player_rotate_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.ScreenRotation,
              contentDescription = stringResource(R.string.player_rotate),
              tint = Color.White,
            )
          }

          if (!isVaultVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
            IconButton(
              onClick = {
                val params =
                  PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                activity.enterPictureInPictureMode(params)
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("player_pip_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.PictureInPictureAlt,
                contentDescription = stringResource(R.string.player_pip),
                tint = Color.White,
              )
            }
          }
        }
      }
    }

    AnimatedVisibility(
      visible = controlsVisible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.BottomCenter),
    ) {
      Surface(color = Color.Black.copy(alpha = 0.62f), modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          val sliderPos =
            if (isScrubbing) scrubPosition.toFloat() else currentPosition.toFloat()
          val maxDur = durationMs.coerceAtLeast(1L).toFloat()

          if (isScrubbing) {
            Text(
              text = "${formatDurationShort(scrubPosition)} / ${formatDurationShort(durationMs)}",
              style = MaterialTheme.typography.labelLarge,
              color = Color.White,
              modifier = Modifier.align(Alignment.CenterHorizontally),
            )
          }

          Slider(
            value = sliderPos.coerceIn(0f, maxDur),
            onValueChange = {
              isScrubbing = true
              scrubPosition = it.toLong()
            },
            onValueChangeFinished = {
              exoPlayer.seekTo(scrubPosition)
              currentPosition = scrubPosition
              isScrubbing = false
            },
            valueRange = 0f..maxDur,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = formatDurationShort(currentPosition),
              style = MaterialTheme.typography.labelMedium,
              color = Color.White,
            )

            Row(
              horizontalArrangement = Arrangement.spacedBy(16.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(
                onClick = {
                  val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                  exoPlayer.seekTo(target)
                },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  imageVector = Icons.Filled.Replay10,
                  contentDescription = stringResource(R.string.player_rewind_10),
                  tint = Color.White,
                  modifier = Modifier.size(30.dp),
                )
              }

              IconButton(
                onClick = {
                  if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("player_play_pause_button"),
              ) {
                Icon(
                  imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                  contentDescription =
                    stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                  tint = Color.White,
                  modifier = Modifier.size(38.dp),
                )
              }

              IconButton(
                onClick = {
                  val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs.coerceAtLeast(1L))
                  exoPlayer.seekTo(target)
                },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  imageVector = Icons.Filled.Forward10,
                  contentDescription = stringResource(R.string.player_forward_10),
                  tint = Color.White,
                  modifier = Modifier.size(30.dp),
                )
              }
            }

            Text(
              text = formatDurationShort(durationMs),
              style = MaterialTheme.typography.labelMedium,
              color = Color.White,
            )
          }
        }
      }
    }
  }
}

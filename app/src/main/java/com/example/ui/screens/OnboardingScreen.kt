package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R

private data class OnboardingPage(
  val icon: ImageVector,
  val titleRes: Int,
  val descRes: Int,
)

@Composable
fun OnboardingScreen(
  onFinish: () -> Unit,
  canNavigateBack: Boolean = false,
  onBack: () -> Unit = onFinish,
) {
  if (canNavigateBack) {
    BackHandler { onBack() }
  }

  val pages =
    listOf(
      OnboardingPage(
        icon = Icons.Outlined.PhotoLibrary,
        titleRes = R.string.onboarding_title_1,
        descRes = R.string.onboarding_desc_1,
      ),
      OnboardingPage(
        icon = Icons.Outlined.Search,
        titleRes = R.string.onboarding_title_2,
        descRes = R.string.onboarding_desc_2,
      ),
      OnboardingPage(
        icon = Icons.Outlined.Lock,
        titleRes = R.string.onboarding_title_3,
        descRes = R.string.onboarding_desc_3,
      ),
    )

  var currentPage by rememberSaveable { mutableIntStateOf(0) }

  Surface(
    modifier = Modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(horizontal = 24.dp, vertical = 20.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        modifier =
          Modifier.widthIn(max = 520.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.large,
          ) {
            Text(
              text = stringResource(R.string.onboarding_badge),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
          }
          TextButton(
            onClick = onFinish,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("onboarding_skip_button"),
          ) {
            Text(text = stringResource(R.string.action_skip))
          }
        }

        Spacer(modifier = Modifier.weight(1f))

        AnimatedContent(
          targetState = currentPage,
          transitionSpec = {
            fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith
              fadeOut(spring(stiffness = Spring.StiffnessMediumLow))
          },
          label = "onboarding_page",
        ) { pageIndex ->
          val page = pages[pageIndex]
          Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
          ) {
            Box(
              modifier =
                Modifier.size(112.dp)
                  .clip(MaterialTheme.shapes.extraLarge)
                  .background(
                    Brush.linearGradient(
                      colors = listOf(Color(0xFF2563EB), Color(0xFF7C3AED))
                    )
                  ),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = page.icon,
                contentDescription = stringResource(page.titleRes),
                tint = Color.White,
                modifier = Modifier.size(52.dp),
              )
            }

            Text(
              text = stringResource(page.titleRes),
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onBackground,
              textAlign = TextAlign.Center,
            )

            Text(
              text = stringResource(page.descRes),
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(horizontal = 8.dp),
            )
          }
        }

        Spacer(modifier = Modifier.weight(1f))

        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(bottom = 24.dp),
        ) {
          pages.indices.forEach { index ->
            val active = index == currentPage
            Box(
              modifier =
                Modifier.height(8.dp)
                  .size(width = if (active) 28.dp else 8.dp, height = 8.dp)
                  .clip(CircleShape)
                  .background(
                    if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant
                  )
            )
          }
        }

        Button(
          onClick = {
            if (currentPage < pages.lastIndex) {
              currentPage++
            } else {
              onFinish()
            }
          },
          modifier =
            Modifier.fillMaxWidth()
              .height(56.dp)
              .minimumInteractiveComponentSize()
              .testTag("onboarding_next_button"),
          shape = MaterialTheme.shapes.large,
        ) {
          Text(
            text =
              if (currentPage < pages.lastIndex) stringResource(R.string.action_next)
              else stringResource(R.string.action_get_started),
            style = MaterialTheme.typography.titleMedium,
          )
        }
      }
    }
  }
}

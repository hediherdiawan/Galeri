package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.data.local.SearchHistoryEntity
import com.example.data.search.DictionaryAnalysis
import com.example.ui.components.LuminaTopBar

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
  query: String,
  analysis: DictionaryAnalysis?,
  results: List<MediaItemEntity>,
  history: List<SearchHistoryEntity>,
  totalCount: Int,
  indexedCount: Int,
  faceGroupingConsent: Boolean,
  faceClusters: Map<String, List<MediaItemEntity>>,
  onQueryChange: (String) -> Unit,
  onCommitSearch: (String) -> Unit,
  onClearHistory: () -> Unit,
  onRunIndexNow: () -> Unit,
  onSetFaceGroupingConsent: (Boolean) -> Unit,
  onMediaClick: (MediaItemEntity) -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val suggestions =
    listOf(
      "kucing",
      "pantai malam",
      "struk belanja",
      "foto bulan lalu",
      "video di Bandung",
      "poto motor",
      "kemaren di sawah",
    )

  Column(
    modifier = modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LuminaTopBar(
      title = stringResource(R.string.search_title),
      subtitle = stringResource(R.string.search_subtitle),
      onSettingsClick = onOpenSettings,
      modifier = Modifier.widthIn(max = 880.dp),
    )

    LazyColumn(
      modifier = Modifier.widthIn(max = 880.dp).fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item {
        OutlinedTextField(
          value = query,
          onValueChange = onQueryChange,
          modifier = Modifier.fillMaxWidth().testTag("search_input_field"),
          singleLine = true,
          shape = MaterialTheme.shapes.extraLarge,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions = KeyboardActions(onSearch = { onCommitSearch(query) }),
          placeholder = {
            Text(
              text = stringResource(R.string.search_hint),
              style = MaterialTheme.typography.bodyLarge,
            )
          },
          leadingIcon = {
            Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.search_title))
          },
          trailingIcon = {
            if (query.isNotEmpty()) {
              IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("search_clear_button"),
              ) {
                Icon(Icons.Outlined.Clear, contentDescription = stringResource(R.string.search_clear))
              }
            }
          },
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              focusedBorderColor = MaterialTheme.colorScheme.primary,
              unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
      }

      // On-device indexing progress card
      if (totalCount > 0) {
        item {
          Card(
            shape = MaterialTheme.shapes.large,
            colors =
              CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = stringResource(R.string.search_indexing_status, indexedCount, totalCount),
                  style = MaterialTheme.typography.bodyMedium,
                )
                if (indexedCount < totalCount) {
                  FilledTonalButton(
                    onClick = onRunIndexNow,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("search_index_now_button"),
                  ) {
                    Text(stringResource(R.string.search_index_now))
                  }
                }
              }
              LinearProgressIndicator(
                progress = { (indexedCount.toFloat() / totalCount.coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
      }

      // Live search analysis & results when query is non-empty
      if (query.isNotBlank()) {
        item {
          AnimatedVisibility(visible = analysis != null) {
            if (analysis != null) {
              SearchQuerySummaryCard(analysis = analysis, resultCount = results.size)
            }
          }
        }

        if (results.isEmpty()) {
          item {
            Surface(
              shape = MaterialTheme.shapes.large,
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = stringResource(R.string.search_no_results),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
              )
            }
          }
        } else {
          items(results.chunked(3)) { rowItems ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              rowItems.forEach { item ->
                Box(
                  modifier =
                    Modifier.weight(1f)
                      .aspectRatio(1f)
                      .clip(MaterialTheme.shapes.small)
                      .clickable {
                        onCommitSearch(query)
                        onMediaClick(item)
                      }
                ) {
                  AsyncImage(
                    model = item.contentUri,
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                  )
                  if (item.isVideo) {
                    Icon(
                      imageVector = Icons.Filled.PlayArrow,
                      contentDescription = null,
                      tint = Color.White,
                      modifier =
                        Modifier.align(Alignment.BottomEnd)
                          .padding(6.dp)
                          .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                          .padding(3.dp)
                          .size(16.dp),
                    )
                  }
                }
              }
              repeat(3 - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
          }
        }
      } else {
        // Recent search history
        if (history.isNotEmpty()) {
          item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = stringResource(R.string.search_history_title),
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = onClearHistory) {
                  Text(stringResource(R.string.search_clear_history))
                }
              }
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                history.forEach { entry ->
                  AssistChip(
                    onClick = { onQueryChange(entry.query) },
                    leadingIcon = {
                      Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(entry.query) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                  )
                }
              }
            }
          }
        }

        // Indonesian suggestions
        item {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = stringResource(R.string.search_suggestions_title),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              suggestions.forEach { sample ->
                AssistChip(
                  onClick = {
                    onQueryChange(sample)
                    onCommitSearch(sample)
                  },
                  label = { Text(sample) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                )
              }
            }
          }
        }

        // Optional Face Grouping (Opt-in only)
        item {
          Card(
            shape = MaterialTheme.shapes.large,
            colors =
              CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(Icons.Outlined.Face, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                  text = stringResource(R.string.search_face_opt_in_title),
                  style = MaterialTheme.typography.titleMedium,
                  modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                  onClick = { onSetFaceGroupingConsent(!faceGroupingConsent) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("face_grouping_toggle"),
                ) {
                  Text(
                    stringResource(
                      if (faceGroupingConsent) R.string.search_face_disable
                      else R.string.search_face_enable
                    )
                  )
                }
              }
              Text(
                text = stringResource(R.string.search_face_opt_in_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              if (faceGroupingConsent && faceClusters.isNotEmpty()) {
                Text(
                  text = stringResource(R.string.search_face_groups_title),
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  val clusterEntries = faceClusters.entries.toList()
                  items(clusterEntries.size) { index ->
                    val entry = clusterEntries[index]
                    val cover = entry.value.first()
                    Column(
                      horizontalAlignment = Alignment.CenterHorizontally,
                      modifier =
                        Modifier.width(72.dp)
                          .clickable { onMediaClick(cover) },
                    ) {
                      AsyncImage(
                        model = cover.contentUri,
                        contentDescription = "Person ${index + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(CircleShape),
                      )
                      Spacer(modifier = Modifier.height(4.dp))
                      Text(
                        text = "${entry.value.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      item {
        Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
              text = stringResource(R.string.search_privacy_note),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      item { Spacer(modifier = Modifier.height(16.dp)) }
    }
  }
}

@Composable
private fun SearchQuerySummaryCard(
  analysis: DictionaryAnalysis,
  resultCount: Int,
) {
  Card(
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "$resultCount result(s)",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
      )
      if (analysis.correctedTokens.isNotEmpty()) {
        val corrections =
          analysis.correctedTokens.entries.joinToString(", ") { "${it.key} -> ${it.value}" }
        Text(
          text = "Typo/synonym: $corrections",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (analysis.matchedConcepts.isNotEmpty()) {
        Text(
          text = analysis.matchedConcepts.joinToString(" · ") { it.labelId },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}

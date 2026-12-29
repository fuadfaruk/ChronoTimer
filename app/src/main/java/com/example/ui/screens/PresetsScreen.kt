package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.IntervalConfig
import com.example.model.TimeFormatter
import com.example.model.TimerPreset
import com.example.ui.components.CustomIntervalPresetEditorDialog
import com.example.ui.components.NumberStepper
import com.example.ui.components.fluidPressScale
import com.example.ui.components.fluidPulseHalo
import com.example.ui.theme.RobotoMonoFontFamily
import com.example.ui.theme.contrastingContentColor
import com.example.ui.theme.resolveThemeAccentColor
import com.example.viewmodel.AppTab
import com.example.viewmodel.ChronoViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Immutable
private sealed interface PresetListItem {
  val key: String

  @Immutable
  data class Timer(val preset: TimerPreset, val isCustom: Boolean) : PresetListItem {
    override val key: String = "timer_${preset.id}"
  }

  @Immutable
  data class Interval(val config: IntervalConfig, val isCustom: Boolean) : PresetListItem {
    override val key: String = "interval_${config.id}"
  }
}

@Immutable
private data class RunningTimerSummary(
  val id: String,
  val title: String
)

private val presetColorPalette = listOf(
  0xFF00E5FFL,
  0xFF00E676L,
  0xFFFF9100L,
  0xFFB388FFL,
  0xFFFF5252L
)

@Composable
fun PresetsScreen(
  viewModel: ChronoViewModel,
  modifier: Modifier = Modifier
) {
  val customPresets by viewModel.customPresets.collectAsStateWithLifecycle()
  val customIntervalPresets by viewModel.customIntervalPresets.collectAsStateWithLifecycle()
  val visibleDefaultTimerPresets by viewModel.visibleDefaultTimerPresets.collectAsStateWithLifecycle()
  val visibleDefaultIntervalConfigs by viewModel.visibleDefaultIntervalConfigs.collectAsStateWithLifecycle()
  val defaultsVisibility by viewModel.defaultsVisibility.collectAsStateWithLifecycle()

  // Distinct low-frequency flows so 100ms ticks never recompose the preset list
  val runningBannerFlow = remember(viewModel) {
    viewModel.timerState
      .map { s -> s.timers.firstOrNull { it.isRunning }?.let { RunningTimerSummary(it.id, it.title) } }
      .distinctUntilChanged()
  }
  val runningSignaturesFlow = remember(viewModel) {
    viewModel.timerState
      .map { s ->
        s.timers.filter { it.isRunning }
          .map { it.title to it.initialDurationMillis }
          .toSet()
      }
      .distinctUntilChanged()
  }
  val runningIntervalIdFlow = remember(viewModel) {
    viewModel.intervalState
      .map { if (it.isRunning) it.config.id else null }
      .distinctUntilChanged()
  }

  val runningSummary by runningBannerFlow.collectAsStateWithLifecycle(initialValue = null)
  val runningSignatures by runningSignaturesFlow.collectAsStateWithLifecycle(initialValue = emptySet())
  val runningIntervalId by runningIntervalIdFlow.collectAsStateWithLifecycle(initialValue = null)

  val selectedCategory by viewModel.selectedPresetsCategory.collectAsStateWithLifecycle()
  val categories = remember { listOf("All", "Study", "Break", "Intervals", "Custom") }

  val itemsToShow = remember(
    customPresets,
    customIntervalPresets,
    visibleDefaultTimerPresets,
    visibleDefaultIntervalConfigs,
    selectedCategory
  ) {
    val timerItems = (customPresets + visibleDefaultTimerPresets).map { preset ->
      PresetListItem.Timer(
        preset = preset,
        isCustom = customPresets.any { it.id == preset.id }
      )
    }
    val intervalItems = (customIntervalPresets + visibleDefaultIntervalConfigs).map { config ->
      PresetListItem.Interval(
        config = config,
        isCustom = config.isCustom
      )
    }

    when (selectedCategory) {
      "All" -> timerItems.filter { it.isCustom } +
        intervalItems.filter { it.isCustom } +
        timerItems.filter { !it.isCustom } +
        intervalItems.filter { !it.isCustom }
      "Intervals" -> intervalItems
      "Custom" -> timerItems.filter { it.isCustom || it.preset.category.equals("Custom", ignoreCase = true) } +
        intervalItems.filter { it.isCustom }
      else -> timerItems.filter { it.preset.category.equals(selectedCategory, ignoreCase = true) }
    }
  }

  var isEditMode by remember { mutableStateOf(false) }
  var showAddPresetDialog by remember { mutableStateOf(false) }
  var editingTimerPreset by remember { mutableStateOf<TimerPreset?>(null) }
  var showIntervalEditor by remember { mutableStateOf(false) }
  var editingIntervalPreset by remember { mutableStateOf<IntervalConfig?>(null) }
  var showRemoveAllDefaultsDialog by remember { mutableStateOf(false) }

  BackHandler(enabled = isEditMode) {
    isEditMode = false
  }

  val colorScheme = MaterialTheme.colorScheme
  val fabInteraction = remember { MutableInteractionSource() }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    floatingActionButton = {
      FloatingActionButton(
        onClick = {
          editingTimerPreset = null
          showAddPresetDialog = true
        },
        interactionSource = fabInteraction,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = CircleShape,
        modifier = Modifier
          .fluidPulseHalo(color = MaterialTheme.colorScheme.primary, isActive = true)
          .fluidPressScale(fabInteraction, pressedScale = 0.90f)
          .testTag("add_custom_preset_fab")
      ) {
        Icon(
          imageVector = Icons.Default.Add,
          contentDescription = "Create Custom Preset"
        )
      }
    }
  ) { padding ->
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding),
      contentAlignment = Alignment.TopCenter
    ) {
      val gridColumns = if (maxWidth >= 680.dp) 2 else 1
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 960.dp)
          .padding(horizontal = 16.dp, vertical = 4.dp)
      ) {
      AnimatedVisibility(
        visible = runningSummary != null,
        enter = fadeIn(tween(240)) + expandVertically(),
        exit = fadeOut(tween(180)) + shrinkVertically()
      ) {
        runningSummary?.let { running ->
          val bannerInteraction = remember(running.id) { MutableInteractionSource() }
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 8.dp)
              .fluidPressScale(bannerInteraction)
              .clip(RoundedCornerShape(14.dp))
              .clickable(
                interactionSource = bannerInteraction,
                indication = LocalIndication.current
              ) {
                viewModel.selectTimer(running.id)
                viewModel.setTab(AppTab.TIMER)
              }
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
              ) {
                Icon(
                  imageVector = Icons.Default.HourglassBottom,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.secondary,
                  modifier = Modifier.size(16.dp)
                )
                Text(
                  text = "Running: ${running.title}",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
              RunningBannerCountdownText(viewModel = viewModel, timerId = running.id)
            }
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        LazyRow(
          modifier = Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          items(categories) { category ->
            val isSelected = selectedCategory == category
            val chipInteraction = remember(category) { MutableInteractionSource() }
            FilterChip(
              selected = isSelected,
              onClick = { viewModel.setPresetsCategory(category) },
              interactionSource = chipInteraction,
              label = { Text(category, fontSize = 12.sp) },
              shape = RoundedCornerShape(16.dp),
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
              ),
              modifier = Modifier.fluidPressScale(chipInteraction)
            )
          }
        }

        if (itemsToShow.isNotEmpty() || defaultsVisibility.hasAnyDefaults || isEditMode) {
          if (isEditMode) {
            FilledTonalButton(
              onClick = { isEditMode = false },
              shape = RoundedCornerShape(16.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 36.dp)
                .testTag("presets_edit_done_btn")
            ) {
              Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = stringResource(R.string.presets_done_editing),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
              )
            }
          } else {
            IconButton(
              onClick = { isEditMode = true },
              modifier = Modifier.testTag("presets_edit_mode_btn")
            ) {
              Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = stringResource(R.string.presets_edit_mode_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
              )
            }
          }
        }
      }

      AnimatedVisibility(
        visible = isEditMode,
        enter = fadeIn(tween(200)) + expandVertically(),
        exit = fadeOut(tween(160)) + shrinkVertically()
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
          modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
              )
              Text(
                text = stringResource(R.string.presets_editing_banner),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
              )
            }

            if (defaultsVisibility.hasAnyDefaults) {
              TextButton(
                onClick = { showRemoveAllDefaultsDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("presets_remove_defaults_btn")
              ) {
                Icon(
                  imageVector = Icons.Default.DeleteSweep,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = stringResource(R.string.presets_remove_defaults),
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.error
                )
              }
            }
          }
        }
      }

      if (itemsToShow.isEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
          contentAlignment = Alignment.Center
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = if (selectedCategory == "Custom") "No custom presets yet" else "No presets yet",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "Tap + to create a custom timer or multi-interval preset",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      } else {
        LazyVerticalGrid(
          columns = GridCells.Fixed(gridColumns),
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
          contentPadding = PaddingValues(bottom = 88.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          items(itemsToShow, key = { it.key }) { item ->
            val itemModifier = Modifier.animateItem(
              fadeInSpec = tween(260),
              fadeOutSpec = tween(200),
              placementSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
              )
            )

            when (item) {
              is PresetListItem.Timer -> {
                val preset = item.preset
                val accentColor = resolveThemeAccentColor(preset.colorHex, colorScheme)
                val isTimerActive = (preset.title to preset.durationSeconds * 1000L) in runningSignatures
                val startInteraction = remember(item.key) { MutableInteractionSource() }
                val borderColor by animateColorAsState(
                  targetValue = if (isTimerActive) MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                  animationSpec = tween(280),
                  label = "preset_border_${item.key}"
                )

                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                  border = BorderStroke(1.dp, borderColor),
                  modifier = itemModifier
                    .fillMaxWidth()
                    .then(
                      if (isEditMode && item.isCustom) {
                        Modifier
                          .clip(RoundedCornerShape(14.dp))
                          .clickable {
                            editingTimerPreset = preset
                            showAddPresetDialog = true
                          }
                      } else {
                        Modifier
                      }
                    )
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(
                        start = 14.dp,
                        end = if (isEditMode) 4.dp else 14.dp,
                        top = 8.dp,
                        bottom = 8.dp
                      ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier.weight(1f)
                    ) {
                      Box(
                        modifier = Modifier
                          .size(width = 3.dp, height = 34.dp)
                          .clip(RoundedCornerShape(2.dp))
                          .background(accentColor)
                      )

                      Spacer(modifier = Modifier.width(12.dp))

                      Column {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                          Text(
                            text = preset.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                          )
                          if (isTimerActive) {
                            Text(
                              text = "ACTIVE",
                              fontSize = 9.sp,
                              fontWeight = FontWeight.Bold,
                              color = MaterialTheme.colorScheme.secondary
                            )
                          }
                        }
                        Text(
                          text = "${TimeFormatter.formatDurationSummary(preset.durationSeconds)} • ${preset.category}",
                          fontFamily = RobotoMonoFontFamily,
                          fontSize = 12.sp,
                          color = accentColor,
                          fontWeight = FontWeight.Bold
                        )
                      }
                    }

                    AnimatedContent(
                      targetState = isEditMode,
                      transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = tween(180)))
                          .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.92f, animationSpec = tween(140)))
                      },
                      label = "timer_preset_trailing_${item.key}"
                    ) { editing ->
                      if (editing) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          if (item.isCustom) {
                            IconButton(
                              onClick = {
                                editingTimerPreset = preset
                                showAddPresetDialog = true
                              },
                              modifier = Modifier.testTag("edit_timer_preset_${preset.id}")
                            ) {
                              Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.presets_edit_preset_cd),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                              )
                            }
                          }
                          IconButton(
                            onClick = {
                              if (item.isCustom) {
                                viewModel.deleteCustomPreset(preset.id)
                              } else {
                                viewModel.removeDefaultTimerPreset(preset.id)
                              }
                            },
                            modifier = Modifier.testTag("delete_timer_preset_${preset.id}")
                          ) {
                            Icon(
                              imageVector = Icons.Default.Delete,
                              contentDescription = stringResource(R.string.presets_remove_preset_cd),
                              tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                              modifier = Modifier.size(18.dp)
                            )
                          }
                        }
                      } else {
                        Button(
                          onClick = { viewModel.applyPresetToTimer(preset, startImmediately = true) },
                          interactionSource = startInteraction,
                          colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = contrastingContentColor(accentColor, colorScheme)
                          ),
                          shape = RoundedCornerShape(16.dp),
                          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                          modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(34.dp)
                            .fluidPressScale(startInteraction, pressedScale = 0.91f)
                        ) {
                          Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Start",
                            modifier = Modifier.size(14.dp)
                          )
                          Spacer(modifier = Modifier.width(4.dp))
                          Text(
                            text = "START",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                          )
                        }
                      }
                    }
                  }
                }
              }

              is PresetListItem.Interval -> {
                val config = item.config
                val accentColor = if (config.isMultiStep && config.steps.isNotEmpty()) {
                  resolveThemeAccentColor(config.steps.first().colorHex, colorScheme)
                } else {
                  colorScheme.secondary
                }
                val isRunningThis = runningIntervalId == config.id
                val soundCount = config.steps.count { it.backgroundSound != null }
                val subtitle = if (config.isMultiStep) {
                  val base = "${config.steps.size} intervals • ${TimeFormatter.formatDurationSummary(config.totalDurationSeconds.toLong())}"
                  if (soundCount > 0) "$base • ${soundCount} sound${if (soundCount > 1) "s" else ""}" else base
                } else {
                  "Interval • ${TimeFormatter.formatDurationSummary(config.totalDurationSeconds.toLong())}"
                }
                val startInteraction = remember(item.key) { MutableInteractionSource() }
                val borderColor by animateColorAsState(
                  targetValue = if (isRunningThis) MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                  animationSpec = tween(280),
                  label = "interval_preset_border_${item.key}"
                )

                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                  border = BorderStroke(1.dp, borderColor),
                  modifier = itemModifier
                    .fillMaxWidth()
                    .then(
                      if (isEditMode && item.isCustom) {
                        Modifier
                          .clip(RoundedCornerShape(14.dp))
                          .clickable {
                            editingIntervalPreset = config
                            showIntervalEditor = true
                          }
                      } else {
                        Modifier
                      }
                    )
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(
                        start = 14.dp,
                        end = if (isEditMode) 4.dp else 14.dp,
                        top = 8.dp,
                        bottom = 8.dp
                      ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier.weight(1f)
                    ) {
                      Box(
                        modifier = Modifier
                          .size(width = 3.dp, height = 34.dp)
                          .clip(RoundedCornerShape(2.dp))
                          .background(accentColor)
                      )

                      Spacer(modifier = Modifier.width(12.dp))

                      Column {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                          Icon(
                            imageVector = Icons.Default.DirectionsRun,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(13.dp)
                          )
                          Text(
                            text = config.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                          )
                        }
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                          if (soundCount > 0) {
                            Icon(
                              imageVector = Icons.Default.Headphones,
                              contentDescription = null,
                              tint = MaterialTheme.colorScheme.primary,
                              modifier = Modifier.size(11.dp)
                            )
                          }
                          Text(
                            text = subtitle,
                            fontFamily = RobotoMonoFontFamily,
                            fontSize = 11.sp,
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                          )
                        }
                      }
                    }

                    AnimatedContent(
                      targetState = isEditMode,
                      transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = tween(180)))
                          .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.92f, animationSpec = tween(140)))
                      },
                      label = "interval_preset_trailing_${item.key}"
                    ) { editing ->
                      if (editing) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          if (item.isCustom) {
                            IconButton(
                              onClick = {
                                editingIntervalPreset = config
                                showIntervalEditor = true
                              },
                              modifier = Modifier.testTag("edit_interval_preset_${config.id}")
                            ) {
                              Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.presets_edit_preset_cd),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                              )
                            }
                          }
                          IconButton(
                            onClick = {
                              if (item.isCustom) {
                                viewModel.deleteCustomIntervalPreset(config.id)
                              } else {
                                viewModel.removeDefaultIntervalPreset(config.id)
                              }
                            },
                            modifier = Modifier.testTag("delete_interval_preset_${config.id}")
                          ) {
                            Icon(
                              imageVector = Icons.Default.Delete,
                              contentDescription = stringResource(R.string.presets_remove_preset_cd),
                              tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                              modifier = Modifier.size(18.dp)
                            )
                          }
                        }
                      } else {
                        Button(
                          onClick = { viewModel.applyIntervalPreset(config, startImmediately = true) },
                          interactionSource = startInteraction,
                          colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = contrastingContentColor(accentColor, colorScheme)
                          ),
                          shape = RoundedCornerShape(16.dp),
                          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                          modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(34.dp)
                            .fluidPressScale(startInteraction, pressedScale = 0.91f)
                        ) {
                          Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Start",
                            modifier = Modifier.size(14.dp)
                          )
                          Spacer(modifier = Modifier.width(4.dp))
                          Text(
                            text = "START",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                          )
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
    }

    if (showAddPresetDialog) {
      val targetTimerPreset = editingTimerPreset
      AddCustomPresetDialog(
        defaultCategory = if (selectedCategory in listOf("Study", "Break", "Custom")) selectedCategory else "Custom",
        editingPreset = targetTimerPreset,
        onDismiss = {
          showAddPresetDialog = false
          editingTimerPreset = null
        },
        onSave = { title, durationSeconds, category, colorHex ->
          if (targetTimerPreset != null) {
            viewModel.updateCustomPreset(
              presetId = targetTimerPreset.id,
              title = title,
              durationSeconds = durationSeconds,
              category = category,
              colorHex = colorHex
            )
          } else {
            viewModel.addCustomPreset(title, durationSeconds, category, colorHex)
          }
          showAddPresetDialog = false
          editingTimerPreset = null
        },
        onDelete = targetTimerPreset?.let { preset ->
          {
            viewModel.deleteCustomPreset(preset.id)
            showAddPresetDialog = false
            editingTimerPreset = null
          }
        },
        onCreateIntervalPreset = if (targetTimerPreset == null) {
          {
            showAddPresetDialog = false
            editingIntervalPreset = null
            showIntervalEditor = true
          }
        } else {
          null
        }
      )
    }

    if (showIntervalEditor) {
      CustomIntervalPresetEditorDialog(
        viewModel = viewModel,
        editingPreset = editingIntervalPreset,
        onDismiss = { showIntervalEditor = false },
        onSave = { savedPreset ->
          val intervalState = viewModel.intervalState.value
          viewModel.saveCustomIntervalPreset(
            preset = savedPreset,
            selectAfterSave = intervalState.config.id == savedPreset.id || !intervalState.isRunning
          )
          showIntervalEditor = false
        },
        onDelete = { presetId ->
          viewModel.deleteCustomIntervalPreset(presetId)
          showIntervalEditor = false
        }
      )
    }

    if (showRemoveAllDefaultsDialog) {
      AlertDialog(
        onDismissRequest = { showRemoveAllDefaultsDialog = false },
        icon = {
          Icon(
            imageVector = Icons.Default.DeleteSweep,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error
          )
        },
        title = {
          Text(
            text = "Remove All Defaults?",
            fontWeight = FontWeight.Bold
          )
        },
        text = {
          Text(
            text = "This removes all default quick timer presets, default intervals, and default study presets. Your custom presets remain untouched.",
            style = MaterialTheme.typography.bodyMedium
          )
        },
        confirmButton = {
          Button(
            onClick = {
              viewModel.removeAllDefaults()
              showRemoveAllDefaultsDialog = false
            },
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.error,
              contentColor = MaterialTheme.colorScheme.onError
            ),
            modifier = Modifier.testTag("presets_confirm_remove_all_defaults_btn")
          ) {
            Text("Remove All", fontWeight = FontWeight.Bold)
          }
        },
        dismissButton = {
          TextButton(onClick = { showRemoveAllDefaultsDialog = false }) {
            Text("Cancel")
          }
        }
      )
    }
  }
}

@Composable
private fun RunningBannerCountdownText(
  viewModel: ChronoViewModel,
  timerId: String
) {
  val textFlow = remember(viewModel, timerId) {
    viewModel.timerState
      .map { s ->
        val millis = s.timers.find { it.id == timerId }?.remainingMillis ?: 0L
        TimeFormatter.formatTimer(millis)
      }
      .distinctUntilChanged()
  }
  val initialText = remember(timerId) {
    val millis = viewModel.timerState.value.timers.find { it.id == timerId }?.remainingMillis ?: 0L
    TimeFormatter.formatTimer(millis)
  }
  val formatted by textFlow.collectAsStateWithLifecycle(initialValue = initialText)

  Text(
    text = formatted,
    fontFamily = RobotoMonoFontFamily,
    fontSize = 13.sp,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colorScheme.onSecondaryContainer
  )
}

@Composable
fun AddCustomPresetDialog(
  defaultCategory: String = "Custom",
  editingPreset: TimerPreset? = null,
  onDismiss: () -> Unit,
  onSave: (title: String, durationSeconds: Long, category: String, colorHex: Long) -> Unit,
  onDelete: (() -> Unit)? = null,
  onCreateIntervalPreset: (() -> Unit)? = null
) {
  val initialHours = remember(editingPreset) {
    editingPreset?.let { (it.durationSeconds / 3600L).toInt().coerceIn(0, 12) } ?: 0
  }
  val initialMinutes = remember(editingPreset) {
    editingPreset?.let {
      val mins = ((it.durationSeconds % 3600L) / 60L).toInt().coerceIn(0, 59)
      if (initialHours == 0 && mins == 0) 1 else mins
    } ?: 25
  }
  var title by remember(editingPreset) { mutableStateOf(editingPreset?.title ?: "") }
  var category by remember(editingPreset, defaultCategory) {
    mutableStateOf(editingPreset?.category ?: defaultCategory)
  }
  var selectedColor by remember(editingPreset) {
    mutableLongStateOf(editingPreset?.colorHex ?: presetColorPalette.first())
  }
  var hours by remember(editingPreset) { mutableIntStateOf(initialHours) }
  var minutes by remember(editingPreset) { mutableIntStateOf(initialMinutes) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = stringResource(
            if (editingPreset != null) R.string.presets_edit_study_preset_title
            else R.string.presets_new_study_preset_title
          ),
          fontWeight = FontWeight.Bold
        )
        if (editingPreset != null && onDelete != null) {
          IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("timer_preset_editor_delete_btn")
          ) {
            Icon(
              imageVector = Icons.Default.Delete,
              contentDescription = stringResource(R.string.presets_remove_preset_cd),
              tint = MaterialTheme.colorScheme.error
            )
          }
        }
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("Title") },
          placeholder = { Text("e.g. Essay Writing, Math Problem Set") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          listOf("Study", "Break", "Custom").forEach { cat ->
            val isSelected = category == cat
            FilterChip(
              selected = isSelected,
              onClick = { category = cat },
              label = { Text(cat, fontSize = 11.sp) },
              shape = RoundedCornerShape(12.dp)
            )
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            text = "Color",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          val dialogColorScheme = MaterialTheme.colorScheme
          presetColorPalette.forEach { colorHex ->
            val isColorSelected = selectedColor == colorHex
            val swatchColor = resolveThemeAccentColor(colorHex, dialogColorScheme)
            val dotSize by animateDpAsState(
              targetValue = if (isColorSelected) 24.dp else 19.dp,
              animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
              ),
              label = "preset_dot_size"
            )
            Box(
              modifier = Modifier
                .size(dotSize)
                .clip(CircleShape)
                .background(swatchColor)
                .border(
                  width = if (isColorSelected) 2.dp else 0.dp,
                  color = if (isColorSelected) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                  shape = CircleShape
                )
                .clickable { selectedColor = colorHex }
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly
        ) {
          NumberStepper(
            value = hours,
            label = "Hours",
            onValueChange = { nextHours ->
              hours = nextHours
              if (nextHours == 0 && minutes < 1) {
                minutes = 1
              }
            },
            min = 0,
            max = 12,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
          )
          NumberStepper(
            value = minutes,
            label = "Mins",
            onValueChange = { minutes = it },
            min = if (hours > 0) 0 else 1,
            max = 59,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
          )
        }

        if (onCreateIntervalPreset != null) {
          OutlinedButton(
            onClick = onCreateIntervalPreset,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Icon(
              imageVector = Icons.Default.DirectionsRun,
              contentDescription = null,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Create Multi-Interval Preset with Sounds", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val totalSec = hours * 3600L + minutes * 60L
          onSave(
            title.ifBlank { "Study Session" },
            if (totalSec > 0L) totalSec else 1500L,
            category.ifBlank { "Custom" },
            selectedColor
          )
        }
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}

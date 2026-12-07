package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.IntervalConfig
import com.example.model.IntervalPhase
import com.example.model.TimeFormatter
import com.example.ui.components.AnimatedAudioWaves
import com.example.ui.components.CircularProgressTimerArc
import com.example.ui.components.CustomIntervalPresetEditorDialog
import com.example.ui.components.FluidAnimatedValue
import com.example.ui.components.IntervalSoundPickerDialog
import com.example.ui.components.WhiteNoiseSheet
import com.example.ui.components.fluidPressScale
import com.example.ui.components.fluidPulseHalo
import com.example.ui.theme.RobotoMonoFontFamily
import com.example.ui.theme.contrastingContentColor
import com.example.ui.theme.resolveThemeAccentColor
import com.example.util.NoiseProfile
import com.example.viewmodel.ChronoViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Immutable
private data class IntervalScreenMeta(
  val config: IntervalConfig,
  val phase: IntervalPhase,
  val currentSet: Int,
  val currentStepIndex: Int,
  val isRunning: Boolean,
  val hasStarted: Boolean,
  val isCompletionRinging: Boolean
)

@Immutable
private data class IntervalAudioMeta(
  val whiteNoiseEnabled: Boolean,
  val isWhiteNoisePlaying: Boolean,
  val whiteNoiseProfile: NoiseProfile,
  val customAudioUri: String?,
  val customAudioName: String?,
  val quickAddSeconds: Int
)

@Immutable
private data class IntervalTimelineSection(
  val key: String,
  val title: String,
  val durationSeconds: Int,
  val accentColorHex: Long,
  val phase: IntervalPhase,
  val setNumber: Int,
  val stepIndex: Int,
  val detailLabel: String,
  val showAudioIcon: Boolean,
  val hasAudio: Boolean,
  val isMultiStep: Boolean
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IntervalScreen(
  viewModel: ChronoViewModel,
  modifier: Modifier = Modifier,
  standbyTopPadding: Dp = 0.dp,
  standbyBottomPadding: Dp = 0.dp,
  standbyStartPadding: Dp = 0.dp,
  standbyEndPadding: Dp = 0.dp
) {
  val metaFlow = remember(viewModel) {
    viewModel.intervalState
      .map { s ->
        IntervalScreenMeta(
          config = s.config,
          phase = s.phase,
          currentSet = s.currentSet,
          currentStepIndex = s.currentStepIndex,
          isRunning = s.isRunning,
          hasStarted = s.hasStarted,
          isCompletionRinging = s.isCompletionRinging
        )
      }
      .distinctUntilChanged()
  }
  val audioMetaFlow = remember(viewModel) {
    viewModel.settings
      .map { s ->
        IntervalAudioMeta(
          whiteNoiseEnabled = s.whiteNoiseEnabled,
          isWhiteNoisePlaying = s.isWhiteNoisePlaying,
          whiteNoiseProfile = s.whiteNoiseProfile,
          customAudioUri = s.customAudioUri,
          customAudioName = s.customAudioName,
          quickAddSeconds = s.quickAddSeconds
        )
      }
      .distinctUntilChanged()
  }

  val initialMeta = remember(viewModel) {
    val s = viewModel.intervalState.value
    IntervalScreenMeta(
      config = s.config,
      phase = s.phase,
      currentSet = s.currentSet,
      currentStepIndex = s.currentStepIndex,
      isRunning = s.isRunning,
      hasStarted = s.hasStarted,
      isCompletionRinging = s.isCompletionRinging
    )
  }
  val initialAudioMeta = remember(viewModel) {
    val s = viewModel.settings.value
    IntervalAudioMeta(
      whiteNoiseEnabled = s.whiteNoiseEnabled,
      isWhiteNoisePlaying = s.isWhiteNoisePlaying,
      whiteNoiseProfile = s.whiteNoiseProfile,
      customAudioUri = s.customAudioUri,
      customAudioName = s.customAudioName,
      quickAddSeconds = s.quickAddSeconds
    )
  }

  val meta by metaFlow.collectAsStateWithLifecycle(initialValue = initialMeta)
  val audioMeta by audioMetaFlow.collectAsStateWithLifecycle(initialValue = initialAudioMeta)
  val customIntervalPresets by viewModel.customIntervalPresets.collectAsStateWithLifecycle()
  val visibleDefaultIntervalConfigs by viewModel.visibleDefaultIntervalConfigs.collectAsStateWithLifecycle()

  var showPresetEditor by remember { mutableStateOf(false) }
  var editingPreset by remember { mutableStateOf<IntervalConfig?>(null) }
  var showWhiteNoiseSheet by remember { mutableStateOf(false) }
  var showStepSoundPicker by remember { mutableStateOf(false) }
  var showEditQuickAddDialog by remember { mutableStateOf(false) }
  var pendingRemoveDefaultInterval by remember { mutableStateOf<IntervalConfig?>(null) }

  val config = meta.config
  val currentStep = config.steps.getOrNull(meta.currentStepIndex)
  val isFocusMode = meta.hasStarted
  val isRunning = meta.isRunning
  val quickAddSec = audioMeta.quickAddSeconds
  val quickAddLabel = remember(quickAddSec) { formatQuickAddButtonLabel(quickAddSec) }

  val colorScheme = MaterialTheme.colorScheme
  val targetPhaseColor = when {
    meta.phase == IntervalPhase.FINISHED -> colorScheme.tertiary
    config.isMultiStep && currentStep != null -> resolveThemeAccentColor(currentStep.colorHex, colorScheme)
    meta.phase == IntervalPhase.READY -> colorScheme.primary
    meta.phase == IntervalPhase.PREPARE -> colorScheme.tertiary
    meta.phase == IntervalPhase.WORK -> colorScheme.secondary
    meta.phase == IntervalPhase.REST -> colorScheme.primary
    else -> colorScheme.primary
  }

  val phaseColor by animateColorAsState(
    targetValue = targetPhaseColor,
    animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
    label = "interval_phase_color"
  )

  val phaseBadgeText = if (config.isMultiStep && currentStep != null) {
    when (meta.phase) {
      IntervalPhase.FINISHED -> "SESSION COMPLETE!"
      else -> {
        val stepPart = "STEP ${meta.currentStepIndex + 1}/${config.steps.size}"
        val cyclePart = if (config.repeatCount > 1) " • CYCLE ${meta.currentSet}/${config.repeatCount}" else ""
        "${currentStep.name.uppercase()} • $stepPart$cyclePart"
      }
    }
  } else {
    val phaseTitle = when (meta.phase) {
      IntervalPhase.READY -> "READY TO STUDY"
      IntervalPhase.PREPARE -> "GET READY"
      IntervalPhase.WORK -> "STUDY FOCUS"
      IntervalPhase.REST -> "BREAK TIME"
      IntervalPhase.FINISHED -> "SESSION COMPLETE!"
    }
    "$phaseTitle • SET ${meta.currentSet}/${config.sets}"
  }

  val dialStatusLabel = if (config.isMultiStep) {
    when (meta.phase) {
      IntervalPhase.FINISHED -> ""
      else -> "FOCUSING"
    }
  } else {
    when (meta.phase) {
      IntervalPhase.PREPARE -> "GET READY"
      IntervalPhase.WORK -> "FOCUSING"
      IntervalPhase.REST -> "BREAK TIME"
      else -> ""
    }
  }

  val layoutDirection = LocalLayoutDirection.current
  val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()
  val cutoutTop = cutoutInsets.calculateTopPadding()
  val cutoutBottom = cutoutInsets.calculateBottomPadding()
  val cutoutStart = cutoutInsets.calculateStartPadding(layoutDirection)
  val cutoutEnd = cutoutInsets.calculateEndPadding(layoutDirection)

  // Smoothly animate outer clearance so system bars hiding/showing never triggers a layout snap
  val topPad by animateDpAsState(
    targetValue = if (isFocusMode) maxOf(20.dp, cutoutTop + 8.dp) else standbyTopPadding + 8.dp,
    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    label = "interval_top_pad"
  )
  val bottomPad by animateDpAsState(
    targetValue = if (isFocusMode) maxOf(20.dp, cutoutBottom + 8.dp) else standbyBottomPadding + 8.dp,
    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    label = "interval_bottom_pad"
  )
  val startPad by animateDpAsState(
    targetValue = if (isFocusMode) cutoutStart else standbyStartPadding,
    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    label = "interval_start_pad"
  )
  val endPad by animateDpAsState(
    targetValue = if (isFocusMode) cutoutEnd else standbyEndPadding,
    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    label = "interval_end_pad"
  )

  val resetInteraction = remember { MutableInteractionSource() }
  val startPauseInteraction = remember { MutableInteractionSource() }
  val quickAddInteraction = remember { MutableInteractionSource() }
  val skipChipInteraction = remember { MutableInteractionSource() }

  val targetStartBg = if (isFocusMode && isRunning) colorScheme.error else targetPhaseColor
  val startBtnBgColor by animateColorAsState(
    targetValue = targetStartBg,
    animationSpec = tween(350, easing = FastOutSlowInEasing),
    label = "interval_start_bg"
  )
  val startBtnContentColor by animateColorAsState(
    targetValue = contrastingContentColor(targetStartBg, colorScheme),
    animationSpec = tween(350, easing = FastOutSlowInEasing),
    label = "interval_start_content"
  )
  val quickAddBorderAlpha by animateFloatAsState(
    targetValue = if (isFocusMode) 0f else 0.55f,
    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
    label = "interval_quick_add_border_alpha"
  )

  val canSkip = (config.isMultiStep && (config.steps.size > 1 || config.repeatCount > 1)) ||
    (!config.isMultiStep && meta.phase != IntervalPhase.READY && meta.phase != IntervalPhase.FINISHED)

  val timelineSections = remember(config) {
    if (config.isMultiStep && config.steps.isNotEmpty()) {
      val totalCycles = config.repeatCount.coerceAtLeast(1)
      buildList {
        for (cycle in 1..totalCycles) {
          config.steps.forEachIndexed { idx, step ->
            val stepSoundBadge = if (step.backgroundSound == NoiseProfile.CUSTOM_AUDIO && !step.customAudioName.isNullOrBlank()) {
              step.customAudioName
            } else {
              step.backgroundSound?.shortLabel ?: "Silent"
            }
            val detail = if (totalCycles > 1) "C$cycle • $stepSoundBadge" else stepSoundBadge
            add(
              IntervalTimelineSection(
                key = "c${cycle}_s${idx}_${step.id}",
                title = step.name,
                durationSeconds = step.durationSeconds,
                accentColorHex = step.colorHex,
                phase = IntervalPhase.WORK,
                setNumber = cycle,
                stepIndex = idx,
                detailLabel = detail,
                showAudioIcon = true,
                hasAudio = step.backgroundSound != null,
                isMultiStep = true
              )
            )
          }
        }
      }
    } else {
      val totalSets = config.sets.coerceAtLeast(1)
      buildList {
        if (config.warmupSec > 0) {
          add(
            IntervalTimelineSection(
              key = "std_prepare",
              title = "Get Ready",
              durationSeconds = config.warmupSec,
              accentColorHex = 0xFFFF9100L,
              phase = IntervalPhase.PREPARE,
              setNumber = 1,
              stepIndex = 0,
              detailLabel = "Warm-up",
              showAudioIcon = false,
              hasAudio = false,
              isMultiStep = false
            )
          )
        }
        for (setNum in 1..totalSets) {
          add(
            IntervalTimelineSection(
              key = "std_work_$setNum",
              title = "Study $setNum",
              durationSeconds = config.workSec,
              accentColorHex = 0xFF00E676L,
              phase = IntervalPhase.WORK,
              setNumber = setNum,
              stepIndex = 0,
              detailLabel = "Focus",
              showAudioIcon = false,
              hasAudio = true,
              isMultiStep = false
            )
          )
          if (setNum < totalSets && config.restSec > 0) {
            add(
              IntervalTimelineSection(
                key = "std_rest_$setNum",
                title = "Break $setNum",
                durationSeconds = config.restSec,
                accentColorHex = 0xFF00E5FFL,
                phase = IntervalPhase.REST,
                setNumber = setNum,
                stepIndex = 0,
                detailLabel = "Break",
                showAudioIcon = false,
                hasAudio = false,
                isMultiStep = false
              )
            )
          }
        }
      }
    }
  }

  val activeSectionIndex = remember(timelineSections, config, meta.phase, meta.currentSet, meta.currentStepIndex) {
    when {
      timelineSections.isEmpty() || meta.phase == IntervalPhase.FINISHED -> -1
      config.isMultiStep -> {
        val stepCount = config.steps.size.coerceAtLeast(1)
        ((meta.currentSet - 1).coerceAtLeast(0) * stepCount + meta.currentStepIndex)
          .coerceIn(0, timelineSections.lastIndex)
      }
      meta.phase == IntervalPhase.READY -> 0
      else -> {
        timelineSections.indexOfFirst {
          it.phase == meta.phase && it.setNumber == meta.currentSet
        }.let { if (it >= 0) it else 0 }
      }
    }
  }

  val timelineListState = rememberLazyListState()
  LaunchedEffect(activeSectionIndex, config.id) {
    if (activeSectionIndex in timelineSections.indices) {
      timelineListState.animateScrollToItem(activeSectionIndex)
    }
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val contentOuterPadH = if (maxWidth < 360.dp) 14.dp else 20.dp
    val availableWidth = (maxWidth - startPad - endPad - contentOuterPadH * 2).coerceAtLeast(220.dp)
    val availableHeight = (maxHeight - topPad - bottomPad).coerceAtLeast(180.dp)
    val isLandscapeSplit = availableWidth >= 520.dp && availableWidth > availableHeight && availableHeight < 520.dp
    val isCompactHeight = availableHeight < 580.dp
    val hasTimeline = timelineSections.isNotEmpty()
    val paneWidth = if (isLandscapeSplit) (availableWidth * 0.54f) else availableWidth
    val isNarrowControls = paneWidth < 330.dp

    val dialStandbySize = if (isLandscapeSplit) {
      minOf(availableHeight * 0.66f, availableWidth * 0.34f, 236.dp).coerceAtLeast(136.dp)
    } else {
      when {
        isCompactHeight && hasTimeline -> minOf(availableWidth * 0.54f, 176.dp).coerceAtLeast(144.dp)
        isCompactHeight -> minOf(availableWidth * 0.60f, 196.dp).coerceAtLeast(152.dp)
        hasTimeline -> minOf(availableWidth * 0.64f, 218.dp).coerceAtLeast(160.dp)
        else -> minOf(availableWidth * 0.68f, 244.dp).coerceAtLeast(168.dp)
      }
    }
    val dialFocusSize = if (isLandscapeSplit) {
      minOf(availableHeight * 0.74f, availableWidth * 0.36f, 268.dp).coerceAtLeast(148.dp)
    } else {
      when {
        isCompactHeight && hasTimeline -> minOf(availableWidth * 0.60f, 192.dp).coerceAtLeast(152.dp)
        isCompactHeight -> minOf(availableWidth * 0.66f, 220.dp).coerceAtLeast(160.dp)
        hasTimeline -> minOf(availableWidth * 0.70f, 246.dp).coerceAtLeast(168.dp)
        else -> minOf(availableWidth * 0.74f, 276.dp).coerceAtLeast(176.dp)
      }
    }
    val dialHeightDp by animateDpAsState(
      targetValue = if (isFocusMode) dialFocusSize else dialStandbySize,
      animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
      label = "interval_dial_height"
    )
    val dialMorphScaleState = animateFloatAsState(
      targetValue = if (isFocusMode) 1f else (dialStandbySize.value / dialFocusSize.value),
      animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
      label = "interval_dial_morph_scale"
    )

    val primaryButtonWidth by animateDpAsState(
      targetValue = if (isFocusMode) {
        if (isNarrowControls) 114.dp else 136.dp
      } else {
        if (isNarrowControls) 132.dp else 148.dp
      },
      animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
      label = "interval_primary_btn_width"
    )
    val actionRowGap by animateDpAsState(
      targetValue = if (isNarrowControls) 10.dp else if (isFocusMode) 16.dp else 18.dp,
      animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
      label = "interval_action_row_gap"
    )
    val quickAddWidth by animateDpAsState(
      targetValue = if (isFocusMode) {
        if (isNarrowControls) 72.dp else 88.dp
      } else {
        if (isNarrowControls) 54.dp else 58.dp
      },
      animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
      label = "interval_quick_add_width"
    )
    val quickAddHeight by animateDpAsState(
      targetValue = if (isFocusMode) 60.dp else 58.dp,
      animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
      label = "interval_quick_add_height"
    )
    val resetHorizontalPad = if (isNarrowControls) 14.dp else 20.dp

    val vGapSmall = if (isCompactHeight) 8.dp else 12.dp
    val vGapDial by animateDpAsState(
      targetValue = when {
        isCompactHeight -> 10.dp
        isFocusMode -> 22.dp
        else -> 14.dp
      },
      animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
      label = "interval_dial_gap"
    )
    val vGapControls by animateDpAsState(
      targetValue = when {
        isCompactHeight -> 14.dp
        isFocusMode -> 32.dp
        else -> 18.dp
      },
      animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
      label = "interval_controls_gap"
    )

    val outerPaddingModifier = Modifier.padding(
      start = startPad + contentOuterPadH,
      end = endPad + contentOuterPadH,
      top = topPad,
      bottom = bottomPad
    )

    val presetChipsSection: @Composable () -> Unit = {
      // 1. Standby-only Preset Options (removed smoothly when timer starts)
      AnimatedVisibility(
        visible = !isFocusMode,
        enter = fadeIn(tween(durationMillis = 300, delayMillis = 50, easing = FastOutSlowInEasing)) +
          expandVertically(
            animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
            expandFrom = Alignment.Bottom
          ),
        exit = fadeOut(tween(durationMillis = 190, easing = FastOutSlowInEasing)) +
          shrinkVertically(
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
            shrinkTowards = Alignment.Bottom
          )
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.Center
          ) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              visibleDefaultIntervalConfigs.forEach { defaultConfig ->
                val isSelected = config.id == defaultConfig.id
                val chipInteraction = remember(defaultConfig.id) { MutableInteractionSource() }
                Surface(
                  shape = RoundedCornerShape(16.dp),
                  color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                  } else {
                    Color.Transparent
                  },
                  border = if (isSelected) {
                    null
                  } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                  },
                  modifier = Modifier
                    .fluidPressScale(chipInteraction)
                    .clip(RoundedCornerShape(16.dp))
                    .combinedClickable(
                      interactionSource = chipInteraction,
                      indication = LocalIndication.current,
                      onClick = { viewModel.selectIntervalConfig(defaultConfig) },
                      onLongClick = { pendingRemoveDefaultInterval = defaultConfig }
                    )
                    .testTag("interval_default_preset_chip_${defaultConfig.id}")
                ) {
                  Text(
                    text = defaultConfig.name.substringBefore(" ("),
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) {
                      MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                      MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                  )
                }
              }

              customIntervalPresets.forEach { preset ->
                val isSelected = config.id == preset.id
                val chipInteraction = remember(preset.id) { MutableInteractionSource() }
                FilterChip(
                  selected = isSelected,
                  onClick = { viewModel.selectIntervalConfig(preset) },
                  interactionSource = chipInteraction,
                  label = {
                    Text(
                      text = preset.name,
                      fontSize = 12.sp,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                  },
                  shape = RoundedCornerShape(16.dp),
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                  ),
                  modifier = Modifier
                    .fluidPressScale(chipInteraction)
                    .testTag("interval_custom_preset_chip_${preset.id}")
                )
              }

              val addChipInteraction = remember { MutableInteractionSource() }
              FilterChip(
                selected = false,
                onClick = {
                  editingPreset = null
                  showPresetEditor = true
                },
                interactionSource = addChipInteraction,
                label = {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                      imageVector = Icons.Default.Add,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                      text = "Custom",
                      fontSize = 12.sp,
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.primary
                    )
                  }
                },
                shape = RoundedCornerShape(16.dp),
                border = FilterChipDefaults.filterChipBorder(
                  enabled = true,
                  selected = false,
                  borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                  .fluidPressScale(addChipInteraction)
                  .testTag("interval_add_preset_chip")
              )
            }
          }

          AnimatedVisibility(
            visible = config.isCustom && config.isMultiStep,
            enter = fadeIn(tween(240)) + expandVertically(),
            exit = fadeOut(tween(180)) + shrinkVertically()
          ) {
            Column {
              Spacer(modifier = Modifier.height(8.dp))
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = config.name,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.Bold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                    Text(
                      text = "${config.steps.size} intervals • ${TimeFormatter.formatDurationSummary(config.totalDurationSeconds.toLong())}" +
                        if (config.repeatCount > 1) " • ${config.repeatCount}x cycles" else "",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      fontFamily = RobotoMonoFontFamily
                    )
                  }

                  IconButton(
                    onClick = {
                      editingPreset = config
                      showPresetEditor = true
                    },
                    modifier = Modifier.testTag("interval_edit_preset_btn")
                  ) {
                    Icon(
                      imageVector = Icons.Default.Edit,
                      contentDescription = "Edit Custom Preset",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(vGapSmall))
        }
      }
    }

    val phaseHeaderRow: @Composable () -> Unit = {
      // 2. Step & Phase Options Row (kept visible in focus mode)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .animateContentSize(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = phaseColor.copy(alpha = 0.12f),
          border = BorderStroke(1.dp, phaseColor.copy(alpha = 0.6f))
        ) {
          Row(
            modifier = Modifier
              .padding(horizontal = 14.dp, vertical = 5.dp)
              .animateContentSize(
                animationSpec = spring(
                  dampingRatio = Spring.DampingRatioMediumBouncy,
                  stiffness = Spring.StiffnessMediumLow
                )
              ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Box(
              modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(phaseColor)
            )
            FluidAnimatedValue(targetState = phaseBadgeText) { text ->
              Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = phaseColor,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }

        AnimatedVisibility(
          visible = canSkip,
          enter = fadeIn(tween(220)) + expandHorizontally(tween(260, easing = FastOutSlowInEasing)),
          exit = fadeOut(tween(160)) + shrinkHorizontally(tween(220, easing = FastOutSlowInEasing))
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
              modifier = Modifier
                .fluidPressScale(skipChipInteraction)
                .clip(RoundedCornerShape(16.dp))
                .clickable(
                  interactionSource = skipChipInteraction,
                  indication = LocalIndication.current
                ) { viewModel.skipToNextIntervalStep() }
                .testTag("interval_skip_btn")
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.SkipNext,
                  contentDescription = "Next Step",
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(15.dp)
                )
                Text(
                  text = "Next",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface
                )
              }
            }
          }
        }
      }
    }

    val soundStatusPill: @Composable () -> Unit = {
      // 3. Music Animation Pill (kept visible in focus mode)
      if (config.isMultiStep && currentStep != null) {
        val stepSound = currentStep.backgroundSound
        val stepCustomUri = currentStep.customAudioUri ?: audioMeta.customAudioUri
        val stepCustomName = currentStep.customAudioName ?: audioMeta.customAudioName
        val isCustomAudioConfigured = stepSound != NoiseProfile.CUSTOM_AUDIO || !stepCustomUri.isNullOrBlank()
        val isPlayingStepSound = meta.isRunning && stepSound != null && isCustomAudioConfigured && audioMeta.isWhiteNoisePlaying

        val soundPillInteraction = remember { MutableInteractionSource() }
        val soundPillBg by animateColorAsState(
          targetValue = if (isPlayingStepSound) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
          } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
          },
          animationSpec = tween(300),
          label = "interval_sound_bg"
        )
        val soundPillBorder by animateColorAsState(
          targetValue = if (isPlayingStepSound) MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
          animationSpec = tween(300),
          label = "interval_sound_border"
        )

        Surface(
          shape = RoundedCornerShape(18.dp),
          color = soundPillBg,
          border = BorderStroke(1.dp, soundPillBorder),
          modifier = Modifier
            .fluidPressScale(soundPillInteraction)
            .animateContentSize()
            .clip(RoundedCornerShape(18.dp))
            .clickable(
              interactionSource = soundPillInteraction,
              indication = LocalIndication.current
            ) { showStepSoundPicker = true }
            .testTag("interval_sound_status_pill")
        ) {
          Row(
            modifier = Modifier
              .widthIn(max = 268.dp)
              .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            if (isPlayingStepSound) {
              AnimatedAudioWaves(color = MaterialTheme.colorScheme.secondary)
            } else {
              Icon(
                imageVector = if (stepSound != null) Icons.Default.Headphones else Icons.AutoMirrored.Filled.VolumeOff,
                contentDescription = null,
                tint = if (stepSound != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
              )
            }
            val stepSoundLabel = when {
              stepSound == NoiseProfile.CUSTOM_AUDIO && !stepCustomName.isNullOrBlank() -> stepCustomName
              stepSound == NoiseProfile.CUSTOM_AUDIO && !isCustomAudioConfigured -> "Pick Custom Audio"
              else -> stepSound?.shortLabel
            }
            Text(
              text = if (stepSoundLabel != null) {
                if (isPlayingStepSound) "Playing: $stepSoundLabel" else "Step Sound: $stepSoundLabel"
              } else {
                "Silent Step • Tap to Set"
              },
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = if (isPlayingStepSound) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      } else {
        val isStandardNoisePlaying = meta.isRunning &&
          meta.phase == IntervalPhase.WORK &&
          audioMeta.whiteNoiseEnabled &&
          audioMeta.isWhiteNoisePlaying
        val soundPillInteraction = remember { MutableInteractionSource() }
        val soundPillBg by animateColorAsState(
          targetValue = when {
            isStandardNoisePlaying -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
            audioMeta.whiteNoiseEnabled -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
          },
          animationSpec = tween(300),
          label = "interval_std_sound_bg"
        )
        val soundPillBorder by animateColorAsState(
          targetValue = if (isStandardNoisePlaying) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
          animationSpec = tween(300),
          label = "interval_std_sound_border"
        )

        Surface(
          shape = RoundedCornerShape(18.dp),
          color = soundPillBg,
          border = BorderStroke(1.dp, soundPillBorder),
          modifier = Modifier
            .fluidPressScale(soundPillInteraction)
            .animateContentSize()
            .clip(RoundedCornerShape(18.dp))
            .clickable(
              interactionSource = soundPillInteraction,
              indication = LocalIndication.current
            ) { showWhiteNoiseSheet = true }
            .testTag("interval_sound_status_pill")
        ) {
          Row(
            modifier = Modifier
              .widthIn(max = 268.dp)
              .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            if (isStandardNoisePlaying) {
              AnimatedAudioWaves(color = MaterialTheme.colorScheme.secondary)
            } else {
              Icon(
                imageVector = if (audioMeta.whiteNoiseEnabled) Icons.Default.Headphones else Icons.AutoMirrored.Filled.VolumeOff,
                contentDescription = null,
                tint = if (audioMeta.whiteNoiseEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
              )
            }

            val isCustomSelected = audioMeta.whiteNoiseProfile == NoiseProfile.CUSTOM_AUDIO &&
              !audioMeta.customAudioName.isNullOrBlank()
            val pillLabel = when {
              isStandardNoisePlaying && isCustomSelected -> "Playing: ${audioMeta.customAudioName}"
              isStandardNoisePlaying -> "Study Noise: Active"
              audioMeta.whiteNoiseEnabled && isCustomSelected -> "Audio: ${audioMeta.customAudioName}"
              audioMeta.whiteNoiseEnabled -> "Study Noise: On"
              else -> "Study Noise: Off"
            }

            Text(
              text = pillLabel,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = if (isStandardNoisePlaying) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false)
            )

            IconButton(
              onClick = { viewModel.toggleWhiteNoise() },
              modifier = Modifier
                .size(24.dp)
                .testTag("interval_white_noise_quick_switch")
            ) {
              Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = "Toggle Focus Audio",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
              )
            }
          }
        }
      }
    }

    val dialSection: @Composable () -> Unit = {
      // 4. Persistent Morphing Time Animation Dial
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(dialHeightDp)
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .requiredSize(dialFocusSize)
            .graphicsLayer {
              val s = dialMorphScaleState.value
              scaleX = s
              scaleY = s
            }
        ) {
          IntervalDialContainer(
            viewModel = viewModel,
            isRunning = isRunning,
            phaseColor = phaseColor,
            size = dialFocusSize,
            statusLabel = dialStatusLabel
          )
        }
      }
    }

    val timelineSection: @Composable () -> Unit = {
      // 5. All Available Steps / Intervals Timeline (kept visible in standby, running, and paused so user can skip to any section)
      if (timelineSections.isNotEmpty()) {
        Spacer(modifier = Modifier.height(if (isLandscapeSplit) 10.dp else vGapDial))
        LazyRow(
          state = timelineListState,
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          itemsIndexed(timelineSections, key = { _, section -> section.key }) { idx, section ->
            val isActive = idx == activeSectionIndex && meta.phase != IntervalPhase.FINISHED
            val isCompleted = meta.phase == IntervalPhase.FINISHED ||
              (meta.phase != IntervalPhase.READY && activeSectionIndex >= 0 && idx < activeSectionIndex)
            val sectionColor = resolveThemeAccentColor(section.accentColorHex, colorScheme)
            val stepInteraction = remember(section.key) { MutableInteractionSource() }
            val stepScaleState = animateFloatAsState(
              targetValue = if (isActive) 1.03f else 1f,
              animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
              ),
              label = "step_scale_$idx"
            )
            val stepBg by animateColorAsState(
              targetValue = if (isActive) sectionColor.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
              animationSpec = tween(280),
              label = "step_bg_$idx"
            )

            Surface(
              shape = RoundedCornerShape(12.dp),
              color = stepBg,
              border = BorderStroke(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) sectionColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
              ),
              modifier = Modifier
                .widthIn(min = 116.dp, max = 160.dp)
                .graphicsLayer {
                  val s = stepScaleState.value
                  scaleX = s
                  scaleY = s
                }
                .fluidPressScale(stepInteraction)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                  interactionSource = stepInteraction,
                  indication = LocalIndication.current
                ) {
                  if (section.isMultiStep) {
                    viewModel.jumpToIntervalStep(section.stepIndex, section.setNumber)
                  } else {
                    viewModel.jumpToStandardIntervalPhase(section.phase, section.setNumber)
                  }
                }
                .testTag("interval_timeline_step_$idx")
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                  if (isCompleted) {
                    Icon(
                      imageVector = Icons.Default.CheckCircle,
                      contentDescription = "Completed",
                      tint = MaterialTheme.colorScheme.secondary,
                      modifier = Modifier.size(12.dp)
                    )
                  } else {
                    Box(
                      modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(sectionColor)
                    )
                  }
                  Text(
                    text = section.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isActive) sectionColor else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }

                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Text(
                    text = TimeFormatter.formatDurationSummary(section.durationSeconds.toLong()),
                    fontFamily = RobotoMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                  Text(
                    text = "•",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.outline
                  )
                  if (section.showAudioIcon) {
                    Icon(
                      imageVector = if (section.hasAudio) Icons.Default.Headphones else Icons.AutoMirrored.Filled.VolumeOff,
                      contentDescription = null,
                      tint = if (section.hasAudio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(11.dp)
                    )
                  }
                  Text(
                    text = section.detailLabel,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }
            }
          }
        }
      }
    }

    val actionControlsRow: @Composable () -> Unit = {
      // 6. Unified Morphing Action Controls Row ([RESET (only when paused)] [START/PAUSE/RESUME] [+5m])
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
      ) {
        AnimatedVisibility(
          visible = isFocusMode && !isRunning,
          enter = fadeIn(tween(260)) +
            expandHorizontally(
              animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
              expandFrom = Alignment.End
            ) +
            scaleIn(initialScale = 0.85f),
          exit = fadeOut(tween(180)) +
            shrinkHorizontally(
              animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
              shrinkTowards = Alignment.End
            ) +
            scaleOut(targetScale = 0.85f)
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
              onClick = { viewModel.resetInterval() },
              interactionSource = resetInteraction,
              shape = RoundedCornerShape(32.dp),
              contentPadding = PaddingValues(horizontal = resetHorizontalPad, vertical = 0.dp),
              modifier = Modifier
                .height(60.dp)
                .fluidPressScale(resetInteraction)
                .testTag("interval_reset_btn")
            ) {
              Text(
                text = "RESET",
                fontWeight = FontWeight.Bold,
                fontSize = if (isNarrowControls) 13.sp else 15.sp,
                softWrap = false,
                maxLines = 1
              )
            }
            Spacer(modifier = Modifier.width(actionRowGap))
          }
        }

        Button(
          onClick = {
            if (isFocusMode && isRunning) viewModel.pauseInterval() else viewModel.startInterval()
          },
          interactionSource = startPauseInteraction,
          colors = ButtonDefaults.buttonColors(
            containerColor = startBtnBgColor,
            contentColor = startBtnContentColor
          ),
          shape = RoundedCornerShape(32.dp),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
          modifier = Modifier
            .height(60.dp)
            .width(primaryButtonWidth)
            .fluidPulseHalo(color = startBtnBgColor, isActive = !isFocusMode || isRunning)
            .fluidPressScale(startPauseInteraction)
            .testTag("interval_start_pause_btn")
        ) {
          val buttonLabel = when {
            !isFocusMode -> "START"
            isRunning -> "PAUSE"
            else -> "RESUME"
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
          ) {
            AnimatedVisibility(
              visible = !isFocusMode,
              enter = fadeIn(tween(220)) +
                expandHorizontally(tween(260, easing = FastOutSlowInEasing)),
              exit = fadeOut(tween(150)) +
                shrinkHorizontally(tween(220, easing = FastOutSlowInEasing))
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Default.PlayArrow,
                  contentDescription = "Start",
                  modifier = Modifier.size(if (isNarrowControls) 22.dp else 26.dp)
                )
                Spacer(modifier = Modifier.width(if (isNarrowControls) 4.dp else 8.dp))
              }
            }
            FluidAnimatedValue(targetState = buttonLabel) { labelText ->
              Text(
                text = labelText,
                fontWeight = FontWeight.Bold,
                fontSize = if (isNarrowControls) 14.sp else 16.sp,
                softWrap = false,
                maxLines = 1
              )
            }
          }
        }

        Spacer(modifier = Modifier.width(actionRowGap))

        Surface(
          shape = RoundedCornerShape(32.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
          border = if (quickAddBorderAlpha > 0.01f) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = quickAddBorderAlpha))
          } else {
            null
          },
          modifier = Modifier
            .width(quickAddWidth)
            .height(quickAddHeight)
            .fluidPressScale(quickAddInteraction, pressedScale = 0.90f)
            .clip(RoundedCornerShape(32.dp))
            .combinedClickable(
              interactionSource = quickAddInteraction,
              indication = LocalIndication.current,
              onClick = {
                if (isFocusMode) {
                  viewModel.addTimeToInterval(quickAddSec.toLong())
                } else {
                  showEditQuickAddDialog = true
                }
              },
              onLongClick = {
                if (!isFocusMode) showEditQuickAddDialog = true
              }
            )
            .testTag("interval_quick_add_btn")
        ) {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
          ) {
            val displayQuickText = if (isFocusMode) quickAddLabel.replace("\n", " ") else quickAddLabel
            val isMultiLineStandby = !isFocusMode && quickAddLabel.contains("\n")
            Text(
              text = displayQuickText,
              fontFamily = RobotoMonoFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = when {
                isFocusMode -> 15.sp
                isMultiLineStandby -> 11.sp
                else -> 14.sp
              },
              lineHeight = if (isMultiLineStandby) 13.sp else 16.sp,
              textAlign = TextAlign.Center,
              maxLines = if (isMultiLineStandby) 2 else 1,
              softWrap = isMultiLineStandby,
              color = if (isFocusMode) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
            )
            AnimatedVisibility(
              visible = !isFocusMode,
              enter = fadeIn(tween(220)) +
                expandVertically(tween(240, easing = FastOutSlowInEasing)),
              exit = fadeOut(tween(150)) +
                shrinkVertically(tween(200, easing = FastOutSlowInEasing))
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(modifier = Modifier.height(1.dp))
                Icon(
                  imageVector = Icons.Default.Edit,
                  contentDescription = "Customize quick-add time",
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(11.dp)
                )
              }
            }
          }
        }
      }
    }

    if (isLandscapeSplit) {
      Row(
        modifier = Modifier
          .fillMaxSize()
          .then(outerPaddingModifier),
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .weight(0.42f)
            .fillMaxHeight(),
          contentAlignment = Alignment.Center
        ) {
          dialSection()
        }

        Column(
          modifier = Modifier
            .weight(0.58f)
            .widthIn(max = 500.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center
        ) {
          presetChipsSection()
          phaseHeaderRow()
          Spacer(modifier = Modifier.height(8.dp))
          soundStatusPill()
          timelineSection()
          Spacer(modifier = Modifier.height(vGapControls))
          actionControlsRow()
        }
      }
    } else {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .then(outerPaddingModifier),
        contentAlignment = Alignment.Center
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp)
            .verticalScroll(rememberScrollState()),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = if (isCompactHeight && !isFocusMode) Arrangement.Top else Arrangement.Center
        ) {
          presetChipsSection()
          phaseHeaderRow()
          Spacer(modifier = Modifier.height(8.dp))
          soundStatusPill()
          Spacer(modifier = Modifier.height(vGapDial))
          dialSection()
          timelineSection()
          Spacer(modifier = Modifier.height(vGapControls))
          actionControlsRow()
        }
      }
    }
  }

  if (showPresetEditor) {
    CustomIntervalPresetEditorDialog(
      viewModel = viewModel,
      editingPreset = editingPreset,
      onDismiss = { showPresetEditor = false },
      onSave = { savedPreset ->
        viewModel.saveCustomIntervalPreset(savedPreset, selectAfterSave = true)
        showPresetEditor = false
      },
      onDelete = { presetId ->
        viewModel.deleteCustomIntervalPreset(presetId)
        showPresetEditor = false
      }
    )
  }

  if (showStepSoundPicker && config.isMultiStep && currentStep != null) {
    val stepIndex = meta.currentStepIndex
    IntervalSoundPickerDialog(
      viewModel = viewModel,
      intervalName = currentStep.name,
      selectedSound = currentStep.backgroundSound,
      selectedCustomAudioUri = currentStep.customAudioUri,
      selectedCustomAudioName = currentStep.customAudioName,
      onSelect = { chosenSound, customUri, customName ->
        viewModel.updateActiveIntervalStepSound(
          stepIndex = stepIndex,
          sound = chosenSound,
          customAudioUri = customUri,
          customAudioName = customName
        )
        viewModel.stopWhiteNoisePreview()
        showStepSoundPicker = false
      },
      onPickCustomAudioUri = { uri ->
        viewModel.takeAudioPermissionAndResolveName(uri) { uriStr, displayName ->
          viewModel.updateActiveIntervalStepSound(
            stepIndex = stepIndex,
            sound = NoiseProfile.CUSTOM_AUDIO,
            customAudioUri = uriStr,
            customAudioName = displayName
          )
        }
        viewModel.stopWhiteNoisePreview()
        showStepSoundPicker = false
      },
      onDismiss = {
        viewModel.stopWhiteNoisePreview()
        showStepSoundPicker = false
      }
    )
  }

  if (showWhiteNoiseSheet) {
    WhiteNoiseSheet(
      viewModel = viewModel,
      onDismiss = { showWhiteNoiseSheet = false }
    )
  }

  if (showEditQuickAddDialog) {
    EditQuickAddDialog(
      initialTotalSeconds = audioMeta.quickAddSeconds,
      onDismiss = { showEditQuickAddDialog = false },
      onConfirm = { mins, secs ->
        viewModel.setQuickAddIncrement(mins, secs)
        showEditQuickAddDialog = false
      }
    )
  }

  pendingRemoveDefaultInterval?.let { targetConfig ->
    AlertDialog(
      onDismissRequest = { pendingRemoveDefaultInterval = null },
      title = {
        Text(
          text = "Remove Default Interval?",
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Text(
          text = "Remove \"${targetConfig.name.substringBefore(" (")}\" or remove all default interval presets?",
          style = MaterialTheme.typography.bodyMedium
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.removeDefaultIntervalPreset(targetConfig.id)
            pendingRemoveDefaultInterval = null
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
          )
        ) {
          Text("Remove", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          TextButton(onClick = { pendingRemoveDefaultInterval = null }) {
            Text("Cancel")
          }
          TextButton(
            onClick = {
              viewModel.removeAllDefaultIntervalPresets()
              pendingRemoveDefaultInterval = null
            }
          ) {
            Text(
              text = "Remove All",
              color = MaterialTheme.colorScheme.error,
              fontWeight = FontWeight.SemiBold
            )
          }
        }
      }
    )
  }

  if (meta.isCompletionRinging) {
    val alarmTransition = rememberInfiniteTransition(label = "interval_alarm_ring_pulse")
    val alarmScaleState = alarmTransition.animateFloat(
      initialValue = 0.92f,
      targetValue = 1.14f,
      animationSpec = infiniteRepeatable(
        animation = tween(550, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse
      ),
      label = "interval_alarm_scale"
    )
    val alarmTiltState = alarmTransition.animateFloat(
      initialValue = -10f,
      targetValue = 10f,
      animationSpec = infiniteRepeatable(
        animation = tween(220, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse
      ),
      label = "interval_alarm_tilt"
    )

    AlertDialog(
      onDismissRequest = { viewModel.dismissIntervalAlarm() },
      icon = {
        Box(
          modifier = Modifier
            .size(56.dp)
            .fluidPulseHalo(color = MaterialTheme.colorScheme.tertiary, isActive = true),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = Icons.Default.NotificationsActive,
            contentDescription = "Interval Session Complete",
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier
              .size(40.dp)
              .graphicsLayer {
                val s = alarmScaleState.value
                scaleX = s
                scaleY = s
                rotationZ = alarmTiltState.value
              }
          )
        }
      },
      title = {
        Text(
          text = "Interval Session Complete!",
          fontWeight = FontWeight.Bold,
          fontSize = 20.sp
        )
      },
      text = {
        Text(
          text = "Completed ${config.name} (${TimeFormatter.formatDurationSummary(config.totalDurationSeconds.toLong())}). Great focus!",
          style = MaterialTheme.typography.bodyMedium
        )
      },
      confirmButton = {
        Button(
          onClick = { viewModel.dismissIntervalAlarm() },
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
          ),
          modifier = Modifier.testTag("interval_completion_done_btn")
        ) {
          Text("Done", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(
          onClick = { viewModel.restartInterval() },
          modifier = Modifier.testTag("interval_completion_restart_btn")
        ) {
          Text("Restart")
        }
      }
    )
  }
}

@Composable
private fun IntervalDialContainer(
  viewModel: ChronoViewModel,
  isRunning: Boolean,
  phaseColor: Color,
  size: Dp,
  statusLabel: String
) {
  val dialFlow = remember(viewModel) {
    viewModel.intervalState
      .map { it.progressInPhase to it.phaseRemainingMillis }
      .distinctUntilChanged()
  }
  val initialPair = remember(viewModel) {
    val s = viewModel.intervalState.value
    s.progressInPhase to s.phaseRemainingMillis
  }
  val (progress, remainingMillis) = dialFlow.collectAsStateWithLifecycle(initialValue = initialPair).value

  CircularProgressTimerArc(
    progress = progress,
    remainingMillis = remainingMillis,
    isRunning = isRunning,
    timerColor = phaseColor,
    size = size,
    showStatusLabel = statusLabel.isNotBlank(),
    statusLabel = statusLabel
  )
}

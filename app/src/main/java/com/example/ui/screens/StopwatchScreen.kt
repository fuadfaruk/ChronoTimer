package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.LapItem
import com.example.model.StopwatchStats
import com.example.model.TimeFormatter
import java.util.Locale
import com.example.ui.components.FluidAnimatedValue
import com.example.ui.components.StopwatchAnalogDigitalDial
import com.example.ui.components.fluidPressScale
import com.example.ui.components.fluidPulseHalo
import com.example.ui.theme.RobotoMonoFontFamily
import com.example.viewmodel.ChronoViewModel

@Composable
fun StopwatchScreen(
  viewModel: ChronoViewModel,
  modifier: Modifier = Modifier
) {
  // Controls & laps only recompose on start/pause/reset/lap events—never on 16ms elapsed ticks
  val controlsState by viewModel.stopwatchControlsState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  val hasLaps = controlsState.laps.isNotEmpty()

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isLandscapeSplit = (maxWidth >= 560.dp && maxWidth > maxHeight) || (maxWidth >= 700.dp)
    val isCompactHeight = maxHeight < 460.dp
    val isNarrowWidth = maxWidth < 360.dp

    val sideBtnSize = if (isNarrowWidth) 50.dp else 58.dp
    val mainBtnWidth = if (isNarrowWidth) 126.dp else 140.dp
    val mainBtnHeight = if (isCompactHeight) 52.dp else 60.dp
    val controlsGap = if (isNarrowWidth) 12.dp else 18.dp

    if (isLandscapeSplit) {
      val dialTarget = if (hasLaps) {
        minOf(maxHeight * 0.62f, maxWidth * 0.34f, 250.dp).coerceAtLeast(136.dp)
      } else {
        minOf(maxHeight * 0.64f, maxWidth * 0.42f, 260.dp).coerceAtLeast(136.dp)
      }
      val dialSize by animateDpAsState(
        targetValue = dialTarget,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "sw_landscape_dial_size"
      )

      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(
          modifier = Modifier
            .then(if (hasLaps) Modifier.weight(1f) else Modifier.widthIn(max = 520.dp))
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center
        ) {
          StopwatchDialSection(viewModel = viewModel, size = dialSize)

          Spacer(modifier = Modifier.height(if (isCompactHeight) 14.dp else 20.dp))

          StopwatchControlsRow(
            isRunning = controlsState.isRunning,
            hasElapsed = controlsState.hasElapsed,
            sideBtnSize = sideBtnSize,
            mainBtnWidth = mainBtnWidth,
            mainBtnHeight = mainBtnHeight,
            controlsGap = controlsGap,
            onReset = { viewModel.resetStopwatch() },
            onStartPause = {
              if (controlsState.isRunning) viewModel.pauseStopwatch() else viewModel.startStopwatch()
            },
            onLap = { viewModel.recordLap() }
          )
        }

        if (hasLaps) {
          Column(
            modifier = Modifier
              .weight(1f)
              .fillMaxHeight()
              .widthIn(max = 480.dp)
          ) {
            StopwatchLapsSection(
              laps = controlsState.laps,
              stats = controlsState.stats,
              onShare = {
                shareLaps(context, viewModel)
              },
              modifier = Modifier.fillMaxSize()
            )
          }
        }
      }
    } else {
      val dialTarget = if (hasLaps) {
        minOf(maxWidth * 0.60f, maxHeight * 0.38f, 240.dp).coerceAtLeast(140.dp)
      } else {
        minOf(maxWidth * 0.68f, maxHeight * 0.46f, 260.dp).coerceAtLeast(150.dp)
      }
      val dialSize by animateDpAsState(
        targetValue = dialTarget,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "sw_portrait_dial_size"
      )

      if (maxHeight < 360.dp) {
        // Extreme compact split-screen fallback: allow whole view to scroll cleanly
        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center
        ) {
          StopwatchDialSection(viewModel = viewModel, size = dialSize)

          Spacer(modifier = Modifier.height(14.dp))

          StopwatchControlsRow(
            isRunning = controlsState.isRunning,
            hasElapsed = controlsState.hasElapsed,
            sideBtnSize = sideBtnSize,
            mainBtnWidth = mainBtnWidth,
            mainBtnHeight = mainBtnHeight,
            controlsGap = controlsGap,
            onReset = { viewModel.resetStopwatch() },
            onStartPause = {
              if (controlsState.isRunning) viewModel.pauseStopwatch() else viewModel.startStopwatch()
            },
            onLap = { viewModel.recordLap() }
          )

          if (hasLaps) {
            Spacer(modifier = Modifier.height(14.dp))
            StopwatchLapsSection(
              laps = controlsState.laps,
              stats = controlsState.stats,
              onShare = { shareLaps(context, viewModel) },
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 240.dp)
            )
          }
        }
      } else {
        val topSpacerWeight by animateFloatAsState(
          targetValue = if (hasLaps) 0.001f else 0.30f,
          animationSpec = tween(320, easing = FastOutSlowInEasing),
          label = "sw_top_weight"
        )
        val bottomWeight by animateFloatAsState(
          targetValue = if (hasLaps) 1f else 0.70f,
          animationSpec = tween(320, easing = FastOutSlowInEasing),
          label = "sw_bottom_weight"
        )

        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 8.dp),
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          Spacer(modifier = Modifier.weight(topSpacerWeight.coerceAtLeast(0.001f)))
          Spacer(modifier = Modifier.height(8.dp))

          StopwatchDialSection(viewModel = viewModel, size = dialSize)

          Spacer(modifier = Modifier.height(if (isCompactHeight) 14.dp else 20.dp))

          StopwatchControlsRow(
            isRunning = controlsState.isRunning,
            hasElapsed = controlsState.hasElapsed,
            sideBtnSize = sideBtnSize,
            mainBtnWidth = mainBtnWidth,
            mainBtnHeight = mainBtnHeight,
            controlsGap = controlsGap,
            onReset = { viewModel.resetStopwatch() },
            onStartPause = {
              if (controlsState.isRunning) viewModel.pauseStopwatch() else viewModel.startStopwatch()
            },
            onLap = { viewModel.recordLap() }
          )

          Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 16.dp))

          Box(
            modifier = Modifier
              .widthIn(max = 560.dp)
              .fillMaxWidth()
              .weight(bottomWeight.coerceAtLeast(0.001f))
          ) {
            androidx.compose.animation.AnimatedVisibility(
              visible = hasLaps,
              enter = fadeIn(tween(240)) + expandVertically(),
              exit = fadeOut(tween(180)) + shrinkVertically(),
              modifier = Modifier.fillMaxSize()
            ) {
              StopwatchLapsSection(
                laps = controlsState.laps,
                stats = controlsState.stats,
                onShare = { shareLaps(context, viewModel) },
                modifier = Modifier.fillMaxSize()
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StopwatchControlsRow(
  isRunning: Boolean,
  hasElapsed: Boolean,
  sideBtnSize: Dp,
  mainBtnWidth: Dp,
  mainBtnHeight: Dp,
  controlsGap: Dp,
  onReset: () -> Unit,
  onStartPause: () -> Unit,
  onLap: () -> Unit
) {
  val resetInteraction = remember { MutableInteractionSource() }
  val startPauseInteraction = remember { MutableInteractionSource() }
  val lapInteraction = remember { MutableInteractionSource() }

  val primaryBtnColor by animateColorAsState(
    targetValue = if (isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    animationSpec = tween(320, easing = FastOutSlowInEasing),
    label = "stopwatch_btn_color"
  )
  val primaryContentColor by animateColorAsState(
    targetValue = if (isRunning) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
    animationSpec = tween(320, easing = FastOutSlowInEasing),
    label = "stopwatch_btn_content"
  )

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically
  ) {
    FilledTonalButton(
      onClick = onReset,
      enabled = hasElapsed && !isRunning,
      interactionSource = resetInteraction,
      shape = CircleShape,
      modifier = Modifier
        .size(sideBtnSize)
        .fluidPressScale(resetInteraction)
        .testTag("stopwatch_reset_btn"),
      contentPadding = PaddingValues(0.dp)
    ) {
      Icon(
        imageVector = Icons.Default.Refresh,
        contentDescription = "Reset Stopwatch",
        tint = if (hasElapsed && !isRunning)
          MaterialTheme.colorScheme.onSurface
        else
          MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        modifier = Modifier.size(22.dp)
      )
    }

    Spacer(modifier = Modifier.width(controlsGap))

    Button(
      onClick = onStartPause,
      interactionSource = startPauseInteraction,
      colors = ButtonDefaults.buttonColors(
        containerColor = primaryBtnColor,
        contentColor = primaryContentColor
      ),
      shape = RoundedCornerShape(32.dp),
      modifier = Modifier
        .height(mainBtnHeight)
        .width(mainBtnWidth)
        .fluidPulseHalo(color = primaryBtnColor, isActive = isRunning)
        .fluidPressScale(startPauseInteraction)
        .testTag("stopwatch_start_pause_btn")
    ) {
      FluidAnimatedValue(targetState = isRunning) { running ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = if (running) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = if (running) "Pause" else "Start",
            modifier = Modifier.size(26.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = if (running) "PAUSE" else "START",
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            maxLines = 1,
            softWrap = false
          )
        }
      }
    }

    Spacer(modifier = Modifier.width(controlsGap))

    FilledTonalButton(
      onClick = onLap,
      enabled = isRunning,
      interactionSource = lapInteraction,
      shape = CircleShape,
      modifier = Modifier
        .size(sideBtnSize)
        .fluidPressScale(lapInteraction)
        .testTag("stopwatch_lap_btn"),
      contentPadding = PaddingValues(0.dp)
    ) {
      Icon(
        imageVector = Icons.Default.Flag,
        contentDescription = "Record Lap",
        tint = if (isRunning)
          MaterialTheme.colorScheme.primary
        else
          MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        modifier = Modifier.size(22.dp)
      )
    }
  }
}

@Composable
private fun StopwatchLapsSection(
  laps: List<LapItem>,
  stats: StopwatchStats,
  onShare: () -> Unit,
  modifier: Modifier = Modifier
) {
  Column(modifier = modifier) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = "LAPS (${laps.size})",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )

      IconButton(
        onClick = onShare,
        modifier = Modifier.size(36.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Share,
          contentDescription = "Share Lap Times",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp)
        )
      }
    }

    LazyColumn(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f),
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      itemsIndexed(laps, key = { _, lap -> lap.lapNumber }) { index, lap ->
        val isFastest = stats.bestLapIndex == index
        val isSlowest = stats.worstLapIndex == index
        val cardColor by animateColorAsState(
          targetValue = when {
            isFastest -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            isSlowest -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
          },
          animationSpec = tween(300),
          label = "lap_card_color"
        )

        Surface(
          shape = RoundedCornerShape(10.dp),
          color = cardColor,
          modifier = Modifier
            .fillMaxWidth()
            .animateItem(
              fadeInSpec = tween(250),
              fadeOutSpec = tween(200),
              placementSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
              )
            )
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = String.format(Locale.US, "Lap %02d", lap.lapNumber),
              fontFamily = RobotoMonoFontFamily,
              fontWeight = FontWeight.Normal,
              fontSize = 14.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
              text = TimeFormatter.formatStopwatch(lap.lapTimeMillis),
              fontFamily = RobotoMonoFontFamily,
              fontWeight = FontWeight.SemiBold,
              fontSize = 15.sp,
              color = when {
                isFastest -> MaterialTheme.colorScheme.secondary
                isSlowest -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onBackground
              }
            )
          }
        }
      }
    }
  }
}

private fun shareLaps(context: android.content.Context, viewModel: ChronoViewModel) {
  val current = viewModel.stopwatchState.value
  val summary = StringBuilder("ChronoTimer Laps\n\n")
  summary.append("Total Time: ${TimeFormatter.formatStopwatch(current.elapsedMillis)}\n")
  current.laps.forEach { lap ->
    summary.append("Lap ${lap.lapNumber}: ${TimeFormatter.formatStopwatch(lap.lapTimeMillis)}\n")
  }
  val intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, summary.toString())
  }
  context.startActivity(Intent.createChooser(intent, "Share Lap Times"))
}

@Composable
private fun StopwatchDialSection(
  viewModel: ChronoViewModel,
  size: Dp
) {
  val state by viewModel.stopwatchState.collectAsStateWithLifecycle()
  StopwatchAnalogDigitalDial(
    elapsedMillis = state.elapsedMillis,
    isRunning = state.isRunning,
    size = size,
    modifier = Modifier.testTag("stopwatch_dial")
  )
}

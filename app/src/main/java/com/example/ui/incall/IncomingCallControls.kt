package com.example.ui.incall

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ui.theme.LocalADailerColors
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

enum class SlideDirection {
  LEFT_TO_RIGHT,
  RIGHT_TO_LEFT,
}

@Composable
fun IncomingCallerPhotoBackdrop(
  photoUri: String?,
  isRinging: Boolean,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val semantic = LocalADailerColors.current
  val infiniteTransition = rememberInfiniteTransition(label = "incoming_backdrop")

  val kenBurnsScale by
    infiniteTransition.animateFloat(
      initialValue = 1.06f,
      targetValue = if (isRinging) 1.20f else 1.10f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 4400, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "backdropScale",
    )

  val driftProgress by
    infiniteTransition.animateFloat(
      initialValue = -1f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 5600, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "backdropDrift",
    )

  val glowPulse by
    infiniteTransition.animateFloat(
      initialValue = 0.20f,
      targetValue = if (isRinging) 0.44f else 0.24f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "backdropGlow",
    )

  val baseGradient =
    remember(semantic.inCallBackground) {
      Brush.verticalGradient(
        colors = listOf(semantic.inCallBackground, Color(0xFF0E1729), semantic.inCallBackground)
      )
    }
  val ambientGlowBrush =
    remember(semantic.callGreen) {
      Brush.radialGradient(
        colors =
          listOf(
            Color(0xFF2563EB),
            semantic.callGreen.copy(alpha = 0.35f),
            Color.Transparent,
          ),
        radius = 900f,
      )
    }
  val scrimGradient =
    remember {
      Brush.verticalGradient(
        colors =
          listOf(
            Color(0x99070B14),
            Color(0x880B1222),
            Color(0xE6070B14),
          )
      )
    }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(baseGradient)
        .testTag("incall_backdrop_photo_layer")
  ) {
    if (!photoUri.isNullOrBlank()) {
      val blurModifier =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          Modifier.blur(18.dp)
        } else {
          Modifier
        }
      val request =
        remember(photoUri, context) {
          ImageRequest.Builder(context)
            .data(photoUri)
            .memoryCacheKey("incall_bg_$photoUri")
            .size(640)
            .crossfade(180)
            .build()
        }
      AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier =
          Modifier.fillMaxSize()
            .then(blurModifier)
            .graphicsLayer {
              scaleX = kenBurnsScale
              scaleY = kenBurnsScale
              translationX = driftProgress * 22f
              translationY = -driftProgress * 16f
              alpha = if (isRinging) 0.48f else 0.30f
            },
      )
    }

    // Animated ambient glow behind the caller's portrait (GPU alpha, zero per-frame brush allocation)
    if (isRinging) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .graphicsLayer { alpha = glowPulse }
            .background(ambientGlowBrush)
      )
    }

    // Readability scrim keeping foreground text & sliders sharp over any profile picture
    Box(modifier = Modifier.fillMaxSize().background(scrimGradient))
  }
}

@Composable
fun IncomingCallSlideControls(
  onAnswer: () -> Unit,
  onDecline: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalADailerColors.current
  Column(
    modifier = modifier.fillMaxWidth().widthIn(max = 420.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    CallActionSlideTrack(
      direction = SlideDirection.LEFT_TO_RIGHT,
      label = "Slide right to answer",
      accentColor = semantic.callGreen,
      icon = Icons.Rounded.Call,
      iconContentDescription = stringResource(R.string.cd_answer_call),
      trackTestTag = "incall_answer_slider",
      thumbTestTag = "incall_answer_thumb",
      accessibilityActionLabel = stringResource(R.string.cd_answer_call),
      onSlideComplete = onAnswer,
    )

    CallActionSlideTrack(
      direction = SlideDirection.RIGHT_TO_LEFT,
      label = "Slide left to decline",
      accentColor = semantic.missedCoral,
      icon = Icons.Rounded.CallEnd,
      iconContentDescription = stringResource(R.string.cd_decline_call),
      trackTestTag = "incall_decline_slider",
      thumbTestTag = "incall_decline_thumb",
      accessibilityActionLabel = stringResource(R.string.cd_decline_call),
      onSlideComplete = onDecline,
    )
  }
}

@Composable
private fun CallActionSlideTrack(
  direction: SlideDirection,
  label: String,
  accentColor: Color,
  icon: ImageVector,
  iconContentDescription: String,
  trackTestTag: String,
  thumbTestTag: String,
  accessibilityActionLabel: String,
  onSlideComplete: () -> Unit,
) {
  val view = LocalView.current
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val progressAnim = remember { Animatable(0f) }
  var completed by remember { mutableStateOf(false) }
  var crossedThreshold by remember { mutableStateOf(false) }

  val trackHeight = 64.dp
  val trackPadding = 5.dp
  val thumbSize = 54.dp
  val activationThreshold = 0.65f

  val infiniteTransition = rememberInfiniteTransition(label = "slide_chevron_$trackTestTag")
  val chevronPhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1350, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "chevronPhase",
    )

  val currentOnComplete by rememberUpdatedState(onSlideComplete)

  BoxWithConstraints(
    modifier =
      Modifier.fillMaxWidth()
        .height(trackHeight)
        .clip(RoundedCornerShape(32.dp))
        .background(Color(0xFF141E30).copy(alpha = 0.88f))
        .border(
          BorderStroke(1.25.dp, accentColor.copy(alpha = 0.45f)),
          RoundedCornerShape(32.dp),
        )
        .semantics {
          contentDescription = label
          customActions =
            listOf(
              CustomAccessibilityAction(accessibilityActionLabel) {
                if (!completed) {
                  completed = true
                  currentOnComplete()
                }
                true
              }
            )
        }
        .testTag(trackTestTag),
    contentAlignment = Alignment.CenterStart,
  ) {
    val trackWidthPx = with(density) { maxWidth.toPx() }
    val thumbSizePx = with(density) { thumbSize.toPx() }
    val paddingPx = with(density) { trackPadding.toPx() }
    val maxTravelPx = (trackWidthPx - thumbSizePx - paddingPx * 2f).coerceAtLeast(1f)
    val latestMaxTravel by rememberUpdatedState(maxTravelPx)
    val fillBrush =
      remember(direction, accentColor) {
        Brush.horizontalGradient(
          colors =
            if (direction == SlideDirection.LEFT_TO_RIGHT) {
              listOf(accentColor.copy(alpha = 0.42f), accentColor.copy(alpha = 0.16f))
            } else {
              listOf(accentColor.copy(alpha = 0.16f), accentColor.copy(alpha = 0.42f))
            }
        )
      }

    val draggableState =
      rememberDraggableState { delta ->
        if (completed) return@rememberDraggableState
        val travel = latestMaxTravel
        val signedDelta =
          if (direction == SlideDirection.LEFT_TO_RIGHT) delta else -delta
        val next = (progressAnim.value + signedDelta / travel).coerceIn(0f, 1f)
        if (!crossedThreshold && next >= activationThreshold) {
          crossedThreshold = true
          view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } else if (crossedThreshold && next < activationThreshold) {
          crossedThreshold = false
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
          progressAnim.snapTo(next)
        }
      }

    // Progressive colored fill scaled on GPU without triggering relayout or recomposition per drag frame
    Box(
      modifier =
        Modifier.fillMaxSize()
          .graphicsLayer {
            transformOrigin =
              if (direction == SlideDirection.LEFT_TO_RIGHT) TransformOrigin(0f, 0.5f)
              else TransformOrigin(1f, 0.5f)
            scaleX =
              ((progressAnim.value * maxTravelPx + thumbSizePx * 0.5f) / trackWidthPx)
                .coerceIn(0f, 1f)
          }
          .background(fillBrush)
    )

    // Center instructional prompt + GPU-animated directional chevrons
    Row(
      modifier =
        Modifier.fillMaxSize()
          .padding(horizontal = thumbSize + 14.dp)
          .graphicsLayer {
            alpha = (1f - progressAnim.value * 1.4f).coerceIn(0f, 1f)
          },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      if (direction == SlideDirection.RIGHT_TO_LEFT) {
        AnimatedDirectionalChevrons(
          direction = direction,
          phaseProvider = { chevronPhase },
          tint = accentColor,
        )
        Spacer(Modifier.width(6.dp))
      }
      Text(
        text = label,
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        color = Color.White.copy(alpha = 0.88f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (direction == SlideDirection.LEFT_TO_RIGHT) {
        Spacer(Modifier.width(6.dp))
        AnimatedDirectionalChevrons(
          direction = direction,
          phaseProvider = { chevronPhase },
          tint = accentColor,
        )
      }
    }

    // Interactive horizontal drag track surface + circular phone thumb
    Box(
      modifier =
        Modifier.fillMaxSize()
          .padding(horizontal = trackPadding)
          .draggable(
            state = draggableState,
            orientation = Orientation.Horizontal,
            onDragStopped = {
              if (completed) return@draggable
              if (progressAnim.value >= activationThreshold) {
                completed = true
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                scope.launch {
                  progressAnim.animateTo(1f, animationSpec = tween(durationMillis = 120))
                  currentOnComplete()
                }
              } else {
                crossedThreshold = false
                scope.launch {
                  progressAnim.animateTo(
                    0f,
                    animationSpec =
                      spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                      ),
                  )
                }
              }
            },
          ),
      contentAlignment = Alignment.CenterStart,
    ) {
      Surface(
        modifier =
          Modifier.offset {
              val progress = progressAnim.value
              val offsetX =
                if (direction == SlideDirection.LEFT_TO_RIGHT) {
                  (progress * maxTravelPx).roundToInt()
                } else {
                  ((1f - progress) * maxTravelPx).roundToInt()
                }
              IntOffset(offsetX, 0)
            }
            .size(thumbSize)
            .graphicsLayer {
              val thumbScale = 1f + (progressAnim.value * 0.08f)
              scaleX = thumbScale
              scaleY = thumbScale
            }
            .testTag(thumbTestTag),
        shape = CircleShape,
        color = accentColor,
        contentColor = Color.White,
        shadowElevation = 6.dp,
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = iconContentDescription,
            modifier = Modifier.size(26.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun AnimatedDirectionalChevrons(
  direction: SlideDirection,
  phaseProvider: () -> Float,
  tint: Color,
) {
  val icon =
    if (direction == SlideDirection.LEFT_TO_RIGHT) {
      Icons.AutoMirrored.Rounded.KeyboardArrowRight
    } else {
      Icons.AutoMirrored.Rounded.KeyboardArrowLeft
    }
  val indices =
    remember(direction) {
      if (direction == SlideDirection.LEFT_TO_RIGHT) listOf(0, 1, 2) else listOf(2, 1, 0)
    }

  Row(verticalAlignment = Alignment.CenterVertically) {
    indices.forEach { step ->
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier =
          Modifier.size(16.dp).graphicsLayer {
            val offsetPhase = ((phaseProvider() * 3f - step) % 3f + 3f) % 3f
            alpha =
              when {
                offsetPhase < 1f -> 0.25f + 0.70f * offsetPhase
                offsetPhase < 2f -> 0.95f - 0.70f * (offsetPhase - 1f)
                else -> 0.25f
              }
          },
      )
    }
  }
}

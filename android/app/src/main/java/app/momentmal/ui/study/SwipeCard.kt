package app.momentmal.ui.study

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.momentmal.srs.Rating
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Gestures on a flip card, on top of the buttons (which stay, also for screen readers):
 * - Before the answer: pull the card down (when its text is scrolled to the top) → show the answer.
 *   The pull only uses the scroll the card's text doesn't need, so it never fights reading.
 * - After the answer: swipe like a deck of cards. Right = [Rating.GOOD], left = [Rating.HARD].
 *   The card tilts towards the side and a stamp says what letting go will do; past the threshold
 *   (or with a quick flick) it is thrown off the deck, otherwise it springs back.
 */
@Composable
fun SwipeCard(
    canReveal: Boolean,
    canRate: Boolean,
    goodLabel: String,
    hardLabel: String,
    releaseLabel: String,
    onReveal: () -> Unit,
    onRate: (Rating) -> Unit,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val offsetX = remember { Animatable(0f) }
    val pullY = remember { Animatable(0f) }
    var thrown by remember { mutableStateOf(false) }
    var pastThreshold by remember { mutableStateOf(false) }
    val revealPullPx = with(density) { 90.dp.toPx() }
    var rawPull by remember { mutableFloatStateOf(0f) }

    // ---- pull down to reveal: consumes only what the card's own scroll left over ----
    val pull = remember(canReveal) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!canReveal || source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y > 0f || rawPull > 0f) {
                    rawPull = (rawPull + available.y).coerceAtLeast(0f)
                    val wasPast = pastThreshold
                    pastThreshold = rawPull >= revealPullPx
                    if (pastThreshold && !wasPast) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    scope.launch { pullY.snapTo(rubber(rawPull)) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (rawPull > 0f) {
                    val reveal = rawPull >= revealPullPx
                    rawPull = 0f
                    pastThreshold = false
                    if (reveal) onReveal()
                    pullY.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val throwAt = widthPx * 0.32f
        val progress = (offsetX.value / throwAt).coerceIn(-1f, 1f)

        Box(
            Modifier
                .fillMaxSize()
                .nestedScroll(pull)
                .pointerInput(canRate) {
                    if (!canRate) return@pointerInput
                    val tracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = { tracker.resetTracking(); pastThreshold = false },
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            scope.launch {
                                offsetX.snapTo(offsetX.value + dx)
                                val past = abs(offsetX.value) >= throwAt
                                if (past != pastThreshold) {
                                    pastThreshold = past
                                    if (past) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        },
                        onDragCancel = { scope.launch { offsetX.animateTo(0f, spring()) } },
                        onDragEnd = {
                            val v = tracker.calculateVelocity().x
                            val x = offsetX.value
                            val flick = abs(v) > 1800f && (x == 0f || v * x > 0f)
                            pastThreshold = false
                            if (abs(x) >= throwAt || flick) {
                                val dir = if (x != 0f) Math.signum(x) else Math.signum(v)
                                thrown = true
                                scope.launch {
                                    // thrown off the deck: keeps its speed and tilt as it leaves the screen
                                    offsetX.animateTo(dir * widthPx * 1.6f, tween(260))
                                    onRate(if (dir > 0) Rating.GOOD else Rating.HARD)
                                }
                            } else {
                                scope.launch { offsetX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
                            }
                        },
                    )
                }
                .graphicsLayer {
                    translationX = offsetX.value
                    translationY = pullY.value + abs(offsetX.value) * 0.04f
                    rotationZ = (offsetX.value / widthPx) * 14f
                    transformOrigin = TransformOrigin(0.5f, 1.15f) // tilt around a point below the card, like a hand holding it
                    alpha = if (thrown) 1f - (abs(offsetX.value) / (widthPx * 1.6f)).coerceIn(0f, 0.6f) else 1f
                },
        ) {
            content()

            // stamp: shows from the first few pixels where the card is going and what it means
            if (abs(offsetX.value) > 6f && !thrown) {
                val right = offsetX.value > 0
                Stamp(
                    text = if (right) goodLabel else hardLabel,
                    color = if (right) app.momentmal.ui.theme.MM.Green else app.momentmal.ui.theme.MM.Yellow,
                    strength = 0.35f + 0.65f * abs(progress),
                    full = abs(progress) >= 1f,
                    modifier = Modifier
                        .align(if (right) Alignment.TopStart else Alignment.TopEnd)
                        .padding(top = 44.dp, start = 28.dp, end = 28.dp)
                        .graphicsLayer { rotationZ = if (right) -12f else 12f },
                )
            }
        }

        // pull-to-reveal hint
        if (pullY.value > 4f) {
            Text(
                releaseLabel,
                style = MaterialTheme.typography.labelLarge,
                color = if (pastThreshold) app.momentmal.ui.theme.MM.Sage else app.momentmal.ui.theme.MM.Muted,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 2.dp)
                    .graphicsLayer { alpha = (pullY.value / rubber(revealPullPx)).coerceIn(0f, 1f) },
            )
        }
    }
}

/** Resistance: the card follows the finger less and less. */
private fun rubber(px: Float) = px * 0.45f / (1f + px / 900f)

@Composable
private fun Stamp(text: String, color: Color, strength: Float, full: Boolean, modifier: Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
        color = color.copy(alpha = strength),
        modifier = modifier
            .background(app.momentmal.ui.theme.MM.Surface, RoundedCornerShape(10.dp))
            .border(if (full) 3.dp else 2.dp, color.copy(alpha = strength), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

package app.momentmal.ui.onboarding

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Bright, friendly "dopamine" colours: fixed, so the welcome looks the same in every theme accent.
private val Pink = Color(0xFFFF5FA2)
private val Yellow = Color(0xFFFFD23F)
private val Blue = Color(0xFF4D7CFE)
private val Mint = Color(0xFF2FD38E)
private val Orange = Color(0xFFFF8A3D)
private val Lilac = Color(0xFFA78BFA)
private val Ink = Color(0xFF2B2250)
private val BrainPink = Color(0xFFFF9CC8)
private val BrainShade = Color(0xFFF06CA6)

private const val SCENES = 3
private val SCENE_MS = intArrayOf(4800, 5200, 4400)
private const val HOLD_MS = 1600L

/**
 * The first onboarding page's illustration: three short scenes with their text on top.
 *  1. a phone that unlocks after three little answers: "a pause, not a wall"
 *  2. the phone melts into a drop that falls on a small brain, which grows: "learning in small doses"
 *  3. "you set the rules" rises in, three switches flip on, then "100% free"
 * Plays on its own; the pills (or a swipe) go back to any scene. Nothing here blocks "Next".
 */
@Composable
fun WelcomeHero(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val motionOff = remember {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var scene by rememberSaveable { mutableIntStateOf(0) }
    var replay by remember { mutableIntStateOf(0) }
    val t = remember { Animatable(0f) }
    LaunchedEffect(scene, replay) {
        t.snapTo(0f)
        t.animateTo(1f, tween(SCENE_MS[scene], easing = LinearEasing))
        if (motionOff) return@LaunchedEffect
        delay(if (scene == SCENES - 1) HOLD_MS * 2 else HOLD_MS)
        scene = (scene + 1) % SCENES
    }
    val go: (Int) -> Unit = { i -> scene = (i + SCENES) % SCENES; replay++ }

    val idle by rememberInfiniteTransition(label = "idle").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart), label = "float",
    )
    val dark = MM.p.isDark
    val titles = listOf(R.string.onb_welcome_point1_title, R.string.onb_welcome_point2_title, R.string.onb_welcome_point3_title)
    val texts = listOf(R.string.onb_welcome_point1_text, R.string.onb_welcome_point2_text, R.string.onb_welcome_point3_text)
    val title = stringResource(titles[scene])
    val text = stringResource(texts[scene])

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.linearGradient(
                        if (dark) listOf(Color(0xFF2E2463), Color(0xFF4A2660)) else listOf(Color(0xFFFFE6F2), Color(0xFFE4EBFF)),
                    ),
                )
                .pointerInput(Unit) {
                    var drag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = { if (abs(drag) > 60f) go(if (drag < 0) scene + 1 else scene - 1) },
                    ) { _, d -> drag += d }
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = "$title. $text"
                    liveRegion = LiveRegionMode.Polite
                },
        ) {
            val captionReserve = 118.dp
            val zoneH = with(LocalDensity.current) { (maxHeight - captionReserve).toPx() }
            Canvas(Modifier.fillMaxSize()) {
                val u = min(size.width, zoneH) / 100f
                blobs(u, idle, dark)
                when (scene) {
                    0 -> sceneUnlock(t.value, u, zoneH, idle)
                    1 -> sceneDrop(t.value, u, zoneH, idle)
                    else -> motes(t.value, u, zoneH, idle, dark)
                }
            }
            if (scene == 2) RulesWords(title, t.value, Modifier.fillMaxWidth().height(maxHeight - captionReserve), dark)
            // the text, laid over the bottom of the illustration
            AnimatedContent(
                targetState = scene,
                transitionSpec = {
                    (fadeIn(tween(500, 150)) + slideInVertically(tween(500, 150)) { it / 3 }) togetherWith fadeOut(tween(250))
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                label = "caption",
            ) { s ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (dark) Color(0xFF1B1533).copy(alpha = 0.88f) else Color.White.copy(alpha = 0.92f))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    // scene 3's title is the animation itself
                    if (s != 2) Text(
                        stringResource(titles[s]), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, color = if (dark) Color.White else Ink,
                    )
                    Text(
                        stringResource(texts[s]), style = MaterialTheme.typography.bodyMedium,
                        color = if (dark) Color.White.copy(alpha = 0.78f) else Ink.copy(alpha = 0.75f),
                    )
                }
            }
        }
        SceneController(scene, t.value, onGo = go)
    }
}

/** Story-style pills (the current one fills as it plays) between back / forward arrows. */
@Composable
private fun SceneController(scene: Int, progress: Float, onGo: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onGo(scene - 1) }) {
            Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.onb_scene_prev), tint = MM.Muted)
        }
        BoxWithConstraints(Modifier.weight(1f)) {
          val total = constraints.maxWidth.toFloat()
          val gap = with(LocalDensity.current) { 8.dp.toPx() }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0 until SCENES) {
                val label = stringResource(R.string.onb_scene, i + 1, SCENES)
                Box(
                    Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Tab) { onGo(i) }
                        .semantics { contentDescription = label; selected = i == scene },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MM.Border)) {
                        val fill = when {
                            i < scene -> 1f
                            i == scene -> progress
                            else -> 0f
                        }
                        Box(
                            // each pill is its slice of one gradient, so the three read as a single bar
                            Modifier.fillMaxWidth(fill).fillMaxHeight().clip(CircleShape)
                                .background(MM.spanGradient(i, SCENES, total, gap)),
                        )
                    }
                }
            }
          }
        }
        IconButton(onClick = { onGo(scene + 1) }) {
            Icon(Icons.Rounded.ChevronRight, stringResource(R.string.onb_scene_next), tint = MM.Muted)
        }
    }
}

// ------------------------------------------------------------------ scene 3: the words

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RulesWords(title: String, t: Float, modifier: Modifier, dark: Boolean) {
    val words = Brush.linearGradient(listOf(Pink, Lilac, Blue))
    val on = if (dark) Lilac else Color(0xFF7C5CE0)
    Column(modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        // the title rises in calmly, as one line in one gradient
        val tIn = ease(seg(t, 0.04f, 0.3f))
        Text(
            title,
            style = MaterialTheme.typography.displaySmall.copy(brush = words),
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { alpha = tIn; translationY = (1f - tIn) * 24f },
        )
        Spacer(Modifier.height(18.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.onb_chip_apps, R.string.onb_chip_questions, R.string.onb_chip_time).forEachIndexed { i, res ->
                val start = 0.32f + i * 0.08f
                val inP = ease(seg(t, start, start + 0.1f))
                val flip = ease(seg(t, start + 0.1f, start + 0.18f))
                Row(
                    Modifier
                        .graphicsLayer { alpha = inP; translationY = (1f - inP) * 12f }
                        .clip(CircleShape)
                        .background(if (dark) Color(0xFF1B1533).copy(alpha = 0.8f) else Color.White.copy(alpha = 0.9f))
                        .padding(start = 11.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(res), style = MaterialTheme.typography.labelLarge, color = if (dark) Color.White else Ink)
                    Spacer(Modifier.width(6.dp))
                    // a small switch that flips on
                    Box(
                        Modifier.size(width = 26.dp, height = 15.dp).clip(CircleShape)
                            .background(lerp(Color(0xFFB9B3CC), on, flip)),
                    ) {
                        Box(
                            Modifier.offset(x = (2 + 11 * flip).dp, y = 2.dp).size(11.dp).clip(CircleShape).background(Color.White),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        // and last: it costs nothing
        val freeP = ease(seg(t, 0.72f, 0.86f))
        val mint = if (dark) Mint else Color(0xFF14A86A)
        Row(
            Modifier
                .graphicsLayer { alpha = freeP; translationY = (1f - freeP) * 12f }
                .clip(CircleShape)
                .background(mint.copy(alpha = if (dark) 0.16f else 0.14f))
                .border(1.dp, mint.copy(alpha = 0.6f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Check, null, tint = mint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.onb_free), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = mint)
        }
    }
}

// ------------------------------------------------------------------ drawing

private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun ease(x: Float) = FastOutSlowInEasing.transform(x.coerceIn(0f, 1f))

/** Soft floating circles behind everything. */
private fun DrawScope.blobs(u: Float, idle: Float, dark: Boolean) {
    val a = if (dark) 0.3f else 0.38f
    listOf(
        Triple(Offset(0.12f, 0.16f), 22f, if (dark) Pink else Yellow), Triple(Offset(0.9f, 0.2f), 18f, Mint),
        Triple(Offset(0.14f, 0.64f), 16f, if (dark) Lilac else Pink), Triple(Offset(0.88f, 0.66f), 24f, Blue),
    ).forEachIndexed { i, (p, r, c) ->
        val dy = sin(idle + i * 1.7f) * 3f * u
        val dx = cos(idle * 0.7f + i) * 2f * u
        val center = Offset(p.x * size.width + dx, p.y * size.height + dy)
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a), c.copy(alpha = 0f)), center, r * u), r * u, center)
    }
}

private fun DrawScope.sparkle(c: Offset, r: Float, color: Color, alpha: Float) {
    if (alpha <= 0f || r <= 0f) return
    val k = r * 0.28f
    val p = Path().apply {
        moveTo(c.x, c.y - r); lineTo(c.x + k, c.y - k); lineTo(c.x + r, c.y); lineTo(c.x + k, c.y + k)
        lineTo(c.x, c.y + r); lineTo(c.x - k, c.y + k); lineTo(c.x - r, c.y); lineTo(c.x - k, c.y - k); close()
    }
    drawPath(p, color.copy(alpha = alpha.coerceIn(0f, 1f)))
}

private fun DrawScope.burst(c: Offset, u: Float, e: Float, from: Float, to: Float) {
    if (e <= 0f || e >= 1f) return
    // a quiet ring of six small glints in one colour
    for (i in 0 until 6) {
        val ang = (i * 60f + 20f) * (PI.toFloat() / 180f)
        val d = (from + (to - from) * ease(e)) * u
        sparkle(Offset(c.x + cos(ang) * d, c.y + sin(ang) * d), (2f - 1f * e) * u, if (i % 2 == 0) Yellow else Color.White, 0.75f * (1f - e))
    }
}

/** The friendly phone: a padlock with three answer dots, then a smiley once open. */
private fun DrawScope.phone(c: Offset, u: Float, dots: Float, lift: Float, open: Float, smile: Float) {
    val pw = 30f * u; val ph = 54f * u
    val tl = Offset(c.x - pw / 2, c.y - ph / 2)
    drawRoundRect(
        Brush.linearGradient(listOf(Blue, Lilac), tl, tl + Offset(pw, ph)), tl, Size(pw, ph), CornerRadius(7f * u),
    )
    val inset = 2.4f * u
    drawRoundRect(
        lerp(Color(0xFF241C4A), Color(0xFFFFF7E6), open), tl + Offset(inset, inset), Size(pw - 2 * inset, ph - 2 * inset), CornerRadius(5f * u),
    )
    drawRoundRect(Ink.copy(alpha = 0.5f), Offset(c.x - 4f * u, tl.y + 3.8f * u), Size(8f * u, 1.6f * u), CornerRadius(1f * u))

    val lockA = 1f - seg(open, 0.4f, 1f)
    if (lockA > 0f) {
        val bc = Offset(c.x, c.y - 1f * u)
        val bw = 11f * u; val bh = 9f * u
        // shackle: lifts and swings open around its right leg
        val legX = 3.4f * u
        val top = bc.y - bh / 2
        val shackle = Path().apply {
            moveTo(bc.x - legX, top + 0.5f * u)
            lineTo(bc.x - legX, top - 3f * u)
            cubicTo(bc.x - legX, top - 8.2f * u, bc.x + legX, top - 8.2f * u, bc.x + legX, top - 3f * u)
            lineTo(bc.x + legX, top + 0.5f * u)
        }
        translate(top = -3.2f * u * lift) {
            rotate(-32f * lift, Offset(bc.x + legX, top)) {
                drawPath(shackle, Yellow.copy(alpha = lockA), style = Stroke(2.3f * u, cap = StrokeCap.Round))
            }
        }
        drawRoundRect(Yellow.copy(alpha = lockA), Offset(bc.x - bw / 2, top), Size(bw, bh), CornerRadius(2.4f * u))
        drawCircle(Ink.copy(alpha = lockA), 1.3f * u, Offset(bc.x, bc.y - 0.4f * u))
        drawRoundRect(Ink.copy(alpha = lockA), Offset(bc.x - 0.6f * u, bc.y - 0.4f * u), Size(1.2f * u, 2.6f * u), CornerRadius(0.6f * u))
        // three answers, one after another
        for (i in 0 until 3) {
            val f = seg(dots, i / 3f, (i + 1) / 3f)
            val pop = 1f + 0.35f * sin(PI.toFloat() * f)
            drawCircle(
                lerp(Color(0xFF5B5185), Mint, f).copy(alpha = lockA), 1.7f * u * pop,
                Offset(c.x + (i - 1) * 5.2f * u, c.y + 10f * u),
            )
        }
    }
    if (smile > 0f) face(Offset(c.x, c.y), u, smile, happy = 1f, cheeks = Pink)
}

/** Two eyes (dots that become ^ ^ when [happy]), a smile and blush. */
/** [grin] 0 → a small smile, 1 → a big open-mouthed one (may overshoot a little for a bouncy feel). */
private fun DrawScope.face(c: Offset, u: Float, alpha: Float, happy: Float, cheeks: Color, eyeGap: Float = 4.6f, grin: Float = 0f) {
    val stroke = Stroke(1.4f * u, cap = StrokeCap.Round)
    val g = grin.coerceAtLeast(0f)
    for (s in listOf(-1f, 1f)) {
        val e = Offset(c.x + s * eyeGap * u, c.y - 2.4f * u)
        if (happy < 1f) drawCircle(Ink.copy(alpha = alpha * (1f - happy)), 1.4f * u, e)
        if (happy > 0f) drawArc(
            Ink.copy(alpha = alpha * happy), 200f, 140f, false,
            Offset(e.x - 1.9f * u, e.y - 0.8f * u), Size(3.8f * u, 3.4f * u), style = stroke,
        )
        val cw = (3.6f + 1.4f * g) * u; val ch = (2f + 0.8f * g) * u
        drawOval(
            cheeks.copy(alpha = (0.45f + 0.25f * g.coerceAtMost(1f)) * alpha),
            Offset(c.x + s * (eyeGap + 3.6f) * u - cw / 2, c.y + 0.4f * u), Size(cw, ch),
        )
    }
    val closed = 1f - g.coerceAtMost(1f)
    if (closed > 0f) drawArc(Ink.copy(alpha = alpha * closed), 20f, 140f, false, Offset(c.x - 2.6f * u, c.y - 0.6f * u), Size(5.2f * u, 3.6f * u), style = stroke)
    if (g > 0f) {
        // open smile: a filled half-moon
        val w = (5.2f + 3.6f * g) * u; val h = (2.2f + 3.6f * g) * u
        val top = c.y + 0.4f * u
        val a = alpha * g.coerceAtMost(1f)
        drawArc(Ink.copy(alpha = a), 0f, 180f, true, Offset(c.x - w / 2, top - h), Size(w, 2 * h))
    }
}

private fun DrawScope.brain(c: Offset, u: Float, happy: Float, glow: Float, grin: Float = 0f) {
    if (glow > 0f) drawCircle(Brush.radialGradient(listOf(Pink.copy(alpha = 0.45f * glow), Yellow.copy(alpha = 0.15f * glow), Color.Transparent), c, 32f * u), 32f * u, c)
    val lobes = listOf(
        Offset(-10f, -4f) to 9f, Offset(0f, -8f) to 10f, Offset(10f, -4f) to 9f, Offset(-12f, 5f) to 8f,
        Offset(12f, 5f) to 8f, Offset(-4f, 6f) to 9f, Offset(5f, 6f) to 9f, Offset(0f, 0f) to 10f,
    )
    for ((o, r) in lobes) drawCircle(BrainShade, r * u, Offset(c.x + o.x * u, c.y + o.y * u + 1.3f * u))
    for ((o, r) in lobes) drawCircle(BrainPink, r * u, Offset(c.x + o.x * u, c.y + o.y * u))
    val g = Stroke(1.3f * u, cap = StrokeCap.Round)
    listOf(
        Rect(Offset(c.x - 14f * u, c.y - 12f * u), Size(8f * u, 6f * u)) to 200f,
        Rect(Offset(c.x - 4f * u, c.y - 15f * u), Size(8f * u, 6f * u)) to 210f,
        Rect(Offset(c.x + 6f * u, c.y - 11f * u), Size(8f * u, 6f * u)) to 230f,
        Rect(Offset(c.x - 19f * u, c.y - 2f * u), Size(6f * u, 6f * u)) to 120f,
        Rect(Offset(c.x + 13f * u, c.y - 2f * u), Size(6f * u, 6f * u)) to 300f,
    ).forEach { (r, start) -> drawArc(BrainShade, start, 110f, false, r.topLeft, r.size, style = g) }
    face(Offset(c.x, c.y + 4.4f * u), u, 1f, happy, cheeks = Color(0xFFFF4F8B), eyeGap = 4.6f, grin = grin)
}

// ---- phone ⇄ drop morph: one body whose outline flows from one shape into the other

private const val MORPH_POINTS = 120

/** Where a ray from the centre at angle [v] leaves a rounded rect (half sizes [a], [b], corner [rr]). */
private fun roundRectPoint(v: Float, a: Float, b: Float, rr: Float): Offset {
    val dx = cos(v); val dy = sin(v)
    fun sdf(t: Float): Float {
        val qx = abs(dx * t) - (a - rr); val qy = abs(dy * t) - (b - rr)
        val ox = maxOf(qx, 0f); val oy = maxOf(qy, 0f)
        return kotlin.math.sqrt(ox * ox + oy * oy) + minOf(maxOf(qx, qy), 0f) - rr
    }
    var lo = 0f; var hi = maxOf(a, b) * 1.5f
    repeat(22) { val mid = (lo + hi) / 2; if (sdf(mid) > 0f) hi = mid else lo = mid }
    return Offset(dx * lo, dy * lo)
}

/** The drop outline for the same angle [v] (tip up), round part of radius [r] centred at the origin. */
private fun dropPoint(v: Float, r: Float, tipLen: Float): Offset {
    val c = cos(v); val sv = sin(v)
    return if (sv >= 0f) Offset(r * c, r * sv)
    else Offset(r * c * Math.pow((1f + sv).toDouble(), 0.9).toFloat(), r * sv * tipLen)
}

/**
 * The phone body at [m] = 0, a drop at [m] = 1, every outline point travelling from its spot on the phone
 * to the matching spot on the drop, so it reads as one thing changing shape. A slight wobble widens it midway.
 */
private fun morphPath(m: Float, from: Offset, a: Float, b: Float, rr: Float, to: Offset, r: Float, tipLen: Float, squashX: Float = 1f): Path {
    val wobble = 1f + 0.14f * sin(PI.toFloat() * m)
    val path = Path()
    for (i in 0 until MORPH_POINTS) {
        val v = (-PI / 2 + 2 * PI * i / MORPH_POINTS).toFloat()
        val p0 = roundRectPoint(v, a, b, rr)
        val p1 = dropPoint(v, r, tipLen)
        val cx = from.x + (to.x - from.x) * m
        val cy = from.y + (to.y - from.y) * m
        val x = cx + (p0.x + (p1.x - p0.x) * m) * wobble * squashX
        val y = cy + p0.y + (p1.y - p0.y) * m
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

private fun DrawScope.morphBody(m: Float, from: Offset, k: Float, to: Offset, r: Float, u: Float, tipLen: Float = 1.9f, squashX: Float = 1f) {
    val a = 15f * u * k; val b = 27f * u * k
    val body = morphPath(m, from, a, b, 7f * u * k, to, r, tipLen, squashX)
    val bounds = body.getBounds()
    drawPath(body, Brush.linearGradient(listOf(Blue, Lilac), bounds.topLeft, bounds.bottomRight))
    // the screen melts into the body as it turns into water
    val screenA = 1f - seg(m, 0.15f, 0.6f)
    if (screenA > 0f) {
        val inset = 2.4f * u * k
        val screen = morphPath(m, from, a - inset, b - inset, 5f * u * k, to, r * 0.55f, tipLen, squashX)
        drawPath(screen, Color(0xFFFFF7E6).copy(alpha = screenA))
        val notchA = (1f - seg(m, 0f, 0.25f)) * 0.5f
        if (notchA > 0f) drawRoundRect(
            Ink.copy(alpha = notchA), Offset(from.x - 4f * u * k, from.y - b + 3.8f * u * k), Size(8f * u * k, 1.6f * u * k), CornerRadius(1f * u * k),
        )
    }
    // a little shine shows up once it's a drop
    val shine = seg(m, 0.6f, 1f)
    if (shine > 0f) {
        val c = Offset(from.x + (to.x - from.x) * m, from.y + (to.y - from.y) * m)
        drawOval(Color.White.copy(alpha = 0.6f * shine), Offset(c.x - r * 0.62f, c.y - r * 0.6f), Size(r * 0.42f, r * 0.6f))
    }
    // the same face the whole way, shrinking into the drop's face
    val fc = Offset(from.x + (to.x - from.x) * m, from.y + (to.y + r * 0.2f - from.y) * m)
    val fs = k * (1f + (0.42f / k - 1f) * m)
    scale(fs, fc) { face(fc, u, 1f, happy = 1f, cheeks = Pink) }
}

private fun DrawScope.sceneUnlock(t: Float, u: Float, zoneH: Float, idle: Float) {
    val c = Offset(size.width / 2, zoneH * 0.5f + sin(idle) * 1.2f * u)
    val pop = 0.9f + 0.1f * ease(seg(t, 0f, 0.16f))
    val lift = ease(seg(t, 0.5f, 0.62f))
    val wiggleT = seg(t, 0.5f, 0.72f)
    val wiggle = sin(wiggleT * PI.toFloat() * 3f) * 2.5f * (1f - wiggleT)
    burst(c, u, seg(t, 0.62f, 0.98f), 20f, 40f)
    scale(pop, c) {
        rotate(wiggle, c) {
            phone(c, u, dots = seg(t, 0.17f, 0.5f), lift = lift, open = seg(t, 0.58f, 0.76f), smile = seg(t, 0.68f, 0.84f))
        }
    }
}

private fun DrawScope.sceneDrop(t: Float, u: Float, zoneH: Float, idle: Float) {
    val k = 0.82f
    val phoneC = Offset(size.width / 2, zoneH * 0.3f)
    val brainC = Offset(size.width / 2, zoneH * 0.76f + sin(idle) * 1f * u)

    // the phone turns into a drop (one body changing shape), then the drop falls
    val dropR = 6f * u
    val dropStart = Offset(phoneC.x, phoneC.y + 27f * u * k * 0.35f)
    val brainTop = brainC.y - 17f * u
    val fall = seg(t, 0.34f, 0.52f)
    if (t < 0.52f) {
        if (fall <= 0f) {
            // a tiny squash first, as if it takes a breath
            val breath = seg(t, 0.02f, 0.1f)
            val m = ease(seg(t, 0.08f, 0.34f))
            val sq = 1f + 0.06f * sin(PI.toFloat() * breath)
            morphBody(m, phoneC, k, dropStart, dropR, u, squashX = sq)
        } else {
            val y = dropStart.y + (brainTop - dropR - dropStart.y) * fall * fall
            val st = sin(PI.toFloat() * fall)
            morphBody(1f, phoneC, k, Offset(phoneC.x, y), dropR, u, tipLen = 1.9f * (1f + 0.45f * st), squashX = 1f - 0.12f * st)
        }
    }

    // splash and growth
    val hit = seg(t, 0.52f, 0.85f)
    if (hit > 0f && hit < 1f) {
        for (i in 0 until 2) {
            val e = seg(t, 0.52f + i * 0.07f, 0.85f)
            if (e > 0f && e < 1f) drawCircle(Blue.copy(alpha = 0.55f * (1f - e)), (14f + 22f * e) * u, brainC, style = Stroke(1.6f * u))
        }
        val sp = seg(t, 0.52f, 0.72f)
        if (sp < 1f) for (i in 0 until 5) {
            val dir = (i - 2) * 0.55f
            val x = phoneC.x + dir * 14f * u * sp
            val y = brainTop - (10f * u * sin(PI.toFloat() * sp)) + 4f * u * sp
            drawCircle(Blue.copy(alpha = 1f - sp), 1.4f * u, Offset(x, y))
        }
    }
    val appear = 0.9f + 0.1f * ease(seg(t, 0f, 0.14f))
    val grow = ease(seg(t, 0.52f, 0.76f))
    val bs = appear * (0.78f + 0.3f * grow)
    val glow = seg(t, 0.55f, 0.75f) * (0.7f + 0.3f * sin(idle * 2f))
    scale(bs, brainC) { brain(brainC, u, happy = seg(t, 0.54f, 0.64f), glow = glow, grin = 0.45f * ease(seg(t, 0.53f, 0.68f))) }
    burst(brainC, u, seg(t, 0.6f, 0.98f), 24f, 42f)
}

/** Scene 3 backdrop: a few soft motes rising slowly. */
private fun DrawScope.motes(t: Float, u: Float, zoneH: Float, idle: Float, dark: Boolean) {
    val c = if (dark) Color.White else Lilac
    val a = (if (dark) 0.18f else 0.35f) * seg(t, 0f, 0.2f)
    for (i in 0 until 10) {
        val sx = ((i * 37) % 100) / 100f
        val sy = ((i * 61) % 100) / 100f
        val y = (1f - (sy + t * 0.12f) % 1f) * zoneH
        val x = sx * size.width + sin(idle + i) * 2f * u
        drawCircle(c.copy(alpha = a * (0.5f + 0.5f * ((i % 3) / 2f))), (0.8f + (i % 3) * 0.4f) * u, Offset(x, y))
    }
}

package app.dayiplayer.ui.radio

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import app.dayiplayer.player.AudioLevels
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Effect names in the order of [RadioVisualizer]'s `effect` (the last, "Auto", changes style by itself on the beat). */
internal val EFFECT_NAMES = listOf(
    "Neon bars", "Mirror", "Radial", "Pulse", "Tunnel", "Wave", "Particles", "Starfield", "Aurora", "Plasma", "Lightning", "Auto",
)
private const val AUTO = 11
private const val STYLES = 11

/** What one frame draws from: band levels, bass/mid/treble, a beat pulse, time. */
private class Frame(val b: FloatArray, val bass: Float, val mid: Float, val treble: Float, val beat: Float, val ms: Long, val live: Boolean)

/** State kept between frames (particles, stars, flash, bolt). */
private class Sim {
    val rnd = Random(7)
    val px = FloatArray(160); val py = FloatArray(160); val pvx = FloatArray(160); val pvy = FloatArray(160); val plife = FloatArray(160)
    val sx = FloatArray(220) { rnd.nextFloat() * 2 - 1 }; val sy = FloatArray(220) { rnd.nextFloat() * 2 - 1 }; val sz = FloatArray(220) { rnd.nextFloat() }
    val peaks = FloatArray(AudioLevels.BANDS)
    var flash = 0f; var lastMs = 0L; var beats = 0; var lastBeat = 0f; var style = 0; var bolt: List<Offset> = emptyList(); var boltAge = 9f
    var angle = 0f; var zoom = 0f
    var shown = FloatArray(0)
}

/**
 * Twelve effects driven by the music being played: band levels, bass hits (beat) and time. When no sound arrives
 * (passthrough audio, buffering) a lively idle animation plays instead.
 */
@Composable
fun RadioVisualizer(effect: Int, modifier: Modifier = Modifier) {
    var frame by remember { mutableLongStateOf(0L) }
    val sim = remember { Sim() }
    LaunchedEffect(Unit) { while (isActive) androidx.compose.runtime.withFrameMillis { frame = it } }
    Canvas(modifier) {
        val ms = frame
        val live = AudioLevels.fresh()
        val raw = if (live) AudioLevels.bands else FloatArray(AudioLevels.BANDS) { i ->
            (0.4f + 0.3f * sin(ms / 380.0 + i * 0.5).toFloat() + 0.2f * sin(ms / 150.0 + i * 1.3).toFloat()).coerceIn(0f, 1f)
        }
        // Levels arrive auto-gained (0..1, peaks near 1, quiet near 0); a light per-frame smoothing keeps bars from flickering.
        if (sim.shown.size != raw.size) sim.shown = FloatArray(raw.size)
        val b = FloatArray(raw.size) { i ->
            val t = raw[i]; val p = sim.shown[i]
            (if (t > p) p + (t - p) * 0.8f else p + (t - p) * 0.35f).also { sim.shown[i] = it }
        }
        val n = b.size
        val bass = b.take(n / 6).average().toFloat()
        val mid = b.drop(n / 6).take(n / 2).average().toFloat()
        val treble = b.drop(n * 2 / 3).average().toFloat()
        val beat = if (live) AudioLevels.beat else (if ((ms / 480) % 2L == 0L) 0.5f else 0f)
        val dt = if (sim.lastMs == 0L) 16f else min(64f, (ms - sim.lastMs).toFloat())
        sim.lastMs = ms
        if (beat > 0.9f && sim.lastBeat <= 0.9f) { sim.beats++; sim.flash = 1f; sim.zoom = 1f }
        sim.lastBeat = beat
        sim.flash = max(0f, sim.flash - dt / 260f)
        sim.zoom = max(0f, sim.zoom - dt / 400f)
        sim.angle += dt / 1000f * (0.4f + bass * 2.5f)
        val f = Frame(b, bass, mid, treble, beat, ms, live)
        // Auto: a new style every 24 beats (or 14 s without sound).
        val shown = if (effect == AUTO) { (if (live) sim.beats / 24 else (ms / 14000).toInt()) % STYLES } else effect
        background(f, sim)
        when (shown) {
            0 -> neonBars(f, sim)
            1 -> mirror(f, sim)
            2 -> radial(f, sim)
            3 -> pulse(f, sim)
            4 -> tunnel(f, sim)
            5 -> wave(f)
            6 -> particles(f, sim, dt)
            7 -> starfield(f, sim, dt)
            8 -> aurora(f)
            9 -> plasma(f, sim)
            else -> lightning(f, sim, dt)
        }
        if (sim.flash > 0f) drawRect(Color.White.copy(alpha = sim.flash * 0.16f), blendMode = BlendMode.Plus)
    }
}

private fun hue(h: Float, a: Float = 1f, s: Float = 0.8f, v: Float = 1f) = Color.hsv(((h % 360f) + 360f) % 360f, s, v, a.coerceIn(0f, 1f))

private fun DrawScope.background(f: Frame, sim: Sim) {
    val h = f.ms / 40f
    drawRect(Brush.radialGradient(listOf(hue(h, 0.35f + f.bass * 0.3f, 0.9f, 0.5f + f.bass * 0.3f), Color(0xFF05060C)), center, size.maxDimension * (0.55f + sim.zoom * 0.1f)))
}

private fun DrawScope.glowCircle(c: Offset, r: Float, color: Color) {
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = color.alpha * 0.35f), Color.Transparent), c, r * 2.2f), r * 2.2f, c, blendMode = BlendMode.Plus)
}

private fun DrawScope.neonBars(f: Frame, sim: Sim) {
    val n = f.b.size
    val slot = size.width / n
    val w = slot * 0.7f
    for (i in 0 until n) {
        val h = max(8f, f.b[i] * size.height * 0.92f)
        sim.peaks[i] = max(sim.peaks[i] - 0.006f, f.b[i])
        val x = i * slot + (slot - w) / 2
        val c = hue(i * 360f / n + f.ms / 25f)
        drawRect(c.copy(alpha = 0.25f), Offset(x - 6, size.height - h - 6), Size(w + 12, h + 12), blendMode = BlendMode.Plus)
        drawRect(Brush.verticalGradient(listOf(c, hue(i * 360f / n + 80f, 0.5f)), size.height - h, size.height), Offset(x, size.height - h), Size(w, h), blendMode = BlendMode.Plus)
        val py = size.height - sim.peaks[i] * size.height * 0.92f - 10
        drawRect(Color.White, Offset(x, py), Size(w, 5f))
    }
}

private fun DrawScope.mirror(f: Frame, sim: Sim) {
    val n = f.b.size
    val slot = size.width / (n * 2)
    val mid = size.height / 2
    for (i in 0 until n) {
        val h = max(6f, f.b[i] * size.height * 0.46f)
        val c = hue(i * 8f + f.ms / 20f)
        for (side in 0..1) {
            val x = if (side == 0) size.width / 2 + i * slot else size.width / 2 - (i + 1) * slot
            drawRoundRect(Brush.verticalGradient(listOf(c, c.copy(alpha = 0.05f)), mid, mid + h), Offset(x + 2, mid), Size(slot - 4, h), androidx.compose.ui.geometry.CornerRadius(8f), blendMode = BlendMode.Plus)
            drawRoundRect(Brush.verticalGradient(listOf(c, c.copy(alpha = 0.05f)), mid, mid - h), Offset(x + 2, mid - h), Size(slot - 4, h), androidx.compose.ui.geometry.CornerRadius(8f), blendMode = BlendMode.Plus)
        }
    }
}

private fun DrawScope.radial(f: Frame, sim: Sim) {
    val n = f.b.size * 3
    val r0 = size.minDimension * (0.2f + f.bass * 0.06f)
    for (i in 0 until n) {
        val v = f.b[(if (i < n / 2) i else n - 1 - i) * f.b.size / (n / 2 + 1) % f.b.size]
        val a = sim.angle + i * 2 * PI.toFloat() / n
        val len = size.minDimension * (0.04f + v * 0.3f)
        val d = Offset(cos(a), sin(a))
        drawLine(hue(i * 360f / n + f.ms / 20f), center + d * r0, center + d * (r0 + len), strokeWidth = 7f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
    }
    glowCircle(center, r0 * 0.8f, hue(f.ms / 15f, 0.35f + f.beat * 0.4f))
    drawCircle(Color.White.copy(alpha = 0.6f), r0, center, style = Stroke(3f + f.beat * 6f))
}

private fun DrawScope.pulse(f: Frame, sim: Sim) {
    val r0 = size.minDimension * 0.12f
    for (k in 0 until 7) {
        val r = r0 + (k * 0.09f + f.bass * 0.3f + sim.zoom * 0.1f * (k + 1) / 7f) * size.minDimension
        drawCircle(hue(f.ms / 25f + k * 35f, 0.7f - k * 0.08f), r, center, style = Stroke(3f + f.beat * 12f - k), blendMode = BlendMode.Plus)
    }
    glowCircle(center, r0 * (1f + f.bass * 1.2f), hue(f.ms / 20f, 0.6f + f.beat * 0.4f))
}

private fun DrawScope.tunnel(f: Frame, sim: Sim) {
    val sides = 6
    for (k in 12 downTo 0) {
        val t = ((k + (f.ms / 900f) % 1f) / 12f)
        val r = size.minDimension * (0.05f + t * t * 0.75f) * (1f + f.bass * 0.35f + sim.zoom * 0.15f)
        val p = Path()
        for (s in 0..sides) {
            val a = sim.angle * (1f + t) + s * 2 * PI.toFloat() / sides
            val o = Offset(center.x + cos(a) * r, center.y + sin(a) * r)
            if (s == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y)
        }
        drawPath(p, hue(f.ms / 20f + k * 22f, 0.25f + (1 - t) * 0.7f), style = Stroke(2f + t * 5f + f.beat * 4f), blendMode = BlendMode.Plus)
    }
}

private fun DrawScope.wave(f: Frame) {
    for (layer in 0 until 4) {
        val p = Path()
        val steps = 120
        for (s in 0..steps) {
            val t = s / steps.toFloat()
            val band = f.b[(t * (f.b.size - 1)).toInt()]
            val y = size.height / 2 + sin(t * (6f + layer * 2f) * PI + f.ms / (260.0 - layer * 40)).toFloat() * (0.1f + band) * size.height * (0.34f - layer * 0.05f)
            if (s == 0) p.moveTo(0f, y) else p.lineTo(t * size.width, y)
        }
        val c = hue(f.ms / 20f + layer * 70f)
        drawPath(p, c.copy(alpha = 0.25f), style = Stroke(16f), blendMode = BlendMode.Plus)
        drawPath(p, c, style = Stroke(4f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    }
}

private fun DrawScope.particles(f: Frame, sim: Sim, dt: Float) {
    // Each beat throws a burst from the centre; loud highs add sparks.
    val spawn = (if (f.beat > 0.9f) 10 else 0) + (f.treble * 4f).toInt()
    var made = 0
    for (i in sim.plife.indices) {
        if (sim.plife[i] <= 0f && made < spawn) {
            val a = sim.rnd.nextFloat() * 2 * PI.toFloat(); val sp = 0.15f + sim.rnd.nextFloat() * (0.5f + f.bass)
            sim.px[i] = 0f; sim.py[i] = 0f; sim.pvx[i] = cos(a) * sp; sim.pvy[i] = sin(a) * sp; sim.plife[i] = 1f; made++
        }
        if (sim.plife[i] > 0f) {
            sim.px[i] += sim.pvx[i] * dt / 900f; sim.py[i] += sim.pvy[i] * dt / 900f; sim.plife[i] -= dt / 1400f
            val o = Offset(center.x + sim.px[i] * size.width, center.y + sim.py[i] * size.height)
            glowCircle(o, 5f + sim.plife[i] * 10f, hue(i * 7f + f.ms / 15f, sim.plife[i] * 0.8f))
        }
    }
    glowCircle(center, size.minDimension * (0.05f + f.bass * 0.1f), hue(f.ms / 12f, 0.7f))
}

private fun DrawScope.starfield(f: Frame, sim: Sim, dt: Float) {
    val speed = (0.25f + f.bass * 2.2f + f.beat) * dt / 1000f
    for (i in sim.sx.indices) {
        sim.sz[i] -= speed
        if (sim.sz[i] <= 0.02f) { sim.sx[i] = sim.rnd.nextFloat() * 2 - 1; sim.sy[i] = sim.rnd.nextFloat() * 2 - 1; sim.sz[i] = 1f }
        val k = 1f / sim.sz[i]
        val x = center.x + sim.sx[i] * k * size.width * 0.15f; val y = center.y + sim.sy[i] * k * size.height * 0.15f
        val prev = 1f / (sim.sz[i] + speed * 6f)
        val x0 = center.x + sim.sx[i] * prev * size.width * 0.15f; val y0 = center.y + sim.sy[i] * prev * size.height * 0.15f
        drawLine(hue(i * 9f + f.ms / 30f, 1f - sim.sz[i] * 0.6f, 0.5f), Offset(x0, y0), Offset(x, y), strokeWidth = 1.5f + (1f - sim.sz[i]) * 4f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
    }
}

private fun DrawScope.aurora(f: Frame) {
    val n = f.b.size
    for (i in 0 until n) {
        val x = size.width * (i + 0.5f) / n
        val h = size.height * (0.3f + f.b[i] * 0.7f)
        val sway = sin(f.ms / 700.0 + i * 0.6).toFloat() * size.width * 0.03f
        val c = hue(i * 360f / n + f.ms / 40f)
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, c.copy(alpha = 0.3f + f.b[i] * 0.5f), Color.Transparent), size.height / 2 - h / 2, size.height / 2 + h / 2),
            Offset(x - size.width / n * 1.2f + sway, size.height / 2 - h / 2), Size(size.width / n * 2.4f, h), blendMode = BlendMode.Plus,
        )
    }
}

private fun DrawScope.plasma(f: Frame, sim: Sim) {
    for (i in 0 until 7) {
        val v = f.b[(i * 3) % f.b.size]
        val a = f.ms / (1400.0 + i * 220) + i * 1.7
        val c = Offset(center.x + cos(a).toFloat() * size.width * 0.28f, center.y + sin(a * 1.3).toFloat() * size.height * 0.28f)
        glowCircle(c, size.minDimension * (0.1f + v * 0.22f + f.beat * 0.05f), hue(i * 50f + f.ms / 18f, 0.55f + v * 0.35f))
    }
}

private fun DrawScope.lightning(f: Frame, sim: Sim, dt: Float) {
    sim.boltAge += dt / 1000f
    if ((f.beat > 0.9f || f.mid > 0.7f) && sim.boltAge > 0.12f) {
        sim.boltAge = 0f
        val w = size.width; val h = size.height
        val start = Offset(sim.rnd.nextFloat() * w, 0f)
        sim.bolt = buildList {
            var p = start
            add(p)
            while (p.y < h) { p = Offset((p.x + (sim.rnd.nextFloat() - 0.5f) * w * 0.12f).coerceIn(0f, w), p.y + h * 0.08f); add(p) }
        }
    }
    val a = (1f - sim.boltAge * 3f).coerceIn(0f, 1f)
    if (a > 0f && sim.bolt.size > 1) {
        val path = Path().apply { moveTo(sim.bolt[0].x, sim.bolt[0].y); sim.bolt.drop(1).forEach { lineTo(it.x, it.y) } }
        drawPath(path, hue(200f, a * 0.4f), style = Stroke(22f), blendMode = BlendMode.Plus)
        drawPath(path, Color.White.copy(alpha = a), style = Stroke(4f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    }
    // Ground glow bars so the screen keeps moving between strikes.
    val n = f.b.size
    for (i in 0 until n) {
        val h = f.b[i] * size.height * 0.25f
        drawRect(hue(i * 360f / n + 200f, 0.6f), Offset(i * size.width / n, size.height - h), Size(size.width / n - 3f, h), blendMode = BlendMode.Plus)
    }
}

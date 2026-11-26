package id.sahaya.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class WeatherVisualKind {
    Thunderstorm,
    Rain,
    Fog,
    PartlyCloudy,
    Cloudy,
    Clear,
}

internal fun classifyWeatherVisual(description: String?): WeatherVisualKind {
    val text = description.orEmpty().lowercase(Locale.ROOT).trim()
    return when {
        text.contains("petir") || text.contains("badai") || text.contains("kilat") || text.contains("guntur") ->
            WeatherVisualKind.Thunderstorm
        text.contains("hujan") || text.contains("gerimis") ->
            WeatherVisualKind.Rain
        text.contains("kabut") || text.contains("asap") ->
            WeatherVisualKind.Fog
        text.contains("cerah berawan") || (text.contains("cerah") && text.contains("awan")) ->
            WeatherVisualKind.PartlyCloudy
        text.contains("berawan") || text.contains("mendung") || text.contains("awan") ->
            WeatherVisualKind.Cloudy
        text.contains("cerah") || text.contains("panas") ->
            WeatherVisualKind.Clear
        else -> WeatherVisualKind.PartlyCloudy
    }
}

@Composable
internal fun WeatherGlyph(description: String?, size: Dp = 28.dp, modifier: Modifier = Modifier) {
    val kind = classifyWeatherVisual(description)
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val u = minOf(w, h) / 24f

        fun drawSun(cx: Float, cy: Float, r: Float, rays: Boolean) {
            drawCircle(Color(0xFFFFB22E), r, Offset(cx, cy))
            drawCircle(Color(0xFFFFD166), r * 0.65f, Offset(cx - r * 0.12f, cy - r * 0.12f))
            if (rays) {
                for (i in 0 until 8) {
                    val a = i * (PI / 4.0)
                    val x1 = cx + cos(a).toFloat() * (r + 2.0f * u)
                    val y1 = cy + sin(a).toFloat() * (r + 2.0f * u)
                    val x2 = cx + cos(a).toFloat() * (r + 4.0f * u)
                    val y2 = cy + sin(a).toFloat() * (r + 4.0f * u)
                    drawLine(Color(0xFFF59E0B), Offset(x1, y1), Offset(x2, y2), strokeWidth = 1.6f * u, cap = StrokeCap.Round)
                }
            }
        }

        fun drawCloud(cx: Float, cy: Float, scale: Float, fill: Color) {
            val s = u * scale
            drawCircle(fill, 4.4f * s, Offset(cx - 3.2f * s, cy + 0.6f * s))
            drawCircle(fill, 5.4f * s, Offset(cx + 0.6f * s, cy - 1.2f * s))
            drawCircle(fill, 4.0f * s, Offset(cx + 4.8f * s, cy + 0.9f * s))
            drawRoundRect(
                color = fill,
                topLeft = Offset(cx - 7.4f * s, cy + 0.4f * s),
                size = Size(16.0f * s, 4.8f * s),
                cornerRadius = CornerRadius(2.4f * s),
            )
        }

        when (kind) {
            WeatherVisualKind.Clear -> {
                drawSun(12f * u, 12f * u, 5.5f * u, rays = true)
            }
            WeatherVisualKind.PartlyCloudy -> {
                drawSun(15.5f * u, 8.2f * u, 4.0f * u, rays = true)
                drawCloud(10.5f * u, 13.5f * u, 0.92f, Color(0xFFBBD3E6))
                drawCloud(9.8f * u, 13.0f * u, 0.88f, Color(0xFFF4F8FB))
            }
            WeatherVisualKind.Cloudy -> {
                drawCloud(13.5f * u, 10.0f * u, 0.78f, Color(0xFFA9C0D3))
                drawCloud(10.5f * u, 13.5f * u, 0.95f, Color(0xFFC9DAE8))
            }
            WeatherVisualKind.Fog -> {
                drawCloud(11.5f * u, 9.5f * u, 0.85f, Color(0xFFB8C9D4))
                val fogColor = Color(0xFF7D97A8)
                drawLine(fogColor, Offset(4.5f * u, 16.5f * u), Offset(18.5f * u, 16.5f * u), strokeWidth = 1.7f * u, cap = StrokeCap.Round)
                drawLine(fogColor, Offset(6.5f * u, 19.6f * u), Offset(16.5f * u, 19.6f * u), strokeWidth = 1.7f * u, cap = StrokeCap.Round)
            }
            WeatherVisualKind.Rain -> {
                drawCloud(11.5f * u, 9.5f * u, 0.92f, Color(0xFF7E9BB3))
                val dropColor = Color(0xFF2B82C9)
                for (dx in listOf(7.2f, 11.8f, 16.4f)) {
                    drawLine(
                        dropColor,
                        Offset(dx * u, 15.8f * u),
                        Offset((dx - 1.4f) * u, 20.2f * u),
                        strokeWidth = 1.8f * u,
                        cap = StrokeCap.Round,
                    )
                }
            }
            WeatherVisualKind.Thunderstorm -> {
                drawCloud(11.5f * u, 8.6f * u, 0.94f, Color(0xFF5A7186))
                val dropColor = Color(0xFF2B82C9)
                drawLine(dropColor, Offset(6.6f * u, 15.2f * u), Offset(5.2f * u, 19.2f * u), strokeWidth = 1.7f * u, cap = StrokeCap.Round)
                drawLine(dropColor, Offset(17.2f * u, 15.2f * u), Offset(15.8f * u, 19.2f * u), strokeWidth = 1.7f * u, cap = StrokeCap.Round)
                val bolt = Path().apply {
                    moveTo(12.6f * u, 13.0f * u)
                    lineTo(9.4f * u, 17.6f * u)
                    lineTo(12.1f * u, 17.6f * u)
                    lineTo(10.6f * u, 22.4f * u)
                    lineTo(15.2f * u, 16.4f * u)
                    lineTo(12.4f * u, 16.4f * u)
                    close()
                }
                drawPath(bolt, Color(0xFFF59E0B))
            }
        }
    }
}

@Composable
internal fun WeatherPatternBackground(description: String?, modifier: Modifier = Modifier) {
    val kind = classifyWeatherVisual(description)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        when (kind) {
            WeatherVisualKind.Clear -> {
                drawRect(
                    Brush.linearGradient(
                        listOf(Color(0xFFFFF8E5), Color(0xFFFFECC2)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    )
                )
                drawCircle(Color(0x33FFB732), radius = minOf(w, h) * 0.58f, center = Offset(w * 0.92f, h * 0.12f))
                drawCircle(Color(0x22FF9F1C), radius = minOf(w, h) * 0.34f, center = Offset(w * 0.92f, h * 0.12f))
            }
            WeatherVisualKind.PartlyCloudy -> {
                drawRect(
                    Brush.linearGradient(
                        listOf(Color(0xFFFFF9EC), Color(0xFFEAF3FA)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    )
                )
                drawCircle(Color(0x2EFFB732), radius = minOf(w, h) * 0.40f, center = Offset(w * 0.88f, h * 0.14f))
                drawCircle(Color(0x33A9C8DF), radius = minOf(w, h) * 0.32f, center = Offset(w * 0.18f, h * 0.95f))
                drawCircle(Color(0x28A9C8DF), radius = minOf(w, h) * 0.28f, center = Offset(w * 0.42f, h * 1.02f))
            }
            WeatherVisualKind.Cloudy -> {
                drawRect(
                    Brush.linearGradient(
                        listOf(Color(0xFFF1F5F8), Color(0xFFE1EAF1)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    )
                )
                drawCircle(Color(0x309CB4C9), radius = minOf(w, h) * 0.36f, center = Offset(w * 0.86f, h * 0.20f))
                drawCircle(Color(0x289CB4C9), radius = minOf(w, h) * 0.30f, center = Offset(w * 0.68f, h * 0.14f))
                drawCircle(Color(0x249CB4C9), radius = minOf(w, h) * 0.34f, center = Offset(w * 0.14f, h * 0.96f))
            }
            WeatherVisualKind.Fog -> {
                drawRect(
                    Brush.linearGradient(
                        listOf(Color(0xFFF2F6F5), Color(0xFFE2ECEB)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    )
                )
                val band = Color(0x2E7B98A4)
                for (ratio in listOf(0.26f, 0.55f, 0.82f)) {
                    drawLine(band, Offset(w * 0.10f, h * ratio), Offset(w * 0.92f, h * ratio), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            WeatherVisualKind.Rain -> {
                drawRect(
                    Brush.linearGradient(
                        listOf(Color(0xFFEAF4FC), Color(0xFFD6E9F8)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    )
                )
                val streak = Color(0x362B82C9)
                val sw = 2.dp.toPx()
                val step = 18.dp.toPx()
                var x = -h * 0.25f
                while (x < w + h * 0.3f) {
                    drawLine(streak, Offset(x, h * 0.08f), Offset(x - h * 0.18f, h * 0.42f), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(streak, Offset(x + step * 0.45f, h * 0.54f), Offset(x + step * 0.45f - h * 0.18f, h * 0.92f), strokeWidth = sw, cap = StrokeCap.Round)
                    x += step
                }
            }
            WeatherVisualKind.Thunderstorm -> {
                drawRect(
                    Brush.linearGradient(
                        listOf(Color(0xFFE4EAF4), Color(0xFFD2DCEB)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    )
                )
                // Flat storm cloud silhouettes
                drawCircle(Color(0x2E4A6078), radius = minOf(w, h) * 0.34f, center = Offset(w * 0.84f, h * 0.16f))
                drawCircle(Color(0x264A6078), radius = minOf(w, h) * 0.28f, center = Offset(w * 0.64f, h * 0.12f))
                // Flat diagonal rain streaks
                val streak = Color(0x302B6CB0)
                val sw = 1.8.dp.toPx()
                val step = 20.dp.toPx()
                var x = 0f
                while (x < w + h * 0.2f) {
                    drawLine(streak, Offset(x, h * 0.48f), Offset(x - h * 0.16f, h * 0.88f), strokeWidth = sw, cap = StrokeCap.Round)
                    x += step
                }
                // Subtle flat lightning bolt accent on right side
                val bx = w * 0.80f
                val by = h * 0.24f
                val s = minOf(w, h) * 0.045f
                val bolt = Path().apply {
                    moveTo(bx + 2f * s, by)
                    lineTo(bx - 1.2f * s, by + 4.8f * s)
                    lineTo(bx + 1.2f * s, by + 4.8f * s)
                    lineTo(bx - 0.8f * s, by + 9.5f * s)
                    lineTo(bx + 4.2f * s, by + 3.6f * s)
                    lineTo(bx + 1.6f * s, by + 3.6f * s)
                    close()
                }
                drawPath(bolt, Color(0x45F59E0B))
                drawPath(bolt, Color(0x55D97706), style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Round))
            }
        }
    }
}

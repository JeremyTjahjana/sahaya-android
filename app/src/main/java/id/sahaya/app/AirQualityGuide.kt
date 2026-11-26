package id.sahaya.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

@Composable
internal fun AirQualityGuideScreen(currentPm25: Double?, back: () -> Unit) {
    val openUri = LocalUriHandler.current
    val muted = Color(0xFF4F6255)
    val border = Color(0xFFD7E4D9)
    val currentBand = currentPm25?.let { airBand(it) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back, modifier = Modifier.size(44.dp)) {
                NavGlyph(22, Color(0xFF1A2E22))
            }
            Column(Modifier.weight(1f)) {
                Txt("Panduan Kualitas Udara", 23, true)
                Txt("Ambang PM2.5 & perlindungan driver", 12, color = muted)
            }
            Box(Modifier.size(42.dp).background(OnboardingMint, CircleShape), contentAlignment = Alignment.Center) {
                Art(R.drawable.v3_air, Modifier.size(26.dp))
            }
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color.White,
            border = BorderStroke(1.dp, border),
            shadowElevation = 1.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt("Skala PM2.5 (µg/m³)", 20, true)
                val pos = ((currentPm25 ?: 25.0) / 80.0).toFloat().coerceIn(0.04f, 0.96f)
                Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                    val barH = 10.dp.toPx()
                    val top = (size.height - barH) / 2f
                    val radius = CornerRadius(barH / 2f)
                    val gradient = Brush.horizontalGradient(
                        listOf(Color(0xFF22B55E), Color(0xFFF5B723), Color(0xFFE53935)),
                        startX = 0f,
                        endX = size.width,
                    )
                    drawRoundRect(gradient, Offset(0f, top), Size(size.width, barH), radius)
                    if (currentPm25 != null) {
                        val thumbX = (size.width * pos).coerceIn(barH / 2f, size.width - barH / 2f)
                        drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(thumbX, size.height / 2f))
                        drawCircle(Color(0xFF176241), radius = 4.5.dp.toPx(), center = Offset(thumbX, size.height / 2f))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Txt("≤ 15,5 · Baik", 11, true, Color(0xFF22B55E))
                    Txt("15,6–55,4 · Sedang", 11, true, Color(0xFFD97706))
                    Txt("> 55,4 · Tidak Sehat", 11, true, Color(0xFFE53935))
                }
                if (currentPm25 != null && currentBand != null) {
                    Surface(color = OnboardingFog, shape = RoundedCornerShape(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Txt("PM2.5 saat ini", 13, true)
                            Txt("${currentPm25.toInt()} µg/m³ · ${currentBand.label}", 16, true, OnboardingGreen)
                        }
                    }
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color.White,
            border = BorderStroke(1.dp, border),
            shadowElevation = 1.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt("3 Kategori & Saran Masker", 20, true)
                AirBand.entries.forEachIndexed { idx, band ->
                    if (idx > 0) HorizontalDivider(color = Color(0xFFE6ECE8))
                    val (bg, fg) = when (band) {
                        AirBand.Clean -> Color(0xFFD8F5E3) to Color(0xFF14532D)
                        AirBand.Fair -> Color(0xFFFFF1D6) to Color(0xFF8A5200)
                        AirBand.Dirty -> Color(0xFFFDE8E6) to Color(0xFFA02A22)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Txt(band.label, 14, true, fg)
                            Txt(band.advice, 12, color = muted)
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(color = bg, shape = CircleShape) {
                            Txt("${band.range} µg/m³", 11, true, fg, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }
        Txt(
            "PM2.5 adalah estimasi per jam untuk wilayah Bogor. Kategori ini bukan ISPU resmi atau pengukuran langsung di tiap ruas jalan.",
            12,
            color = muted,
        )
        TextButton(
            onClick = { openUri.openUri("https://open-meteo.com/en/docs/air-quality-api") },
            contentPadding = PaddingValues(0.dp),
        ) {
            Txt("Sumber data: CAMS ENSEMBLE · Open-Meteo ↗", 12, true, OnboardingGreen)
        }
    }
}


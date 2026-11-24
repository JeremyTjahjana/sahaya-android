package id.sahaya.app

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.util.Locale

private val qaDateTime = DateTimeFormatterBuilder().appendPattern("uuuu-MM-dd HH:mm")
    .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
internal fun qaInstant(date: String, time: String): Instant? = runCatching {
    LocalDateTime.parse("${date.trim()} ${time.trim()}", qaDateTime).atZone(FATIGUE_WIB).toInstant()
}.getOrNull()
internal fun qaDecimal(text: String, limits: ClosedFloatingPointRange<Double>): Double? {
    val raw = text.trim()
    if (!Regex("[+-]?[0-9]+(?:[.,][0-9]+)?").matches(raw)) return null
    return raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in limits }
}
internal fun qaNoOverlap(spans: List<FatigueSpan>) =
    spans.sortedBy { it.start }.zipWithNext().all { (a, b) -> a.end <= b.start }
internal data class QaWeatherHour(val date: LocalDate, val hour: Int) {
    init { require(hour in 0..23) }
}
internal data class QaWeatherFields(val t: String = "", val rh: String = "")
internal data class QaWeatherParse(val slot: FatigueWeather?, val invalidFields: Set<String>)
internal fun qaWeatherHour(key: QaWeatherHour, fields: QaWeatherFields): QaWeatherParse {
    if (fields.t.isBlank() && fields.rh.isBlank()) return QaWeatherParse(null, emptySet())
    val t = qaDecimal(fields.t, -80.0..65.0)
    val rh = qaDecimal(fields.rh, 0.0..100.0)
    val invalid = buildSet { if (t == null) add("t"); if (rh == null) add("rh") }
    if (t == null || rh == null) return QaWeatherParse(null, invalid)
    val start = key.date.atTime(key.hour, 0).atZone(FATIGUE_WIB).toInstant()
    return QaWeatherParse(FatigueWeather(FatigueSpan(start, start.plusSeconds(3600)), t, rh), emptySet())
}
internal data class QaActivity(
    val id: Int, val kind: String, val startDate: String = "", val startTime: String = "",
    val endDate: String = "", val endTime: String = "", val selected: Boolean = false
)
internal data class QaCalculation(val input: FatigueInput?, val errors: Map<String, String>)
internal fun qaCalculate(date: String, time: String, rows: List<QaActivity>, complete: Boolean,
    weather: Map<QaWeatherHour, QaWeatherFields>): QaCalculation {
    val errors = mutableMapOf<String, String>()
    val at = qaInstant(date, time)
    if (at == null) errors["at"] = "Isi tanggal uuuu-MM-dd dan jam HH:mm yang valid (WIB)."
    val spans = rows.mapNotNull { row ->
        val start = qaInstant(row.startDate, row.startTime)
        val end = qaInstant(row.endDate, row.endTime)
        if (start == null) errors["${row.id}-start"] = "Tanggal atau jam mulai tidak valid."
        if (end == null) errors["${row.id}-end"] = "Tanggal atau jam akhir tidak valid."
        if (start != null && end != null && start >= end) errors["${row.id}-end"] = "Akhir harus sesudah mulai."
        if (start != null && end != null && start < end) row to FatigueSpan(start, end) else null
    }
    if (!qaNoOverlap(spans.map { it.second })) {
        spans.forEach { (row, span) ->
            if (spans.any { it.first.id != row.id && it.second.intersect(span) != null })
                errors["${row.id}-end"] = "Kegiatan tumpang tindih. Periksa mulai dan akhir."
        }
    }
    val main = spans.filter { it.first.kind == "sleep" && it.first.selected }
    if (main.size > 1) main.forEach { errors["${it.first.id}-end"] = "Pilih hanya satu tidur utama." }
    val slots = weather.mapNotNull { (key, fields) ->
        val parsed = qaWeatherHour(key, fields)
        parsed.invalidFields.forEach { errors["${key.date}-${key.hour}-$it"] = "${if (it == "t") "Suhu −80–65 °C" else "Kelembapan 0–100%"}; isi angka desimal." }
        parsed.slot
    }
    if (errors.isNotEmpty() || at == null) return QaCalculation(null, errors)
    return QaCalculation(FatigueInput(at,
        asleep = spans.filter { it.first.kind == "sleep" }.map { it.second }.takeIf { it.isNotEmpty() },
        wokeAt = main.singleOrNull()?.second?.end?.takeIf { it <= at },
        rides = if (complete) spans.filter { it.first.kind == "ride" }.map { it.second } else null,
        breaks = spans.filter { it.first.kind == "rest" && it.first.selected }.map {
            FatigueBreak(it.first.id.toString(), it.second, it.second.end)
        }, weather = slots), emptyMap())
}

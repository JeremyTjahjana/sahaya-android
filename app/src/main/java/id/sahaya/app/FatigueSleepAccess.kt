package id.sahaya.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import java.time.Instant

internal const val FATIGUE_SLEEP_OPT_IN = "fatigue_sleep_opt_in"
internal const val FATIGUE_SLEEP_SOURCE = "fatigue_sleep_source"
internal val fatigueSleepPermission = HealthPermission.getReadPermission(SleepSessionRecord::class)
internal data class FatigueSleepStage(val span: FatigueSpan, val sleeping: Boolean)
internal data class FatigueSleepSession(val span: FatigueSpan, val stages: List<FatigueSleepStage>)
internal data class FatigueSleep(
    val asleep: List<FatigueSpan>? = null,
    val wokeAt: Instant? = null,
    val priorSleepMinutesByDay: List<Double> = emptyList(),
)

internal fun normalizeFatigueSleep(records: List<FatigueSleepSession>, at: Instant): FatigueSleep {
    val window = FatigueSpan(at.minusSeconds(86_400), at)
    val complete = records.filter { it.span.end <= at }.distinct()
    val stages = complete.flatMap { session ->
        if (session.stages.isEmpty()) {
            listOf(FatigueSleepStage(session.span, sleeping = true))
        } else {
            session.stages.mapNotNull { stage ->
                stage.span.intersect(session.span)?.let { stage.copy(span = it) }
            }
        }
    }
    val asleep = unionFatigueSpans(stages.filter { it.sleeping }.map { it.span })
    val awake = unionFatigueSpans(stages.filterNot { it.sleeping }.map { it.span })
    val coverage = unionFatigueSpans(asleep + awake)
    fun known(span: FatigueSpan) = coverage.any { it.start <= span.start && it.end >= span.end } &&
        asleep.none { sleep -> sleep.intersect(span)?.let { s -> awake.any { it.intersect(s) != null } } == true }
    val used = complete.mapNotNull { it.span.intersect(window) }
    val effective = if (used.isNotEmpty() && used.all(::known)) asleep.mapNotNull { it.intersect(window) } else null
    val candidates = complete.filter { known(it.span) && it.span.end >= window.start }.map { session ->
        session.span.end to asleep.sumOf { it.intersect(session.span)?.minutes ?: 0.0 }
    }.filter { it.second >= 180 }.distinct().sortedByDescending { it.first }
    val latestDay = candidates.firstOrNull()?.first?.atZone(FATIGUE_WIB)?.toLocalDate()
    val sameDay = candidates.filter { it.first.atZone(FATIGUE_WIB).toLocalDate() == latestDay }.sortedByDescending { it.second }
    val main = sameDay.firstOrNull()?.takeIf { sameDay.size == 1 || it.second - sameDay[1].second >= 30 }?.first
    val priorDays = (1L..6L).mapNotNull { daysAgo ->
        val dayEnd = window.start.minusSeconds((daysAgo - 1) * 86_400)
        val dayStart = dayEnd.minusSeconds(86_400)
        val dayWindow = FatigueSpan(dayStart, dayEnd)
        val dayUsed = complete.mapNotNull { it.span.intersect(dayWindow) }
        if (dayUsed.isNotEmpty() && dayUsed.all(::known)) {
            asleep.mapNotNull { it.intersect(dayWindow) }.sumOf { it.minutes }
        } else null
    }
    return FatigueSleep(effective, main, priorDays)
}

internal fun fatigueHealthClient(context: Context): HealthConnectClient? = runCatching {
    if (HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE) HealthConnectClient.getOrCreate(context) else null
}.getOrNull()

internal suspend fun fatigueCanReadSleep(context: Context): Boolean = try {
    fatigueHealthClient(context)?.let { fatigueSleepPermission in it.permissionController.getGrantedPermissions() } == true
} catch (e: CancellationException) { throw e } catch (_: Exception) { false }

internal suspend fun fatigueSleepRecords(context: Context, at: Instant): List<SleepSessionRecord>? = try {
    val client = fatigueHealthClient(context)
    if (client == null || fatigueSleepPermission !in client.permissionController.getGrantedPermissions()) null else {
        val filter = TimeRangeFilter.between(at.minusSeconds(604_800), at)
        val tokens = mutableSetOf<String>()
        val records = mutableListOf<SleepSessionRecord>()
        var token: String? = null
        do {
            val page = client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, filter, pageToken = token))
            records += page.records.filter { it.startTime < it.endTime && it.endTime <= at }
            token = page.pageToken
            check(token == null || (tokens.size < 30 && tokens.add(token)))
        } while (token != null)
        records.takeIf { fatigueSleepPermission in client.permissionController.getGrantedPermissions() }
    }
} catch (e: CancellationException) { throw e } catch (_: Exception) { null }

internal fun fatigueSleepForSource(records: List<SleepSessionRecord>, source: String?, at: Instant): FatigueSleep {
    val bySource = records.groupBy { it.metadata.dataOrigin.packageName }
    val chosen = source?.takeIf { it in bySource }
        ?: bySource.maxByOrNull { (_, list) -> list.maxOfOrNull { it.endTime } ?: Instant.EPOCH }?.key
        ?: return FatigueSleep()
    val sessions = bySource[chosen].orEmpty().map { row ->
        FatigueSleepSession(FatigueSpan(row.startTime, row.endTime), row.stages.mapNotNull { stage ->
            val sleeping = when (stage.stage) {
                SleepSessionRecord.STAGE_TYPE_SLEEPING, SleepSessionRecord.STAGE_TYPE_LIGHT,
                SleepSessionRecord.STAGE_TYPE_DEEP, SleepSessionRecord.STAGE_TYPE_REM -> true
                SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
                SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> false
                else -> return@mapNotNull null
            }
            if (stage.startTime < stage.endTime) FatigueSleepStage(FatigueSpan(stage.startTime, stage.endTime), sleeping) else null
        })
    }
    return normalizeFatigueSleep(sessions, at)
}

internal object ManualSleepStore {
    private const val K_DAY = "manual_sleep_day"
    private const val K_START = "manual_sleep_start"
    private const val K_END = "manual_sleep_end"

    fun save(context: Context, sleepText: String, wakeText: String, today: java.time.LocalDate = java.time.LocalDate.now(FATIGUE_WIB)) {
        context.getSharedPreferences("work", Context.MODE_PRIVATE).edit()
            .putString(K_DAY, today.toString())
            .putString(K_START, sleepText.trim())
            .putString(K_END, wakeText.trim())
            .apply()
    }

    fun readRaw(context: Context): Pair<String, String>? {
        val prefs = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        val s = prefs.getString(K_START, null)?.takeIf { it.isNotBlank() } ?: return null
        val e = prefs.getString(K_END, null)?.takeIf { it.isNotBlank() } ?: return null
        return s to e
    }

    fun readFor(context: Context, at: Instant): FatigueSleep? {
        val prefs = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        val dayStr = prefs.getString(K_DAY, null) ?: return null
        val savedDay = runCatching { java.time.LocalDate.parse(dayStr) }.getOrNull() ?: return null
        val today = at.atZone(FATIGUE_WIB).toLocalDate()
        if (savedDay != today && savedDay != today.minusDays(1)) return null
        val startRaw = prefs.getString(K_START, null) ?: return null
        val endRaw = prefs.getString(K_END, null) ?: return null
        fun parseClock(raw: String): java.time.LocalTime? {
            val parts = raw.trim().replace('.', ':').split(':')
            if (parts.size != 2) return null
            val h = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
            val m = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
            return java.time.LocalTime.of(h, m)
        }
        val sleepTime = parseClock(startRaw) ?: return null
        val wakeTime = parseClock(endRaw) ?: return null
        if (sleepTime == wakeTime) return null
        val wake = savedDay.atTime(wakeTime).atZone(FATIGUE_WIB).toInstant().let { if (it > at) it.minusSeconds(86_400) else it }
        val sleep = wake.atZone(FATIGUE_WIB).toLocalDate().atTime(sleepTime).atZone(FATIGUE_WIB).toInstant()
            .let { if (it >= wake) it.minusSeconds(86_400) else it }
        val span = FatigueSpan(sleep, wake).intersect(FatigueSpan(at.minusSeconds(86_400), at)) ?: return null
        return FatigueSleep(listOf(span), wake)
    }
}

class FatiguePrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlertDialog.Builder(this).setTitle("Privasi data tidur")
            .setMessage("Sahaya membaca catatan tidur hanya dengan izin untuk menghitung indeks di HP. Catatan tidur tidak diunggah. Kamu dapat memutuskan akses dari Pengaturan › Data tidur atau Health Connect.")
            .setPositiveButton("Tutup") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
    }
}

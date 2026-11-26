package id.sahaya.app

import java.time.Instant
import kotlinx.coroutines.sync.withLock

internal data class FatigueRecordedActivity(
    val rides: List<FatigueSpan>?,
    val recordedMinutes: Double,
    val hasGap: Boolean = false,
)
internal fun fatigueRecordedActivity(rows: List<FatigueCaptureInterval>, at: Instant): FatigueRecordedActivity {
    val window = FatigueSpan(at.minusSeconds(86400), at)
    val clipped = rows.mapNotNull { row ->
        if (row.startWall >= row.endWall) null else FatigueSpan(Instant.ofEpochMilli(row.startWall), Instant.ofEpochMilli(row.endWall))
            .intersect(window)?.let { row to it }
    }
    val moving = clipped.filter { it.first.moving }.map { it.second }
    val hasGap = clipped.groupBy { it.first.generation }.values.any { session ->
        unionFatigueSpans(session.map { it.second }).size != 1
    }
    val united = unionFatigueSpans(moving)
    return FatigueRecordedActivity(
        rides = if (clipped.isEmpty()) null else united,
        recordedMinutes = united.sumOf { it.minutes },
        hasGap = hasGap,
    )
}
internal fun fatigueBreakCandidate(rows: List<FatigueCaptureInterval>, at: Instant): FatigueBreakRow? {
    // shortcut: v0 offers stationary blocks >=5 min ending within 2 h; revisit after field measurement.
    val groups = mutableListOf<FatigueCaptureInterval>()
    for (row in rows.sortedBy { it.startWall }) {
        if (row.startWall >= row.endWall || row.endWall > at.toEpochMilli()) continue
        val last = groups.lastOrNull()
        if (!row.moving && last != null && !last.moving && last.endWall == row.startWall && last.generation == row.generation)
            groups[groups.lastIndex] = last.copy(endWall = row.endWall)
        else groups += row
    }
    val block = groups.lastOrNull { !it.moving && it.endWall - it.startWall >= 300_000 &&
        at.toEpochMilli() - it.endWall in 0..7_200_000 } ?: return null
    if (rows.any { it.moving && it.startWall < block.endWall && it.endWall > block.startWall }) return null
    return FatigueBreakRow("${block.startWall}:${block.endWall}", block.startWall, block.endWall, at.toEpochMilli())
}
internal suspend fun confirmFatigueBreak(context: android.content.Context, candidate: FatigueBreakRow, expectedEpoch: Long): Boolean =
    TripStore.lock.withLock {
        if (TripStore.epoch.get() != expectedEpoch || !context.hasPreciseLocation() ||
            !context.getSharedPreferences("work", android.content.Context.MODE_PRIVATE).getBoolean(TRACKING_ENABLED, false)) return@withLock false
        val dao = TripDatabase.open(context).trips()
        val now = Instant.now()
        val rows = dao.fatigueIntervals(candidate.startWall, candidate.endWall)
        val verified = fatigueBreakCandidate(rows, now) ?: return@withLock false
        if (verified.startWall != candidate.startWall || verified.endWall != candidate.endWall ||
            dao.fatigueBreaks(candidate.startWall, candidate.endWall).any { it.id != candidate.id }) return@withLock false
        dao.addFatigueBreak(candidate.copy(confirmedWall = now.toEpochMilli()))
        true
    }

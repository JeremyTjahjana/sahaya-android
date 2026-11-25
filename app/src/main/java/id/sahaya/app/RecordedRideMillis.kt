package id.sahaya.app

// null means no accepted coverage, not a recorded stationary day.
internal fun recordedRideMillis(rows: List<FatigueCaptureInterval>, from: Long, to: Long): Long? {
    if (from >= to) return null
    val covered = rows.filter { it.endWall - it.startWall in 1L..45_000L && it.endWall > from && it.startWall < to }
    if (covered.isEmpty()) return null
    var end = from
    var millis = 0L
    for (row in covered.filter { it.moving }.sortedBy { it.startWall }) {
        val start = maxOf(from, row.startWall, end)
        val clippedEnd = minOf(to, row.endWall)
        if (clippedEnd > start) {
            millis += clippedEnd - start
            end = clippedEnd
        }
    }
    return millis
}

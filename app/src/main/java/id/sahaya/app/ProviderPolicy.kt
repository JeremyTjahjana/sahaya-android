package id.sahaya.app

internal class RequestFence {
    private var generation = 0L
    private var running: Long? = null
    private var latestPending = false
    val hasPending get() = latestPending
    val busy get() = running != null || latestPending
    fun newIntent() { generation++; latestPending = true }
    fun cancelFlow() { generation++; latestPending = false }
    fun isCurrent(ticket: Long) = running == ticket && generation == ticket
    fun start(): Long? {
        if (!latestPending || running != null) return null
        latestPending = false
        return generation.also { running = it }
    }
    fun finish(ticket: Long): Boolean {
        if (running != ticket) return false
        running = null
        return generation == ticket
    }
}

internal const val PROVIDER_HOURLY_LIMIT = 250

internal enum class PlaceCall(val limit: Int) { Nearby(20), Detail(30) }
internal fun nextProviderCount(oldDay: java.time.LocalDate?, stored: Int, day: java.time.LocalDate, kind: PlaceCall): Int? {
    if (stored < 0 || (oldDay != null && day < oldDay)) return null
    val used = if (oldDay == day) stored else 0
    return if (used < kind.limit) used + 1 else null
}

internal fun nearbyMovementExceeded(meters: Float) = meters > 1_000f

internal enum class ProviderApi { Places, Air }

internal fun nextProviderAttempts(stored: List<Long>, now: Long): List<Long>? {
    if (stored.any { it > now }) return null
    val recent = stored.filter { it > now - 3_600_000L }
    return if (recent.size < PROVIDER_HOURLY_LIMIT) recent + now else null
}

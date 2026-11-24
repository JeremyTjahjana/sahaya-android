package id.sahaya.app
import java.time.Instant
internal data class BmkgSlot(val at: Instant, val celsius: Int, val label: String, val issuedAt: Instant? = null, val hu: Double? = null)
internal data class BmkgWeatherView(val issuedAt: Instant?, val current: BmkgSlot?,
    val following: List<BmkgSlot>, val forecastSlots: List<BmkgSlot>)

internal data class BmkgPmSample(val station: String, val concentration: Double,
    val measuredAt: Instant, val fetchedAt: Instant, val unit: String)
internal enum class PmState { Available, Stale, Unavailable }
internal fun pmState(sample: BmkgPmSample?, now: Instant): PmState {
    if (sample==null || sample.station!="Cibeureum" || sample.unit!="µg/m³" ||
        !sample.concentration.isFinite() || sample.concentration<0 || sample.measuredAt>now ||
        sample.fetchedAt<sample.measuredAt || sample.fetchedAt>now) return PmState.Unavailable
    return if (java.time.Duration.between(sample.measuredAt,now)>=java.time.Duration.ofHours(6)) PmState.Stale else PmState.Available
}

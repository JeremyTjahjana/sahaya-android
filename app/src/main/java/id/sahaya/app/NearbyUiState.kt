package id.sahaya.app

import android.content.Context
import android.location.Location
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.fragment.app.FragmentActivity
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.net.PlacesClient
import kotlinx.coroutines.*
import kotlin.math.round

internal enum class NearbyStatus(val label: String) {
    Loading("Memuat tempat…"), Empty("Tidak ada tempat terdekat."),
    NetworkError("Gagal memuat."), Quota(""),
    NoLocation(""),
    Denied(""),
    Unavailable(""),
    Ready("")
}

/** One host owns both screens; only completion of the physical SDK task releases its slot. */
internal class NearbyUiState(private val context: Context, private val scope: CoroutineScope) {
    private val fence = RequestFence()
    private var client: PlacesClient? = null
    private var active = false
    private var consent = false
    private var location: Location? = null
    private var initialRequested = false
    private var refreshPending = false
    private var awaitingClaim = false
    private var lastDispatchedCenter: LatLng? = null
    private var lastDispatchedFix: LatLng? = null
    private var lastQuotaDeniedElapsed = 0L
    private var fetchedElapsed = 0L
    var category by mutableStateOf<PlaceCategory?>(null); private set
    var radius by mutableIntStateOf(2000); private set
    var status by mutableStateOf(NearbyStatus.Denied); private set
    var results by mutableStateOf<List<PlaceDistance>>(emptyList()); private set
    var detailMessage by mutableStateOf<String?>(null)
    var community by mutableStateOf(!BuildConfig.PLACES_ENABLED || !context.googleMapsReady())
    var cheapest by mutableStateOf(true)
    private var openingDetail = false
    var restOnly by mutableStateOf(false)

    val googleAvailable = BuildConfig.PLACES_ENABLED && context.googleMapsReady()

    fun inputs(visible: Boolean, allowed: Boolean, fix: Location?) {
        location = fix
        consent = allowed
        active = visible && allowed
        val usable = usableLocation()
        if (!consent) { clearSearch(); return }
        if (!active || usable == null) {
            fence.cancelFlow()
            if (status == NearbyStatus.Loading) status = NearbyStatus.NoLocation
            return
        }
        if (refreshPending) {
            runPendingRefresh()
        } else if (!initialRequested) {
            enqueueSearch()
        } else if (!awaitingClaim && !fence.busy) {
            val quotaBlocked = status == NearbyStatus.Quota
            val moved = lastDispatchedFix?.let { movedFrom(usable, it) }
            if ((moved == true || moved == null) &&
                (!quotaBlocked || SystemClock.elapsedRealtime() - lastQuotaDeniedElapsed >= 30_000)) {
                enqueueSearch()
            }
        }
    }
    private fun clearSearch() {
        fence.cancelFlow()
        results = emptyList()
        initialRequested = false
        refreshPending = false
        lastDispatchedCenter = null
        lastDispatchedFix = null
        status = if (!consent) NearbyStatus.Denied else NearbyStatus.NoLocation
    }
    private fun usableLocation(): Location? = location?.takeIf {
        context.hasMapLocationPermission() && it.hasAccuracy() && it.accuracy.isFinite() && it.accuracy in 0f..150f &&
            it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 &&
            (SystemClock.elapsedRealtimeNanos()-it.elapsedRealtimeNanos) / 1_000_000 in 0..60_000L
    }
    fun choose(value: PlaceCategory?) {
        val changed = category != value
        restOnly = false
        if (changed) {
            category = value
            radius = 2000
            results = emptyList()
            enqueueSearch()
        }
    }
    fun expand() { if (radius != 5000) { radius=5000; enqueueSearch() } }
    /** Returns true when the caller should reacquire a missing or stale fix. */
    fun refresh(): Boolean {
        if (!active || !googleAvailable) return false
        refreshPending = true
        runPendingRefresh()
        return refreshPending && usableLocation() == null
    }
    private fun runPendingRefresh() {
        if (!refreshPending || !active || usableLocation() == null || fence.busy) return
        enqueueSearch()
    }
    private fun enqueueSearch() {
        if (!active) return
        initialRequested = true
        fence.newIntent()
        status = NearbyStatus.Loading
        pump()
    }
    fun restSuggestions() {
        restOnly = true
        val fix = usableLocation()
        val center = lastDispatchedCenter
        if (fix == null || center == null || movedFrom(fix, center) || SystemClock.elapsedRealtime()-fetchedElapsed > 90_000) refresh()
    }
    private fun movedFrom(fix: Location, center: LatLng): Boolean {
        val distance = FloatArray(1)
        Location.distanceBetween(center.latitude, center.longitude, fix.latitude, fix.longitude, distance)
        return nearbyMovementExceeded(distance[0])
    }
    private fun rounded(fix: Location) = LatLng(round(fix.latitude*1000)/1000,round(fix.longitude*1000)/1000)
    private fun pump() {
        if (!active) return
        val ticket = fence.start() ?: return
        if (usableLocation() == null) { fence.finish(ticket); clearSearch(); return }
        val api = if (googleAvailable) client ?: newPlacesClient(context)?.also { client = it } else null
        if (api == null) { fence.finish(ticket); status = NearbyStatus.Unavailable; return }
        awaitingClaim = true
        scope.launch {
            val claimed = claimProviderCall(context, ProviderApi.Places)
            awaitingClaim = false
            if (!active || !fence.isCurrent(ticket)) {
                fence.finish(ticket); pump(); runPendingRefresh(); return@launch
            }
            val fix = usableLocation()
            if (fix == null) { fence.finish(ticket); status = NearbyStatus.NoLocation; return@launch }
            refreshPending = false
            if (!claimed) {
                lastQuotaDeniedElapsed = SystemClock.elapsedRealtime()
                status = NearbyStatus.Quota
                fence.finish(ticket)
                return@launch
            }
            val center = rounded(fix)
            val selected = category
            lastDispatchedCenter = center
            lastDispatchedFix = LatLng(fix.latitude, fix.longitude)
            try {
                val task = requestGoogleNearby(api, googleSearchRequest(center, selected?.googleCategory(), radius))
                val timeout = launch {
                    delay(12_000)
                    if (active && fence.isCurrent(ticket)) status = NearbyStatus.NetworkError
                }
                task.addOnCompleteListener { result ->
                    timeout.cancel()
                    if (fence.finish(ticket) && active) {
                        if (usableLocation() == null) status = NearbyStatus.NoLocation
                        else if (!result.isSuccessful) status = NearbyStatus.NetworkError
                        else {
                            results = result.result.places.mapNotNull { mapGooglePlace(it, selected, center) }
                            status = if (results.isEmpty()) NearbyStatus.Empty else NearbyStatus.Ready
                            fetchedElapsed = SystemClock.elapsedRealtime()
                        }
                    }
                    pump()
                    runPendingRefresh()
                    val latest = usableLocation()
                    if (active && latest != null && !fence.busy && lastDispatchedFix?.let { movedFrom(latest,it) } == true) enqueueSearch()
                }
            } catch (_: Exception) {
                if (fence.finish(ticket) && active) status = NearbyStatus.NetworkError
                pump()
                runPendingRefresh()
            }
        }
    }
    fun openDetail(host: FragmentActivity, placeId: String) {
        if (placeId.isBlank() || openingDetail || !active || !googleAvailable || !context.hasMapLocationPermission() ||
            host.supportFragmentManager.isStateSaved || host.supportFragmentManager.findFragmentByTag("google_place_sheet") != null) return
        if (client == null) client = newPlacesClient(context)
        if (client == null) return
        openingDetail = true
        scope.launch {
            // Places UI Kit owns the media inside this sheet; there is no separate app-issued photo call.
            val claimed = claimProviderCall(context, ProviderApi.Places)
            openingDetail = false
            if (!active || !consent || !context.hasMapLocationPermission()) return@launch
            if (!claimed) return@launch
            GooglePlaceSheet.showOnce(host, placeId)
        }
    }
}

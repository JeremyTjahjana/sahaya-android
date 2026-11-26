package id.sahaya.app

import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.location.Location
import android.os.*
import com.google.android.gms.location.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.UUID

internal fun ProfileDraft.workSchedule(): WorkSchedule = WorkSchedule(
    java.time.DayOfWeek.entries.filter { days and (1 shl (it.value-1)) != 0 }.toSet(),
    java.time.LocalTime.parse(start), java.time.LocalTime.parse(end))
internal fun movementMillis(interval: Long, meters: Float, accuracy: Float): Long =
    if (interval in 1..45_000 && accuracy <= 40f && meters >= maxOf(accuracy,interval*0.0028f)) interval else 0
private const val CHANNEL="drive_tracking"
internal fun Context.trackingCanNotify() = canNotify() &&
    getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

internal enum class TrackingStatus { Off, Waiting, Ready, Paused, Error }

internal class DriveTracking : Service() {
    companion object {
        val status=MutableStateFlow(TrackingStatus.Off)
        const val STOP="id.sahaya.app.STOP_DRIVE_TRACKING"
        const val PAUSE="id.sahaya.app.PAUSE_DRIVE_TRACKING"
        const val FOREGROUND="foreground_tap"
        const val AUTO="vehicle_event"
        const val HOME="home_event"
        val homeSide=MutableStateFlow(HomeSide.Unknown)
    }
    private val prefs by lazy { getSharedPreferences("work",MODE_PRIVATE) }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val commands=Channel<suspend ()->Unit>(Channel.UNLIMITED)
    private var client: FusedLocationProviderClient?=null
    private var accepting=false
    private var opening=false
    private var destroyed=false
    private var startEpoch=0L
    private val startedWall=System.currentTimeMillis()
    private val startedElapsed=SystemClock.elapsedRealtime()
    private var bucket: TrackingBucket?=null
    private var generation=""
    private var state=CaptureState()
    private var homeGate=HomeGateState()
    private var stationaryGate=StationaryGateState()
    private var recordingAway=false
    private var homeRevision=""
    private var lowPowerStandby=false
    private var requestRegistered=false
    private var insideHomeSinceElapsed: Long?=null
    private var stationaryLockedSinceElapsed: Long?=null
    private val stopWindow=StopWindow()
    private var timer: Job?=null
    private val callback=object: LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            if (!accepting) return
            result.locations.sortedBy { it.elapsedRealtimeNanos }.forEach { fix ->
                commands.trySend { if (accepting) capture(fix) }
            }
        }
    }
    override fun onBind(intent: Intent?): IBinder?=null
    override fun onCreate() {
        super.onCreate()
        scope.launch {
            for (command in commands) try { command() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { finish(TrackingStatus.Error) }
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> { accepting=false; TrackingStarter.setEnabled(this,false); return START_NOT_STICKY }
            PAUSE -> { accepting=false; TrackingStarter.pause(this); return START_NOT_STICKY }
        }
        if (opening || accepting) {
            if (intent?.action == FOREGROUND || intent?.action == HOME || intent?.action == AUTO) {
                commands.trySend {
                    if (accepting) {
                        insideHomeSinceElapsed = null
                        applyLocationRequest(lowPower = false)
                    }
                }
            }
            return START_NOT_STICKY
        }
        if (intent==null || (intent.action!=FOREGROUND && intent.action!=AUTO && intent.action!=HOME)) { stopSelf(startId); return START_NOT_STICKY }
        val auto=intent.action==AUTO || intent.action==HOME
        val at=intent.getLongExtra("event_elapsed",-1L)
        val facts=trackingFacts(this,if (intent.action==HOME) StartOrigin.HomeEvent else if (auto) StartOrigin.VehicleEvent else StartOrigin.Visible,
            if (auto && at>=0) SystemClock.elapsedRealtime()-at else null)
        val decision=trackingStart(facts)
        if (decision!=StartDecision.Start || intent.getLongExtra("epoch",-1L)!=TripStore.epoch.get()) {
            if (auto && decision==StartDecision.AskForTap) TrackingStarter.fallback(this)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        try { startForeground(71,notification()) }
        catch (_: RuntimeException) {
            status.value=TrackingStatus.Error
            if (auto) TrackingStarter.fallback(this)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        TrackingStarter.clearFallback(this)
        startEpoch=TripStore.epoch.get()
        homeRevision=HomeLocationStore.revision(this)
        status.value=TrackingStatus.Waiting
        opening=true
        commands.trySend { open(auto) }
        return START_NOT_STICKY
    }
    @SuppressLint("MissingPermission")
    private fun applyLocationRequest(lowPower: Boolean, auto: Boolean = false) {
        val fused = client ?: return
        if (requestRegistered && lowPowerStandby == lowPower) return
        lowPowerStandby = lowPower
        requestRegistered = true
        val request = if (lowPower) {
            LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 20_000L)
                .setMinUpdateIntervalMillis(10_000L).setMaxUpdateAgeMillis(15_000L).build()
        } else {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
                .setMinUpdateIntervalMillis(3_000L).setMaxUpdateAgeMillis(10_000L).build()
        }
        fused.requestLocationUpdates(request, callback, Looper.getMainLooper()).addOnFailureListener {
            if (client !== fused || destroyed) return@addOnFailureListener
            accepting = false
            commands.trySend {
                finish(TrackingStatus.Error)
                if (auto) TrackingStarter.fallback(this)
            }
        }
    }
    @SuppressLint("MissingPermission")
    private suspend fun open(auto: Boolean) {
        if (!eligible() || (auto && !hasBackgroundLocation())) {
            finish(TrackingStatus.Error)
            if (auto) TrackingStarter.fallback(this)
            return
        }
        accepting=true; opening=false
        client=LocationServices.getFusedLocationProviderClient(this)
        requestRegistered=false; lowPowerStandby=false; insideHomeSinceElapsed=null; stationaryLockedSinceElapsed=null
        stationaryGate=StationaryGateState()
        applyLocationRequest(lowPower = false, auto = auto)
        timer=scope.launch {
            while (isActive) {
                delay(5_000)
                commands.send {
                    if (!accepting) return@send
                    if (!eligible()) {
                        finish(TrackingStatus.Off)
                        return@send
                    }
                    val now = SystemClock.elapsedRealtime()
                    val gated = HomeLocationStore.read(this@DriveTracking)?.gated == true
                    val homeSince = insideHomeSinceElapsed
                    val stationarySince = stationaryLockedSinceElapsed
                    val homeStandby = gated && homeGate.side == HomeSide.Inside &&
                        homeSince != null && now - homeSince >= 120_000L
                    val stationaryStandby = stationaryGate.anchored &&
                        stationarySince != null && now - stationarySince >= 120_000L
                    val shouldStandby = !MainActivity.visible && (homeStandby || stationaryStandby)
                    if (shouldStandby != lowPowerStandby) {
                        applyLocationRequest(lowPower = shouldStandby)
                    }
                }
            }
        }
    }
    private fun eligible(): Boolean = !destroyed && startEpoch==TripStore.epoch.get() && prefs.trackingAllowed() &&
        prefs.getBoolean("onboarded_v3", false) && homeRevision==HomeLocationStore.revision(this) && hasPreciseLocation() && trackingCanNotify() && isLocationEnabled() &&
        wallClockStable(startedWall,startedElapsed,System.currentTimeMillis(),SystemClock.elapsedRealtime())

    private suspend fun ensureBucket(now: Instant): Boolean {
        if (!eligible()) return false
        val previous=bucket
        val next=trackingBucket(now,prefs.shiftAt(now),previous)
        if (previous==next) return true
        val opened=TripStore.lock.withLock {
            val dao=TripStore.ready(this)
            if (!eligible()) return@withLock false
            val prior=dao.shift(next.id)
            previous?.let {
                dao.closeActive(it.id,generation,"ENDED")
                if (it.scheduled) dao.markNotice(it.id,"ACK")
            }
            if (!eligible()) return@withLock false
            generation=UUID.randomUUID().toString()
            bucket=next
            state=CaptureState(activeMs=prior?.activeMs ?: 0,movingMs=prior?.movingMs ?: 0,
                segment=prior?.lastSegment ?: 0,notified=prior?.workNoticeClaimed==true)
            dao.putShift(TripShift(next.id,generation,"ACTIVE",state.activeMs,state.movingMs,state.segment,
                prior?.lastWall ?: 0,prior?.workNoticeClaimed ?: false,next.day))
            true
        }
        if (!opened || !eligible()) return false
        stopWindow.reset()
        TripNotices.restore(this)
        return eligible()
    }
    private suspend fun capture(location: Location) {
        if (!eligible()) return finish(TrackingStatus.Off)
        val current=bucket
        val nowElapsed=SystemClock.elapsedRealtime()
        val elapsed=location.elapsedRealtimeNanos/1_000_000
        if (kotlin.math.abs((System.currentTimeMillis()-location.time)-(nowElapsed-elapsed))>120_000) return finish(TrackingStatus.Error)
        val at=Instant.ofEpochMilli(location.time)
        @Suppress("DEPRECATION")
        val valid=!location.isFromMockProvider && location.hasAccuracy() && elapsed>=startedElapsed-10_000L &&
            (current == null || trackingBucket(at,prefs.shiftAt(at),current)==current)
        val speed=if (location.hasSpeed() && location.speed.isFinite() && location.speed >= 0f) location.speed else null
        val fix=if (valid) TripFix(location.time,elapsed,location.latitude,location.longitude,location.accuracy,
            at.atZone(TRIP_ZONE).toLocalDate().toString(),speed) else null
        val distance: (TripFix, TripFix) -> Double = { a,b ->
            val meters=FloatArray(1); Location.distanceBetween(a.lat,a.lon,b.lat,b.lon,meters); meters[0].toDouble()
        }
        val home = HomeLocationStore.read(this)
        if (home?.gated == true) {
            val meters=FloatArray(1)
            if (fix != null) Location.distanceBetween(home.latitude!!,home.longitude!!,fix.lat,fix.lon,meters)
            val fromHome=meters[0].toDouble()
            if (fix != null && fromHome > HOME_RADIUS_METERS * 0.75) {
                insideHomeSinceElapsed=null
                if (lowPowerStandby) applyLocationRequest(lowPower = false)
            }
            val gate=homeGateStep(homeGate,fix,nowElapsed,fromHome,distance)
            homeGate=gate.next; homeSide.value=gate.next.side
            if (!gate.record) {
                if (gate.next.side==HomeSide.Inside || !recordingAway) {
                    state=state.copy(last=null,written=null,breakBeforeNext=true)
                    stopWindow.reset()
                    stationaryGate=StationaryGateState()
                    stationaryLockedSinceElapsed=null
                }
                if (gate.next.side==HomeSide.Inside) {
                    recordingAway=false
                    if (insideHomeSinceElapsed==null) insideHomeSinceElapsed=nowElapsed
                }
                status.value=TrackingStatus.Waiting
                return
            }
            if (!recordingAway) {
                // Just confirmed departure outside 100 m home radius — unlock stationary gate immediately.
                stationaryGate=StationaryGateState(
                    anchored = false,
                    dwellAnchor = fix,
                    dwellSinceElapsed = fix?.elapsed,
                    newestElapsed = fix?.elapsed ?: -1L,
                )
                stationaryLockedSinceElapsed=null
            }
            recordingAway=true
            insideHomeSinceElapsed=null
            if (lowPowerStandby) applyLocationRequest(lowPower = false)
        }
        val stationaryAnchor = stationaryGate.anchor
        if (stationaryGate.anchored && stationaryAnchor != null && fix != null &&
            distance(stationaryAnchor, fix) > STATIONARY_LOCK_RADIUS_METERS * 0.75) {
            stationaryLockedSinceElapsed=null
            if (lowPowerStandby) applyLocationRequest(lowPower = false)
        }
        val stationary=stationaryGateStep(stationaryGate,fix,nowElapsed,distance)
        stationaryGate=stationary.next
        if (!stationary.allowTracking) {
            if (stationary.lockedNow) {
                state=state.copy(last=null,written=null,breakBeforeNext=true)
            }
            if (stationaryLockedSinceElapsed==null) stationaryLockedSinceElapsed=nowElapsed
            status.value=TrackingStatus.Waiting
            return
        }
        stationaryLockedSinceElapsed=null
        if (lowPowerStandby) applyLocationRequest(lowPower = false)
        if (!ensureBucket(Instant.now())) return finish(TrackingStatus.Off)
        val activeBucket=bucket ?: return
        val next=captureStep(state,fix,nowElapsed,true,distance)
        if (next.next == state && next.point == null && next.accepted == null && !next.notice) {
            return
        }
        val stored=TripStore.lock.withLock {
            val dao=TripStore.ready(this)
            eligible() && dao.applyCapture(activeBucket.id,generation,next)
        }
        if (!stored || !eligible()) return finish(TrackingStatus.Off)
        val moved=next.next.movingMs>state.movingMs
        if (moved) ReminderEvents.onStopMovement(this, simulated = false)
        // Only use the same fresh, accepted GPS fixes as route capture (not mocks or stale batches).
        val stopAccuracy = if (fix != null && next.next.last === fix) fix.accuracy else Float.NaN
        stopWindow.sample(elapsed,location.latitude,location.longitude,stopAccuracy,moved)?.let {
            ReminderEvents.onRealStop(this,location.latitude,location.longitude,it)
        }
        state=next.next
        status.value=if (fix==null || state.breakBeforeNext) TrackingStatus.Waiting else TrackingStatus.Ready
        if (next.notice) TripNotices.restore(this)
    }
    private suspend fun finish(nextStatus: TrackingStatus) {
        accepting=false; opening=true; timer?.cancel()
        requestRegistered=false; lowPowerStandby=false; insideHomeSinceElapsed=null; stationaryLockedSinceElapsed=null
        stationaryGate=StationaryGateState()
        client?.removeLocationUpdates(callback); client=null
        val ending=bucket
        val gen=generation
        runCatching { TripStore.lock.withLock { ending?.let { TripStore.ready(this).closeActive(it.id,gen,"INTERRUPTED") } } }
        if (destroyed) return
        bucket=null
        TripNotices.clear(this)
        status.value=nextStatus
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }
    override fun onDestroy() {
        destroyed=true
        accepting=false; timer?.cancel(); client?.removeLocationUpdates(callback)
        val id=bucket?.id; val gen=generation
        val paused=prefs.getBoolean(TRACKING_PAUSED,false)
        val phase=when {
            paused -> "PAUSED"
            !prefs.getBoolean(TRACKING_ENABLED,false) -> "STOPPED"
            else -> "INTERRUPTED"
        }
        TripStore.scope.launch { runCatching { TripStore.lock.withLock {
            if (id!=null) {
                val dao=TripStore.ready(this@DriveTracking)
                if (dao.closeActive(id,gen,phase)>0 && phase!="INTERRUPTED") dao.markNotice(id,"ACK")
            }
        } } }
        commands.close(); scope.cancel()
        ReminderEvents.clearRealStop(this)
        if (status.value!=TrackingStatus.Error || phase!="INTERRUPTED") status.value=if (paused) TrackingStatus.Paused else TrackingStatus.Off
        super.onDestroy()
    }
    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL,"Catat rute lokal",NotificationManager.IMPORTANCE_LOW))
        fun action(label: String, action: String)=Notification.Action.Builder(null,label,PendingIntent.getService(this,action.hashCode(),Intent(this,DriveTracking::class.java).setAction(action),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.sahaya_notification).setContentTitle("SAHAYA · Pencatatan otomatis")
            .setContentText("GPS memantau · Rute tersimpan di HP selama 7 hari WIB").setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(sahayaPendingIntent(this,71)).addAction(action("Nonaktifkan",STOP)).build()
    }
}

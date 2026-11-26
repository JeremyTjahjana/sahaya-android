package id.sahaya.app

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate

internal const val TRIP_CONSENT = "trip_consent"
internal const val TRIP_AUTO = "trip_auto"
internal object TripStore {
    val lock=Mutex()
    val epoch=java.util.concurrent.atomic.AtomicLong()
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var recovered=false
    suspend fun ready(context: Context): TripDao {
        val dao=TripDatabase.open(context).trips()
        if (!recovered) { dao.interruptActive(); recovered=true }
        dao.purge(LocalDate.now(TRIP_ZONE).minusDays(6).toString())
        return dao
    }
    fun suppress(context: Context) {
        val prefs=context.getSharedPreferences("work",Context.MODE_PRIVATE)
        val shift=runCatching { prefs.profile().workSchedule().windowAt(Instant.now()) }.getOrNull()
        if (shift != null) prefs.edit().putLong("trip_stopped",shift.start.toEpochMilli()).commit()
    }
    suspend fun erase(context: Context, day: String?) {
        epoch.incrementAndGet()
        lock.withLock {
        suppress(context)
        val dao=ready(context)
        dao.closeAll("STOPPED")
        context.stopService(Intent(context,DriveTracking::class.java))
        withContext(Dispatchers.Main) { TripNotices.clear(context) }
        if (day == null) dao.eraseAll() else {
            val start=LocalDate.parse(day).atStartOfDay(TRIP_ZONE).toInstant()
            dao.eraseDay(day,start.toEpochMilli(),start.plusSeconds(86400).toEpochMilli())
        }
        }
    }
}

internal object TripNotices {
    suspend fun restore(context: Context) = TripStore.lock.withLock {
        val dao=TripStore.ready(context)
        val prefs=context.getSharedPreferences("work",Context.MODE_PRIVATE)
        val window=runCatching { prefs.profile().workSchedule().windowAt(Instant.now()) }.getOrNull()
        val eligible=mutableSetOf<String>()
        dao.pendingNotices().forEach { notice ->
            val shift=dao.shift(notice.shift)
            val matchesWindow = window == null || window.start.toEpochMilli() == notice.shift
            if (!matchesWindow || shift?.phase !in listOf("ACTIVE","INTERRUPTED")) {
                dao.markNotice(notice.shift,"ACK")
            } else {
                eligible.add("trip:${notice.shift}")
                withContext(Dispatchers.Main) { ReminderEvents.offerTrip(context,notice.shift,shift!!.activeMs) }
                if (context.canNotify()) dao.markNotice(notice.shift,"OFFERED")
            }
        }
        withContext(Dispatchers.Main) { ReminderEvents.reconcileTrips(context,eligible) }
    }
    fun clear(context: Context) = ReminderEvents.clearReal(context)
    fun acknowledge(context: Context, id: String) {
        val shift=id.removePrefix("trip:").toLongOrNull() ?: return
        TripStore.scope.launch { runCatching { TripStore.lock.withLock { TripStore.ready(context).markNotice(shift,"ACK") } } }
    }
}

package id.sahaya.app
import android.content.Context
import androidx.room.*

@Entity(tableName = "shift_state")
internal data class TripShift(@PrimaryKey val id: Long, val generation: String, val phase: String,
    val activeMs: Long, val movingMs: Long, val lastSegment: Long, val lastWall: Long,
    val workNoticeClaimed: Boolean, val localStartDay: String)
@Entity(tableName = "trip_points", indices = [Index(value = ["day", "id"])])
internal data class TripPoint(@PrimaryKey(autoGenerate = true) val id: Long = 0, val shift: Long,
    val day: String, val segment: Long, val wall: Long, val elapsed: Long, val lat: Double, val lon: Double)
@Entity(tableName = "trip_day_totals")
internal data class TripDayTotal(@PrimaryKey val day: String, val workMs: Long)
@Entity(tableName = "rest_notice")
internal data class TripNotice(@PrimaryKey val shift: Long, val state: String, val createdWall: Long)

@Entity(tableName = "fatigue_intervals", primaryKeys = ["startWall", "endWall"], indices = [Index(value = ["endWall"])])
internal data class FatigueCaptureInterval(val startWall: Long, val endWall: Long, val moving: Boolean, val generation: String, val inPilot: Boolean = false)
@Entity(tableName = "fatigue_breaks", indices = [Index(value = ["endWall"])])
internal data class FatigueBreakRow(@PrimaryKey val id: String, val startWall: Long, val endWall: Long, val confirmedWall: Long)
@Entity(tableName = "fatigue_snapshots")
internal data class FatigueSnapshotRow(@PrimaryKey val atWall: Long, val version: Int, val score: Int, val reason: String)

@Dao
internal abstract class TripDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addFatigueInterval(row: FatigueCaptureInterval): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addFatigueBreak(row: FatigueBreakRow): Long
    @Upsert abstract suspend fun putFatigueSnapshot(row: FatigueSnapshotRow)
    @Query("SELECT * FROM fatigue_intervals WHERE endWall > :from AND startWall < :to ORDER BY startWall")
    abstract suspend fun fatigueIntervals(from: Long, to: Long): List<FatigueCaptureInterval>
    @Query("SELECT * FROM fatigue_intervals WHERE endWall > :from AND startWall < :to ORDER BY startWall")
    abstract fun watchRideIntervals(from: Long, to: Long): kotlinx.coroutines.flow.Flow<List<FatigueCaptureInterval>>
    @Query("SELECT * FROM fatigue_breaks WHERE endWall > :from AND startWall < :to ORDER BY startWall")
    abstract suspend fun fatigueBreaks(from: Long, to: Long): List<FatigueBreakRow>
    @Query("SELECT * FROM fatigue_snapshots WHERE atWall >= :from AND atWall < :to ORDER BY atWall")
    abstract suspend fun fatigueSnapshots(from: Long, to: Long): List<FatigueSnapshotRow>
    @Query("DELETE FROM fatigue_intervals WHERE endWall > :from AND startWall < :to")
    abstract suspend fun eraseFatigueIntervals(from: Long, to: Long)
    @Query("DELETE FROM fatigue_breaks WHERE endWall > :from AND startWall < :to")
    abstract suspend fun eraseFatigueBreaks(from: Long, to: Long)
    @Query("DELETE FROM fatigue_snapshots WHERE atWall >= :from AND atWall < :to")
    abstract suspend fun eraseFatigueSnapshots(from: Long, to: Long)
    @Query("DELETE FROM fatigue_intervals WHERE endWall <= :cutoff") abstract suspend fun purgeFatigueIntervals(cutoff: Long)
    @Query("DELETE FROM fatigue_breaks WHERE endWall <= :cutoff") abstract suspend fun purgeFatigueBreaks(cutoff: Long)
    @Query("DELETE FROM fatigue_snapshots WHERE atWall < :cutoff") abstract suspend fun purgeFatigueSnapshots(cutoff: Long)

    @Query("SELECT * FROM trip_points WHERE day >= :cutoff ORDER BY wall DESC, id DESC LIMIT 1")
    abstract suspend fun lastTrustedPoint(cutoff: String): TripPoint?
    @Query("UPDATE shift_state SET phase='INTERRUPTED' WHERE phase='ACTIVE'") abstract suspend fun interruptActive()
    @Query("SELECT * FROM rest_notice WHERE state != 'ACK'") abstract suspend fun pendingNotices(): List<TripNotice>
    @Query("SELECT day FROM trip_points UNION SELECT day FROM trip_day_totals ORDER BY day DESC") abstract fun days(): kotlinx.coroutines.flow.Flow<List<String>>
    @Query("SELECT * FROM trip_points WHERE day=:day ORDER BY id") abstract fun watchDay(day: String): kotlinx.coroutines.flow.Flow<List<TripPoint>>
    @Query("SELECT workMs FROM trip_day_totals WHERE day=:day") abstract fun watchWork(day: String): kotlinx.coroutines.flow.Flow<Long?>
    @Query("SELECT workMs FROM trip_day_totals WHERE day=:day") abstract suspend fun work(day: String): Long?
    @Upsert abstract suspend fun putDayTotal(value: TripDayTotal)
    @Query("DELETE FROM trip_day_totals WHERE day < :cutoff") abstract suspend fun purgeDailyWork(cutoff: String)
    @Query("DELETE FROM trip_day_totals WHERE day=:day") abstract suspend fun deleteDailyWork(day: String)
    @Query("DELETE FROM trip_day_totals") abstract suspend fun deleteAllDailyWork()
    @Query("UPDATE shift_state SET phase=:phase WHERE phase='ACTIVE'") abstract suspend fun closeAll(phase: String)
    @Query("SELECT * FROM shift_state WHERE id=:id") abstract suspend fun shift(id: Long): TripShift?
    @Upsert abstract suspend fun putShift(value: TripShift)
    @Insert abstract suspend fun addPoint(value: TripPoint)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addNotice(value: TripNotice): Long
    @Query("SELECT * FROM rest_notice WHERE shift=:id") abstract suspend fun notice(id: Long): TripNotice?
    @Query("UPDATE rest_notice SET state=:state WHERE shift=:id AND state != 'ACK'")
    abstract suspend fun markNotice(id: Long, state: String)
    @Query("SELECT * FROM trip_points WHERE day=:day ORDER BY id") abstract suspend fun points(day: String): List<TripPoint>
    @Query("DELETE FROM trip_points WHERE day < :cutoff") abstract suspend fun purgePoints(cutoff: String)
    @Query("DELETE FROM trip_points WHERE day=:day") abstract suspend fun deleteDay(day: String)
    @Query("DELETE FROM rest_notice WHERE shift IN (SELECT id FROM shift_state WHERE localStartDay < :cutoff AND phase != 'ACTIVE')")
    abstract suspend fun purgeNotices(cutoff: String)
    @Query("DELETE FROM shift_state WHERE localStartDay < :cutoff AND phase != 'ACTIVE'")
    abstract suspend fun purgeShifts(cutoff: String)
    @Query("DELETE FROM trip_points") abstract suspend fun deletePoints()
    @Query("DELETE FROM rest_notice") abstract suspend fun deleteNotices()
    @Query("DELETE FROM shift_state") abstract suspend fun deleteShifts()

    @Transaction open suspend fun purge(cutoff: String) {
        purgePoints(cutoff); purgeDailyWork(cutoff); purgeNotices(cutoff); purgeShifts(cutoff)
        val wall = java.time.LocalDate.parse(cutoff).atStartOfDay(TRIP_ZONE).toInstant().toEpochMilli()
        purgeFatigueIntervals(wall); purgeFatigueBreaks(wall); purgeFatigueSnapshots(wall + 86_400_000)
    }
    @Query("UPDATE shift_state SET phase=:phase WHERE id=:id AND generation=:gen AND phase='ACTIVE'")
    abstract suspend fun closeActive(id: Long, gen: String, phase: String): Int
    @Query("UPDATE rest_notice SET state='ACK' WHERE createdWall >= :startWall AND createdWall < :endWall")
    abstract suspend fun acknowledgeNoticesForDay(startWall: Long, endWall: Long)
    @Transaction open suspend fun eraseDay(day: String, startWall: Long, endWall: Long) {
        require(endWall > startWall)
        deleteDay(day); deleteDailyWork(day); acknowledgeNoticesForDay(startWall, endWall)
        eraseFatigueIntervals(startWall, endWall); eraseFatigueBreaks(startWall, endWall)
        eraseFatigueSnapshots(startWall, endWall + 86_400_000)
    }
    @Transaction open suspend fun eraseAll() { deletePoints(); deleteAllDailyWork(); deleteNotices(); deleteShifts()
        eraseFatigueIntervals(Long.MIN_VALUE, Long.MAX_VALUE); eraseFatigueBreaks(Long.MIN_VALUE, Long.MAX_VALUE)
        eraseFatigueSnapshots(Long.MIN_VALUE, Long.MAX_VALUE) }
    @Transaction open suspend fun applyCapture(id: Long, gen: String, step: CaptureStep): Boolean {
        val old = shift(id) ?: return false
        if (old.phase != "ACTIVE" || gen != old.generation) return false
        val n = step.next
        if (step.point != null && (n.last?.wall ?: 0) <= old.lastWall) return false
        // Calls are serialized by the service. Defensive check for stale replay.
        if (n.activeMs < old.activeMs || n.last?.wall?.let { it < old.lastWall } == true) return false
        val emit = step.notice && !old.workNoticeClaimed
        step.point?.let { addPoint(TripPoint(shift = id, day = it.dayKey, segment = n.segment,
            wall = it.wall, elapsed = it.elapsed, lat = it.lat, lon = it.lon)) }
        n.last?.let { last ->
            splitTripWork(last.wall, n.activeMs - old.activeMs).forEach { (day, increment) ->
                putDayTotal(TripDayTotal(day, (work(day) ?: 0L) + increment))
            }
        }
        if (emit) addNotice(TripNotice(id, "PENDING", n.last?.wall ?: old.lastWall))
        step.accepted?.let { span -> fatigueCaptureRows(span, gen).forEach { addFatigueInterval(it) } }
        putShift(old.copy(activeMs = n.activeMs, movingMs = n.movingMs, lastSegment = n.segment,
            lastWall = n.last?.wall ?: old.lastWall, workNoticeClaimed = old.workNoticeClaimed || emit))
        return true
    }
}
@Database(entities = [TripShift::class, TripPoint::class, TripNotice::class, TripDayTotal::class, FatigueCaptureInterval::class, FatigueBreakRow::class, FatigueSnapshotRow::class], version = 3, exportSchema = true)
internal abstract class TripDatabase : RoomDatabase() {
    abstract fun trips(): TripDao
    companion object {
        internal val migration1to2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS trip_day_totals (day TEXT NOT NULL PRIMARY KEY, workMs INTEGER NOT NULL)")
            }
        }
        internal val migration2to3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS fatigue_intervals (startWall INTEGER NOT NULL, endWall INTEGER NOT NULL, moving INTEGER NOT NULL, generation TEXT NOT NULL, inPilot INTEGER NOT NULL, PRIMARY KEY(startWall,endWall))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_fatigue_intervals_endWall ON fatigue_intervals(endWall)")
                db.execSQL("CREATE TABLE IF NOT EXISTS fatigue_breaks (id TEXT NOT NULL PRIMARY KEY, startWall INTEGER NOT NULL, endWall INTEGER NOT NULL, confirmedWall INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_fatigue_breaks_endWall ON fatigue_breaks(endWall)")
                db.execSQL("CREATE TABLE IF NOT EXISTS fatigue_snapshots (atWall INTEGER NOT NULL PRIMARY KEY, version INTEGER NOT NULL, score INTEGER NOT NULL, reason TEXT NOT NULL)")
            }
        }
        @Volatile private var instance: TripDatabase? = null
        fun open(context: Context): TripDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, TripDatabase::class.java, "sahaya-trips.db").addMigrations(migration1to2, migration2to3).build().also { instance=it }
        }
    }
}

internal fun fatigueCaptureRows(span: AcceptedFatigueSpan, gen: String): List<FatigueCaptureInterval> {
    if (span.endWall - span.startWall !in 1L..MAX_CONTINUOUS_GAP_MS) return emptyList()
    val rows = mutableListOf<FatigueCaptureInterval>()
    var cursor = span.startWall
    while (cursor < span.endWall) {
        val next = minOf(cursor + MAX_FATIGUE_CHUNK_MS, span.endWall)
        val midnight = java.time.Instant.ofEpochMilli(next).atZone(TRIP_ZONE)
            .toLocalDate().atStartOfDay(TRIP_ZONE).toInstant().toEpochMilli()
        if (midnight in (cursor + 1) until next) {
            rows += FatigueCaptureInterval(cursor, midnight, span.moving, gen, span.inPilot)
            rows += FatigueCaptureInterval(midnight, next, span.moving, gen, span.inPilot)
        } else {
            rows += FatigueCaptureInterval(cursor, next, span.moving, gen, span.inPilot)
        }
        cursor = next
    }
    return rows
}

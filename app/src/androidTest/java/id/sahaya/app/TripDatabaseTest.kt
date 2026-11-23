package id.sahaya.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TripDatabaseTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: TripDatabase
    private val name="test-trips-${java.util.UUID.randomUUID()}.db"
    private val shift=TripShift(1,"test","ACTIVE",100,0,1,1000,false,"2026-11-23")
    private val fix=TripFix(11000,11000,-6.5,106.8,5f,"2026-11-23")
    private val step=CaptureStep(CaptureState(TRIP_REST_MS,0,1,fix,fix,true,false),fix,true)
    @Before fun open() { db=Room.databaseBuilder(context,TripDatabase::class.java,name).build() }
    @After fun close() { db.close(); context.deleteDatabase(name) }
    @Test fun noticeAndCountersSurviveReopening()=runBlocking {
        val dao=db.trips(); dao.putShift(shift)
        assertTrue(dao.applyCapture(1,"test",step))
        db.close(); open()
        assertEquals(TRIP_REST_MS,db.trips().shift(1)!!.activeMs)
        assertEquals(1,db.trips().points("2026-11-23").size)
        assertEquals("PENDING",db.trips().notice(1)!!.state)
    }
    @Test fun dailyWorkSurvivesReopenAndDeletesOnlySelectedDay()=runBlocking {
        val dao=db.trips(); dao.putShift(shift)
        val end=java.time.Instant.parse("2026-11-23T17:00:05Z").toEpochMilli()
        val observed=fix.copy(wall=end, dayKey="2026-11-24")
        assertTrue(dao.applyCapture(1,"test",CaptureStep(CaptureState(12_100,0,1,observed,observed,false,false),observed,false)))
        db.close(); open()
        val reopened=db.trips()
        assertEquals(7_000L,reopened.work("2026-11-23"))
        assertEquals(5_000L,reopened.work("2026-11-24"))
        reopened.eraseDay("2026-11-23",end-86_400_000,end-5_000)
        assertNull(reopened.work("2026-11-23"))
        assertEquals(5_000L,reopened.work("2026-11-24"))
    }
    @Test fun concurrentWritesCreateOneNotice()=runBlocking {
        val dao=db.trips(); dao.putShift(shift)
        coroutineScope { (1..8).map { async(Dispatchers.IO) { dao.applyCapture(1,"test",step) } }.awaitAll() }
        assertEquals(1,dao.pendingNotices().size)
    }
    @Test fun failedPointInsertRollsBackState()=runBlocking {
        val dao=db.trips(); dao.putShift(shift)
        withContext(Dispatchers.IO) { db.openHelper.writableDatabase.execSQL("CREATE TRIGGER deny_test_point BEFORE INSERT ON trip_points BEGIN SELECT RAISE(ABORT, 'TEST_DENY_POINT'); END") }
        val error=runCatching { dao.applyCapture(1,"test",step) }.exceptionOrNull()
        assertNotNull(error); assertTrue(error!!.message.orEmpty().contains("TEST_DENY_POINT"))
        assertEquals(100L,dao.shift(1)!!.activeMs); assertTrue(dao.points("2026-11-23").isEmpty()); assertNull(dao.notice(1))
    }
    @Test fun failureAfterInsertsAlsoRollsBack()=runBlocking {
        val dao=db.trips(); dao.putShift(shift)
        withContext(Dispatchers.IO) { db.openHelper.writableDatabase.execSQL("CREATE TRIGGER deny_test_update BEFORE UPDATE ON shift_state BEGIN SELECT RAISE(ABORT, 'TEST_DENY_UPDATE'); END") }
        val error=runCatching { dao.applyCapture(1,"test",step) }.exceptionOrNull()
        assertNotNull(error); assertTrue(error!!.message.orEmpty().contains("TEST_DENY_UPDATE"))
        assertEquals(100L,dao.shift(1)!!.activeMs); assertTrue(dao.points("2026-11-23").isEmpty()); assertNull(dao.notice(1))
    }
    @Test fun closedAndDeletedGenerationCannotWrite()=runBlocking {
        val dao=db.trips(); dao.putShift(shift)
        dao.closeActive(1,"test","STOPPED")
        assertFalse(dao.applyCapture(1,"test",step))
        dao.eraseAll()
        assertFalse(dao.applyCapture(1,"test",step)); assertTrue(dao.points("2026-11-23").isEmpty())
    }
    @Test fun purgeKeepsSevenCalendarDays()=runBlocking {
        val dao=db.trips()
        for (day in listOf("2026-11-16","2026-11-17","2026-11-23")) dao.addPoint(TripPoint(shift=1,day=day,segment=1,wall=1,elapsed=1,lat=0.0,lon=0.0))
        dao.purge("2026-11-17")
        assertTrue(dao.points("2026-11-16").isEmpty()); assertEquals(1,dao.points("2026-11-17").size)
    }
    @Test fun gapSegmentsRemainSeparateOnHistoryMap() {
        val points=listOf(TripPoint(1,1,"2026-11-23",1,1,1,0.0,0.0),TripPoint(2,1,"2026-11-23",2,2,2,1.0,1.0))
        assertEquals(listOf(1,1),tripLines(points).map { it.size })
    }
}

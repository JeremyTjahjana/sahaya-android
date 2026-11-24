package id.sahaya.app
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
class FatigueQaFormTest {

    @Test fun hourlyFormMatchesAllDimasCheckpoints() {
        val day=LocalDate.parse("2026-11-23")
        var id=0
        fun row(kind: String, a: String, b: String, selected: Boolean=false) =
            QaActivity(id++,kind,day.toString(),a,day.toString(),b,selected)
        val rows=listOf(row("sleep","00:00","05:30",true),row("ride","06:30","08:00"),
            row("ride","10:30","12:00"),row("ride","12:00","12:45"),row("rest","13:00","13:30",true),
            row("ride","13:30","14:30"),row("ride","16:45","18:00"))
        val slots=(6..17).associate { h -> QaWeatherHour(day,h) to when(h) {
            in 6..8 -> QaWeatherFields("25","85")
            in 9..11 -> QaWeatherFields("28","70")
            in 12..14 -> QaWeatherFields("32","65")
            else -> QaWeatherFields("27","80")
        } }
        for ((time,expected) in listOf("06:30" to 15,"09:00" to 24,"12:00" to 29,"13:00" to 35,
            "13:30" to 31,"15:00" to 47,"18:00" to 46)) {
            val parsed=qaCalculate(day.toString(),time,rows,true,slots)
            assertTrue(parsed.errors.toString(),parsed.errors.isEmpty())
            assertEquals(time,expected,fatigueScore(parsed.input!!).parts.score)
        }
    }
    @Test fun preservesMidnightAndRejectsAmbiguity() {
        assertNotNull(qaInstant("2026-11-24", "00:00"))
        assertNull(qaInstant("2026-11-31", "12:00"))
        assertNull(qaInstant("2026-11-24", "24:00"))
        assertNull(qaDecimal("NaN", 0.0..100.0))
        assertNull(qaDecimal("101", 0.0..100.0))
        assertEquals(65.5, qaDecimal("65,5", 0.0..100.0)!!, 0.0)
        val sleep = QaActivity(1,"sleep","2026-11-23","23:00","2026-11-24","05:30",true)
        assertNotNull(qaCalculate("2026-11-24","18:00",listOf(sleep),true,emptyMap()).input)
        assertNull(qaCalculate("2026-11-24","18:00",listOf(sleep,sleep.copy(id=2)),true,emptyMap()).input)
    }
    @Test fun doesNotMixUnavailableAndZero() {
        assertNull(qaCalculate("2026-11-24","18:00",emptyList(),false,emptyMap()).input!!.rides)
        val known = qaCalculate("2026-11-24","18:00",emptyList(),true,emptyMap()).input!!
        assertEquals(emptyList<FatigueSpan>(), known.rides)
        assertEquals(0.0, fatigueScore(known).parts.heat!!, 0.0)
        val rest = QaActivity(1,"rest","2026-11-24","13:00","2026-11-24","13:30")
        assertTrue(qaCalculate("2026-11-24","18:00",listOf(rest),true,emptyMap()).input!!.breaks.isEmpty())
    }
    @Test fun hourlyWeatherSplitsRideAndKeepsMidnight() {
        val day = LocalDate.parse("2026-11-24")
        val midnight = qaWeatherHour(QaWeatherHour(day,23),QaWeatherFields("27","0")).slot!!
        assertEquals(day.plusDays(1),midnight.span.end.atZone(FATIGUE_WIB).toLocalDate())
        assertTrue(qaWeatherHour(QaWeatherHour(day,12),QaWeatherFields()).invalidFields.isEmpty())
        assertEquals(setOf("rh"),qaWeatherHour(QaWeatherHour(day,12),QaWeatherFields("32","")).invalidFields)
        val ride = QaActivity(1,"ride",day.toString(),"12:45",day.toString(),"13:15")
        val weather = mapOf(QaWeatherHour(day,12) to QaWeatherFields("32","65"), QaWeatherHour(day,13) to QaWeatherFields("27","80"))
        val result = fatigueScore(qaCalculate(day.toString(),"18:00",listOf(ride),true,weather).input!!)
        assertEquals(15.0,result.hotMinutes!!,0.001)
        assertEquals(1.38828,result.parts.heat!!,0.001)
        assertNull(fatigueScore(qaCalculate(day.toString(),"18:00",listOf(ride),true,weather.filterKeys { it.hour == 12 }).input!!).parts.heat)
    }
}

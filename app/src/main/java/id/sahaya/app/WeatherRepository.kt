package id.sahaya.app

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import org.json.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

internal const val BMKG_REGION="32.71.03.1002"
internal object WeatherRepository {
    private val mutex=Mutex()
    private var lastAttemptElapsed: Long?=null
    private fun file(context: Context)=AtomicFile(File(context.noBackupFilesDir,"bmkg-forecast-v1.json"))
    fun snapshot(context: Context): Pair<Instant,List<BmkgSlot>>? = runCatching {
        val json=JSONObject(file(context).readFully().toString(Charsets.UTF_8))
        require(json.getInt("version")==1 && json.getString("region")==BMKG_REGION)
        val data=json.getJSONArray("slots")
        val slots=List(data.length()) { index -> val row=data.getJSONObject(index)
            BmkgSlot(Instant.parse(row.getString("at")),row.getInt("celsius"),row.getString("label"),
                row.optString("issue").takeIf { it.isNotBlank() }?.let(Instant::parse),
                row.optDouble("hu", Double.NaN).takeIf { it.isFinite() && it in 0.0..100.0 })
        }
        require(slots.isNotEmpty() && slots.size<=64 && slots.all { it.celsius in -80..65 && it.label.isNotBlank() })
        Instant.parse(json.getString("fetched")) to slots
    }.getOrNull()
    private fun view(fetched: Instant, slots: List<BmkgSlot>, now: Instant, failed: Boolean=false): BogorWeather {
        fun period(slot: BmkgSlot)=WeatherPeriod(slot.at.atZone(TRIP_ZONE).toLocalDateTime(),slot.celsius,slot.label)
        val current=slots.lastOrNull { it.at<=now && now<it.at.plusSeconds(10_800) }
        val fresh=current?.issuedAt?.let { it>=now.minusSeconds(18*3600) && it<=now.plusSeconds(600) }==true
        return BogorWeather(current?.takeIf { fresh }?.let(::period),slots.filter { it.at>now }.take(3).map(::period),slots,current?.issuedAt ?: slots.firstOrNull { it.at>now }?.issuedAt,fetched,failed)
    }
    suspend fun load(context: Context,manual: Boolean=false): BogorWeather = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now=Instant.now()
            val cached=snapshot(context)
            val elapsed=SystemClock.elapsedRealtime()
            val cooldown=if (manual) 60_000L else 3_600_000L
            if (lastAttemptElapsed?.let { elapsed-it in 0 until cooldown }==true ||
                (!manual && cached!=null && cached.first>now.minusSeconds(3600) && cached.first<=now)) {
                return@withLock cached?.let { view(it.first,it.second,now) } ?: error("BMKG_COOLDOWN")
            }
            lastAttemptElapsed=elapsed
            try {
                val body=readBmkg()
                currentCoroutineContext().ensureActive()
                val parsed=parseBmkgWeather(body,now)
                val slots=parsed.forecastSlots
                val fetchedAt=Instant.now()
                val bytes=JSONObject().apply {
                    put("version",1); put("region",BMKG_REGION); put("fetched",fetchedAt.toString())
                    put("slots",JSONArray(slots.map { slot -> JSONObject().apply {
                        put("at",slot.at.toString()); put("celsius",slot.celsius); put("label",slot.label); put("issue",slot.issuedAt?.toString().orEmpty()); slot.hu?.let { put("hu",it) }
                    } }))
                }.toString().toByteArray()
                currentCoroutineContext().ensureActive()
                val target=file(context); val stream=target.startWrite()
                try { stream.write(bytes); target.finishWrite(stream) } catch (error: Exception) { target.failWrite(stream); throw error }
                // Archive failure must not discard a valid baseline forecast card.
                runCatching { FatigueWeatherArchive.append(context,slots,fetchedAt) }
                view(fetchedAt,slots,fetchedAt)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { cached?.let { view(it.first,it.second,now,true) } ?: throw error }
        }
    }
    private fun readBmkg(): String {
        val connection=URL("https://api.bmkg.go.id/publik/prakiraan-cuaca?adm4=$BMKG_REGION").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout=8000; connection.readTimeout=8000; connection.instanceFollowRedirects=false
            check(connection.responseCode==200) { "BMKG_HTTP" }
            check(connection.contentType?.contains("json",ignoreCase=true)==true) { "BMKG_FORMAT" }
            return connection.inputStream.use { stream ->
                val out=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
                while (true) { val n=stream.read(buffer); if(n<0) break; check(out.size()+n<=512*1024) { "BMKG_SIZE" }; out.write(buffer,0,n) }
                out.toString("UTF-8")
            }
        } finally { connection.disconnect() }
    }
}

internal fun prepText(advice: PrepAdvice): String {
    fun time(at: Instant)=java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(TRIP_ZONE).format(at)
    return buildList {
        add("Siapkan helm, cek kendaraan dan bawa air minum.")
        if (!advice.hasFreshForecast) add("Prakiraan shift belum tersedia; siapkan perlengkapan sesuai kondisi.")
        advice.rainAt?.let { add("Prakiraan hujan sekitar ${time(it)} WIB · Bawa jas hujan.") }
        advice.hotAt?.let { add("Prakiraan ≥32°C sekitar ${time(it)} WIB · Siapkan air minum dan tempat teduh.") }
        add("Prakiraan Paledang · BMKG")
    }.joinToString(" ")
}

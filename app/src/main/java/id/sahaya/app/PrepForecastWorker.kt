package id.sahaya.app

import android.content.Context
import androidx.work.*
import java.time.Instant
import java.util.concurrent.TimeUnit

internal class PrepForecastWorker(context: Context,params: WorkerParameters): CoroutineWorker(context,params) {
    override suspend fun doWork(): Result {
        if (DevSimulation.state.value.enabled) return Result.success()
        val prefs=applicationContext.getSharedPreferences("work",Context.MODE_PRIVATE)
        val start=Instant.ofEpochMilli(inputData.getLong("start",0))
        val now=Instant.now()
        if (!prefs.getBoolean(REMINDER_ENABLED,false) || inputData.getString("revision")!=scheduleRevision(prefs) ||
            now>=start || now<start.minusSeconds(90*60) ||
            runCatching { prefs.profile().workSchedule().windowAt(start)?.start }.getOrNull()!=start) return Result.success()
        return try { WeatherRepository.load(applicationContext); Result.success() } catch (_: Exception) { Result.success() }
    }
    companion object {
        fun schedule(context: Context,shift: ShiftWindow?,revision: String) {
            val manager=WorkManager.getInstance(context)
            if (shift==null) { manager.cancelUniqueWork("prep_forecast"); context.getSharedPreferences("prep_delivery",Context.MODE_PRIVATE).edit().remove("prefetch").apply(); return }
            val delay=(shift.start.minusSeconds(90*60).toEpochMilli()-System.currentTimeMillis()).coerceAtLeast(0)
            val request=OneTimeWorkRequestBuilder<PrepForecastWorker>()
                .setInputData(workDataOf("start" to shift.start.toEpochMilli(),"revision" to revision))
                .setInitialDelay(delay,TimeUnit.MILLISECONDS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            // A stable shift/revision key prevents repeated UI reconciliation from replacing a due prefetch.
            val key="${shift.start.toEpochMilli()}:$revision"
            val prefs=context.getSharedPreferences("prep_delivery",Context.MODE_PRIVATE)
            if (prefs.getString("prefetch",null)!=key) {
                manager.enqueueUniqueWork("prep_forecast",ExistingWorkPolicy.REPLACE,request)
                prefs.edit().putString("prefetch",key).apply()
            }
        }
    }
}

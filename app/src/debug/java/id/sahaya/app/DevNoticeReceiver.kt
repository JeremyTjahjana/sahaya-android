package id.sahaya.app

import android.app.*
import android.content.*
import android.os.SystemClock

internal class DevNoticeReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context,intent: Intent) {
        if (!DevSimulation.state.value.enabled || intent.getStringExtra("generation")!=DevSimulation.generation || !context.canNotify()) return
        val manager=context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("dev_scenarios","Simulasi QA",NotificationManager.IMPORTANCE_DEFAULT))
        val open=PendingIntent.getActivity(context,91,Intent(context,MainActivity::class.java).setAction(OPEN)
            .putExtra("generation",DevSimulation.generation).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try { manager.notify(91,Notification.Builder(context,"dev_scenarios").setSmallIcon(R.drawable.sahaya_notification).setContentTitle("Simulasi · Persiapan shift")
            .setContentText("Ketuk untuk membuka checklist sintetis. GPS nyata tetap nonaktif.").setContentIntent(open).setAutoCancel(true).build()) } catch (_: SecurityException) { }
    }
    companion object {
        const val OPEN="id.sahaya.app.DEV_PREP_OPEN"
        private fun pending(context: Context)=PendingIntent.getBroadcast(context,91,Intent(context,DevNoticeReceiver::class.java)
            .setAction("id.sahaya.app.DEV_NOTICE").putExtra("generation",DevSimulation.generation),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun schedule(context: Context) { if (DevSimulation.state.value.enabled) context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,SystemClock.elapsedRealtime()+5000,pending(context)) }
        fun cancel(context: Context) { context.getSystemService(AlarmManager::class.java).cancel(pending(context)); context.getSystemService(NotificationManager::class.java).cancel(91) }
    }
}

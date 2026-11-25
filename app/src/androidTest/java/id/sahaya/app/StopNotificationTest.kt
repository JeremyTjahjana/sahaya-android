package id.sahaya.app

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StopNotificationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun grantNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    @Test fun backgroundStopNotificationCanBeDismissedWithoutOpeningTheApp() {
        grantNotifications()
        withRealStop {
            val notice = waitFor { manager.activeNotifications.firstOrNull { it.id == 82 }?.notification }
            assertEquals(listOf("Tandai tempat", "Bukan"), notice.actions.map { it.title.toString() })
            assertEquals(Notification.VISIBILITY_PRIVATE, notice.visibility)
            assertEquals("Sudah berhenti 5 menit", notice.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            notice.actions[1].actionIntent.send()
            waitFor { true.takeIf { ReminderEvents.pending.value.none { it.kind == ReminderKind.Stop && !it.simulated } } }
            waitFor { true.takeIf { manager.activeNotifications.none { it.id == 82 } } }
            assertFalse(MainActivity.visible)
        }
    }

    @Test fun markResolvesOriginalPointAfterMovementAndCannotBeReplayed() {
        grantNotifications()
        withRealStop {
            waitFor { manager.activeNotifications.firstOrNull { it.id == 82 } }
            instrumentation.runOnMainSync {
                val stop = ReminderEvents.pending.value.single { it.kind == ReminderKind.Stop && !it.simulated }
                val tap = Intent(ReminderEvents.ACTION_MARK_STOP).putExtra(ReminderEvents.EXTRA_REMINDER_ID, stop.id)
                    .putExtra("latitude", 12.0).putExtra("longitude", 42.0)
                ReminderEvents.onStopMovement(context, simulated = false)
                val result = ReminderEvents.takeStopContribution(context, tap)
                assertEquals(stop, result)
                assertNull(ReminderEvents.takeStopContribution(context, tap))
            }
        }
    }

    private fun withRealStop(test: () -> Unit) {
        val work = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        val enabled = work.getBoolean(TRACKING_ENABLED, false)
        val paused = work.getBoolean(TRACKING_PAUSED, false)
        try {
            instrumentation.runOnMainSync {
                work.edit().putBoolean(TRACKING_ENABLED, true).putBoolean(TRACKING_PAUSED, false).commit()
                ReminderEvents.clearRealStop(context)
                ReminderEvents.setForeground(context, false)
                val window = StopWindow()
                window.sample(1_000, 0.0, 0.0, 5f, true)
                var stop: Long? = null
                for (at in 11_000L..301_000L step 10_000) stop = window.sample(at, 0.0, 0.0, 5f, false) ?: stop
                ReminderEvents.onRealStop(context, 0.0, 0.0, checkNotNull(stop))
            }
            test()
        } finally {
            instrumentation.runOnMainSync {
                ReminderEvents.clearRealStop(context)
                work.edit().putBoolean(TRACKING_ENABLED, enabled).putBoolean(TRACKING_PAUSED, paused).commit()
            }
        }
    }

    private fun <T : Any> waitFor(probe: () -> T?): T {
        repeat(60) {
            probe()?.let { return it }
            Thread.sleep(50)
        }
        error("Expected stop notification state did not appear")
    }
}

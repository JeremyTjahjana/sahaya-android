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
        withSimulatedStop {
            val notice = waitFor { manager.activeNotifications.firstOrNull { it.id == 84 }?.notification }
            assertEquals(listOf("Tandai tempat", "Bukan"), notice.actions.map { it.title.toString() })
            assertEquals(Notification.VISIBILITY_PRIVATE, notice.visibility)
            assertEquals("Simulasi · Sudah berhenti 5 menit", notice.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            notice.actions[1].actionIntent.send()
            waitFor { true.takeIf { ReminderEvents.pending.value.none { it.kind == ReminderKind.Stop && it.simulated } } }
            waitFor { true.takeIf { manager.activeNotifications.none { it.id == 84 } } }
            assertFalse(MainActivity.visible)
        }
    }

    @Test fun markResolvesOriginalPointAfterMovementAndCannotBeReplayed() {
        grantNotifications()
        withSimulatedStop {
            waitFor { manager.activeNotifications.firstOrNull { it.id == 84 } }
            instrumentation.runOnMainSync {
                val stop = ReminderEvents.pending.value.single { it.kind == ReminderKind.Stop && it.simulated }
                val tap = Intent(ReminderEvents.ACTION_MARK_STOP).putExtra(ReminderEvents.EXTRA_REMINDER_ID, stop.id)
                    .putExtra("latitude", 12.0).putExtra("longitude", 42.0)
                DevSimulation.move(context, 0f, 1f)
                assertNotEquals(stop.latitude, DevSimulation.state.value.latitude)
                val result = ReminderEvents.takeStopContribution(context, tap)
                assertEquals(stop, result)
                assertNull(ReminderEvents.takeStopContribution(context, tap))
            }
        }
    }

    private fun withSimulatedStop(test: () -> Unit) {
        try {
            instrumentation.runOnMainSync {
                DevSimulation.setEnabled(context, true)
                ReminderEvents.setForeground(context, false)
                DevSimulation.move(context, 1f, 0f)
                DevSimulation.release(context)
                DevSimulation.advanceStop(context, 300_000)
            }
            test()
        } finally {
            instrumentation.runOnMainSync { DevSimulation.setEnabled(context, false) }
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

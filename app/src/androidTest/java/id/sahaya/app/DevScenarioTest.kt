package id.sahaya.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test

class DevScenarioTest {
    @Test fun obsoleteSimulationReceiverIsAbsent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        @Suppress("DEPRECATION")
        val info = runCatching { context.packageManager.getReceiverInfo(ComponentName(context, "id.sahaya.app.DevNoticeReceiver"), 0) }.getOrNull()
        assertNull(info)
    }
}

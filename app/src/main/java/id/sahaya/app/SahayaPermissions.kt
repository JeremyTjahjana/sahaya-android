package id.sahaya.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable internal fun SahayaPermissionPanel() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) revision++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { revision++ }
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { revision++; ScheduleReminder.sync(context) }
    val recognition = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { revision++; TrackingStarter.sync(context) }
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { revision++; TrackingStarter.sync(context) }
    fun androidSettings() { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
    val granted = remember(revision) {
        listOf(context.hasPreciseLocation(), context.hasMapLocationPermission(), context.canNotify(), context.hasActivityPermission(), context.hasBackgroundLocation())
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        PermissionItem("Lokasi", when { granted[0] -> "Presisi diizinkan"; granted[1] -> "Perkiraan saja · Rute perlu presisi"; else -> "Untuk posisi di peta dan rute GPS" },
            if (granted[0]) "Kelola lokasi" else "Izinkan lokasi") {
            if (granted[0]) androidSettings() else location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        PermissionItem("Notifikasi", if (granted[2]) "Diizinkan" else "Untuk pengingat dan status pelacakan", if (granted[2]) "Kelola notifikasi" else "Izinkan notifikasi") {
            if (Build.VERSION.SDK_INT >= 33 && !granted[2]) notification.launch(Manifest.permission.POST_NOTIFICATIONS)
            else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
        if (Build.VERSION.SDK_INT >= 29) {
            PermissionItem("Aktivitas fisik", if (granted[3]) "Diizinkan" else "Opsional · mendeteksi saat mulai berkendara", if (granted[3]) "Kelola aktivitas" else "Izinkan aktivitas") {
                if (granted[3]) androidSettings() else recognition.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            PermissionItem("Lokasi latar belakang", when { granted[4] -> "Diizinkan"; !granted[1] -> "Izinkan lokasi saat digunakan terlebih dahulu"; else -> "Opsional · untuk mulai otomatis dari latar" },
                "Atur lokasi latar belakang", enabled = granted[1]) {
                if (Build.VERSION.SDK_INT == 29 && !granted[4]) background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else androidSettings()
            }
        }
        TextButton(onClick={ androidSettings() }) { Txt("Buka Pengaturan Android", 12, true) }
    }
}

@Composable private fun PermissionItem(label: String, detail: String, action: String, enabled: Boolean = true, click: () -> Unit) {
    Plate(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start=10.dp,end=10.dp,top=8.dp)) {
            Txt(label, 13, true)
            Txt(detail, 11)
            TextButton(onClick=click, enabled=enabled, contentPadding=PaddingValues(horizontal=0.dp)) { Txt(action,12,true) }
        }
    }
}

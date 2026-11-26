package id.sahaya.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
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
            PermissionItem("Aktivitas fisik", if (granted[3]) "Diizinkan" else "Mendeteksi saat mulai berkendara", if (granted[3]) "Kelola aktivitas" else "Izinkan aktivitas") {
                if (granted[3]) androidSettings() else recognition.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            PermissionItem("Lokasi latar belakang", when { granted[4] -> "Diizinkan"; !granted[1] -> "Izinkan lokasi saat digunakan terlebih dahulu"; else -> "Untuk mulai otomatis dari latar" },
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

internal data class OnboardingPermissionState(
    val location: Boolean = false, val notifications: Boolean = false,
    val activity: Boolean = false, val sleep: Boolean = false,
)

@Composable internal fun OnboardingPermissionScreen(
    state: OnboardingPermissionState, location: () -> Unit, notifications: () -> Unit,
    activity: () -> Unit, sleep: () -> Unit, back: () -> Unit, next: () -> Unit, skip: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        OnboardingProgress(4, back, totalSteps = 6)
        Column(Modifier.weight(1f).verticalScroll(androidx.compose.foundation.rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Gap(8)
            androidx.compose.material3.Surface(color = OnboardingMint, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
                Box(Modifier.fillMaxWidth().height(115.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Art(R.drawable.v3_privacy, Modifier.size(110.dp))
                }
            }
            Txt("Pengaturan Izin", 26, true)
            Txt("Pilih izin yang ingin kamu aktifkan untuk membantu perjalananmu. Semua pilihan dapat diubah di Pengaturan.")
            PermissionSwitch("Akses Lokasi", "Rute disimpan di HP. Google menerima titik lokasi yang dibulatkan untuk mencari tempat terdekat.", state.location, location, "onboarding-location", 3,
                androidx.compose.ui.graphics.Color(0xFFFFF0DE), androidx.compose.ui.graphics.Color(0xFFF58B23))
            PermissionSwitch("Notifikasi", "Pengingat dan status pelacakan.", state.notifications, notifications, "onboarding-notifications", 5)
            PermissionSwitch("Aktivitas Fisik", "Mendeteksi awal berkendara, bukan faktor skor.", state.activity, activity, "onboarding-activity", 20)
            PermissionSwitch("Health Connect", "Membaca catatan tidur di HP untuk Skor Lelah.", state.sleep, sleep, "onboarding-sleep", 19)
            Gap(8)
        }
        OnboardingActions("Selesai & Lanjutkan", next, skip)
    }
}

@Composable private fun PermissionSwitch(
    label: String, detail: String, checked: Boolean, click: () -> Unit, tag: String, icon: Int,
    circleColor: androidx.compose.ui.graphics.Color = OnboardingMint,
    iconColor: androidx.compose.ui.graphics.Color = OnboardingGreen,
) {
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(16.dp),
        color = androidx.compose.ui.graphics.Color.White,
        border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0xFFD7E4D9)),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(circleColor, CircleShape),
                contentAlignment = androidx.compose.ui.Alignment.Center) {
                NavGlyph(icon, iconColor)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Txt(label, 16, true)
                Txt(detail, 12, color = androidx.compose.ui.graphics.Color(0xFF4F6255))
            }
            Spacer(Modifier.width(8.dp))
            androidx.compose.material3.Switch(checked, { click() }, modifier = Modifier.testTag(tag).semantics { contentDescription = label })
        }
    }
}

@Composable internal fun OnboardingPermissions(chosen: Boolean, choose: () -> Unit, back: () -> Unit, next: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("work", android.content.Context.MODE_PRIVATE) }
    var revision by remember { mutableIntStateOf(0) }
    var sleepGranted by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) revision++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(revision) { sleepGranted = prefs.getBoolean(FATIGUE_SLEEP_OPT_IN, false) && fatigueCanReadSleep(context) }
    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (context.hasMapLocationPermission()) {
            choose()
            TrackingStarter.sync(context)
        }
        revision++
    }
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted || context.canNotify()) {
            prefs.edit().putBoolean(REMINDER_ENABLED, true).apply()
            ScheduleReminder.sync(context)
        }
        revision++
    }
    val recognition = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        TrackingStarter.sync(context)
        revision++
    }
    val sleep = rememberLauncherForActivityResult(androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()) {
        prefs.edit().putBoolean(FATIGUE_SLEEP_OPT_IN, fatigueSleepPermission in it).apply(); revision++
    }
    LaunchedEffect(revision) {
        if (context.canNotify() && !prefs.contains(REMINDER_ENABLED)) {
            prefs.edit().putBoolean(REMINDER_ENABLED, true).apply()
            ScheduleReminder.sync(context)
        }
    }
    val state = remember(revision, chosen, sleepGranted) { OnboardingPermissionState(
        prefs.getBoolean(TRACKING_ENABLED, false) && context.hasMapLocationPermission(),
        context.canNotify() && prefs.getBoolean(REMINDER_ENABLED, true),
        context.hasActivityPermission(),
        sleepGranted,
    ) }
    fun settings() { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
    OnboardingPermissionScreen(state, {
        if (prefs.getBoolean(TRACKING_ENABLED, false) && context.hasMapLocationPermission()) {
            TrackingStarter.setEnabled(context, false)
            prefs.edit().putBoolean("places_consent", false).apply(); revision++
        } else {
            choose()
            if (!context.hasPreciseLocation()) location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            else TrackingStarter.sync(context)
            revision++
        }
    }, {
        if (Build.VERSION.SDK_INT >= 33 && !context.canNotify()) {
            notification.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (context.canNotify()) {
            val nextVal = !prefs.getBoolean(REMINDER_ENABLED, true)
            prefs.edit().putBoolean(REMINDER_ENABLED, nextVal).apply()
            ScheduleReminder.sync(context)
            revision++
        } else {
            settings()
        }
    }, {
        if (Build.VERSION.SDK_INT >= 29 && !context.hasActivityPermission()) recognition.launch(Manifest.permission.ACTIVITY_RECOGNITION) else settings()
    }, {
        if (sleepGranted) { prefs.edit().putBoolean(FATIGUE_SLEEP_OPT_IN, false).apply(); revision++ }
        else if (fatigueHealthClient(context) != null) sleep.launch(setOf(fatigueSleepPermission))
        else settings()
    }, back, next, next)
}

@Composable internal fun TrackingPrivacyChoices(prefs: android.content.SharedPreferences) {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val recording = remember(revision) { prefs.getBoolean(TRACKING_ENABLED, false) }
    val paused = remember(revision) { prefs.getBoolean(TRACKING_PAUSED, false) }
    val places = remember(revision) { prefs.getBoolean("places_consent", false) }
    Txt("Rute disimpan di HP. Google menerima titik lokasi yang dibulatkan untuk mencari tempat terdekat.", 13)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { TrackingStarter.startVisible(context) }
    TextButton(onClick={
        prefs.edit().putBoolean("places_consent", true).apply()
        TrackingStarter.setEnabled(context,true)
        if (!context.hasPreciseLocation()) permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        else TrackingStarter.startVisible(context)
    }) { Txt("Setujui akses lokasi & kedua penggunaan", 13, true) }
    PermissionSwitch("Pencatatan Otomatis", "Rute lokal, perlu lokasi presisi dan notifikasi.", recording && !paused, {
        if (recording && !paused) TrackingStarter.setEnabled(context,false)
        else { TrackingStarter.setEnabled(context,true); TrackingStarter.startVisible(context) }
        prefs.edit().putBoolean("fatigue_example_retired", true).apply()
    }, "settings-recording", 2)
    PermissionSwitch("Pencarian Google", "Pilihan terpisah; tidak mengubah pencatatan rute.", places, {
        prefs.edit().putBoolean("places_consent", !places).apply()
    }, "settings-places", 3)
}

package id.sahaya.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class EmergencyContact(
    val name: String = "",
    val relation: String = "Istri",
    val email: String = "",
    val enabled: Boolean = true,
) {
    val hasContact: Boolean get() = email.isNotBlank()
    val isActive: Boolean get() = enabled && hasContact
    val summary: String get() = when {
        !hasContact -> "Opsional · Hubungi saat kelelahan tinggi"
        !enabled -> "Nonaktif · ${name.ifBlank { relation }}"
        else -> "${name.ifBlank { relation }} ($email)"
    }
}

internal object EmergencyContactStore {
    private const val K_NAME = "emergency_contact_name"
    private const val K_REL = "emergency_contact_relation"
    private const val K_EMAIL = "emergency_contact_email"
    private const val K_ENABLED = "emergency_contact_enabled"

    fun read(context: Context): EmergencyContact {
        val prefs = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        return EmergencyContact(
            name = prefs.getString(K_NAME, "").orEmpty(),
            relation = prefs.getString(K_REL, "Istri").orEmpty().ifBlank { "Istri" },
            email = prefs.getString(K_EMAIL, "").orEmpty(),
            enabled = prefs.getBoolean(K_ENABLED, true),
        )
    }

    fun save(context: Context, contact: EmergencyContact) {
        context.getSharedPreferences("work", Context.MODE_PRIVATE).edit()
            .putString(K_NAME, contact.name.trim())
            .putString(K_REL, contact.relation.trim().ifBlank { "Keluarga" })
            .putString(K_EMAIL, contact.email.trim())
            .putBoolean(K_ENABLED, contact.enabled)
            .apply()
    }
}

internal fun buildCriticalFatigueMessage(driverName: String, score: Int, at: Instant = Instant.now()): String {
    val who = driverName.trim().ifBlank { "Pengemudi SAHAYA" }
    val time = DateTimeFormatter.ofPattern("HH:mm 'WIB'", Locale.forLanguageTag("id-ID"))
        .withZone(FATIGUE_WIB).format(at)
    return "Halo, ini peringatan dari SAHAYA. Terdeteksi kelelahan tinggi pada $who (skor $score/100) pada pukul $time. Mohon bantu ingatkan untuk segera menepi dan beristirahat demi keselamatan di jalan."
}

internal fun postCriticalFatigueNotification(context: Context, score: Int, contact: EmergencyContact): Boolean {
    if (!context.canNotify() || !contact.isActive) return false
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    val channel = "critical_fatigue"
    manager.createNotificationChannel(
        NotificationChannel(channel, "Peringatan Kelelahan Tinggi", NotificationManager.IMPORTANCE_HIGH)
    )
    if (manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return false
    val target = contact.name.ifBlank { contact.relation }
    val body = "Terdeteksi kelelahan tinggi. Ketuk untuk mengirim email peringatan ke $target dan segera menepi untuk istirahat."
    return try {
        manager.notify(
            990,
            Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.sahaya_notification)
                .setContentTitle("🚨 Kelelahan Tinggi Terdeteksi · Kabari $target")
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setContentIntent(sahayaPendingIntent(context, 990))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build(),
        )
        true
    } catch (_: SecurityException) {
        false
    }
}

internal const val SAHAYA_EMAIL_ENDPOINT = "https://sahaya-test-download.vercel.app/api/send-fatigue-alert"

internal data class AutoEmailResult(val sent: Boolean, val detail: String)

private fun escapeJson(s: String): String =
    s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ")

internal suspend fun sendAutomaticFatigueEmail(
    toEmail: String,
    targetName: String,
    driverName: String,
    score: Int,
    at: Instant = Instant.now(),
): AutoEmailResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    val cleanEmail = toEmail.trim()
    if (cleanEmail.isBlank()) return@withContext AutoEmailResult(false, "Alamat email belum diisi.")
    val timeWib = DateTimeFormatter.ofPattern("HH:mm 'WIB'", Locale.forLanguageTag("id-ID"))
        .withZone(FATIGUE_WIB).format(at)
    val payload = """{"toEmail":"${escapeJson(cleanEmail)}","targetName":"${escapeJson(targetName.ifBlank { "Keluarga" })}","driverName":"${escapeJson(driverName.ifBlank { "Pengemudi SAHAYA" })}","score":$score,"timeWib":"${escapeJson(timeWib)}"}"""
    try {
        val conn = java.net.URL(SAHAYA_EMAIL_ENDPOINT).openConnection() as javax.net.ssl.HttpsURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 8_000
            conn.readTimeout = 10_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode in 200..299) {
                AutoEmailResult(true, "Email peringatan otomatis dari SAHAYA berhasil dikirim ke $cleanEmail.")
            } else {
                AutoEmailResult(false, "Server email belum merespons (${conn.responseCode}).")
            }
        } finally {
            conn.disconnect()
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        AutoEmailResult(false, "Tidak ada koneksi untuk mengirim email otomatis.")
    }
}

internal fun openEmailAlert(context: Context, email: String, driverName: String, score: Int, message: String): Boolean {
    val clean = email.trim()
    if (clean.isBlank()) return false
    val subject = "Peringatan Kelelahan Tinggi SAHAYA (${driverName.ifBlank { "Driver" }})"
    val uri = Uri.parse("mailto:${Uri.encode(clean)}?subject=${Uri.encode(subject)}&body=${Uri.encode(message)}")
    return try {
        context.startActivity(Intent(Intent.ACTION_SENDTO, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmergencyContactOnboardingStep(
    initial: EmergencyContact,
    onBack: () -> Unit,
    onFinish: (EmergencyContact) -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var relation by remember { mutableStateOf(initial.relation) }
    var email by remember { mutableStateOf(initial.email) }
    val relations = listOf("Istri", "Suami", "Orang Tua", "Keluarga")
    Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = 20.dp)) {
        OnboardingProgress(6, onBack, totalSteps = 6)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Gap(4)
            Box(Modifier.fillMaxWidth().height(115.dp).background(OnboardingMint, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
                Art(R.drawable.v3_privacy, Modifier.size(100.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Email Orang Tercinta", 24, true, modifier = Modifier.weight(1f))
                Surface(color = OnboardingMint, shape = CircleShape) {
                    Txt("Opsional", 11, true, OnboardingGreen, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
            Txt("Jika terdeteksi kelelahan tinggi, kontak ini akan dihubungi melalui email agar keluarga bisa membantu mengingatkanmu beristirahat. Seluruh bagian ini bersifat opsional dan dapat dilewati.", 13, color = Color(0xFF4F6255))
            Txt("Hubungan", 13, true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                relations.forEach { item ->
                    FilterChip(
                        selected = relation == item,
                        onClick = { relation = item },
                        label = { Txt(item, 12) },
                        modifier = Modifier.heightIn(min = 44.dp),
                    )
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                modifier = Modifier.fillMaxWidth(),
                label = { Txt("Nama orang tercinta (mis. Siti)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it.take(80) },
                modifier = Modifier.fillMaxWidth(),
                label = { Txt("Alamat email") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
            Gap(6)
        }
        OnboardingActions(
            label = "Simpan & Selesai",
            next = {
                onFinish(EmergencyContact(name, relation, email, enabled = email.isNotBlank()))
            },
            skip = { onFinish(EmergencyContact(enabled = false)) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmergencyContactEditDialog(
    initial: EmergencyContact,
    onSave: (EmergencyContact) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var relation by remember { mutableStateOf(initial.relation) }
    var email by remember { mutableStateOf(initial.email) }
    var enabled by remember { mutableStateOf(initial.enabled) }
    val relations = listOf("Istri", "Suami", "Orang Tua", "Keluarga")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Txt("Email Orang Tercinta", 20, true) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Txt("Opsional. Jika terdeteksi kelelahan tinggi, kontak ini akan dihubungi melalui email.", 12, color = Color(0xFF4F6255))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Txt("Aktifkan peringatan email", 14, true)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    relations.forEach { item ->
                        FilterChip(selected = relation == item, onClick = { relation = item }, label = { Txt(item, 12) })
                    }
                }
                OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Txt("Nama kontak") }, singleLine = true)
                OutlinedTextField(email, { email = it.take(80) }, Modifier.fillMaxWidth(), label = { Txt("Alamat email") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(EmergencyContact(name, relation, email, enabled)) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22B55E), contentColor = Color.White),
            ) { Txt("Simpan", 13, true, Color.White) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Txt("Batal", 13, true) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CriticalFatigueContactSheet(
    driverName: String,
    score: Int,
    contact: EmergencyContact,
    autoStatus: AutoEmailResult? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val message = remember(driverName, score) { buildCriticalFatigueMessage(driverName, score) }
    val targetLabel = contact.name.ifBlank { contact.relation }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(color = Color(0xFFFDECE8), shape = CircleShape) {
                Txt("🚨 Kelelahan Tinggi Terdeteksi", 13, true, Color(0xFFC94A29), modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
            Txt(
                when {
                    autoStatus == null -> "Mengirim Email Otomatis ke $targetLabel…"
                    autoStatus.sent -> "Email Otomatis Terkirim ke $targetLabel"
                    else -> "Email Otomatis Belum Terkirim"
                },
                21,
                true,
            )
            Surface(
                color = if (autoStatus?.sent == true) OnboardingMint else Color(0xFFF7FAF8),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (autoStatus == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = OnboardingGreen)
                    else Txt(if (autoStatus.sent) "✅" else "⚠️", 18)
                    Txt(
                        autoStatus?.detail ?: "SAHAYA sedang mengirim pemberitahuan otomatis ke ${contact.email}…",
                        13,
                        color = Color(0xFF1A2E22),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Txt("Segera menepi di tempat aman dan luangkan waktu untuk beristirahat.", 14, color = Color(0xFF4F6255))
            if (autoStatus != null && !autoStatus.sent && contact.email.isNotBlank()) {
                Button(
                    onClick = { openEmailAlert(context, contact.email, driverName, score, message); onDismiss() },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF28B463), contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Txt("Kirim Manual via Aplikasi Email", 14, true, Color.White) }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                Txt("Tutup", 14, true, OnboardingGreen)
            }
        }
    }
}

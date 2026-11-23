package id.sahaya.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val AccountBackground = Color(0xFFF0F6EF)
private val AccountGreen = Color(0xFF11663B)
private val Pill = RoundedCornerShape(28.dp)
private enum class Form { Login, Register, Reset }

@Composable
internal fun rememberAccountUser(account: SahayaAccount?): FirebaseUser? {
    var user by remember(account) { mutableStateOf(account?.auth?.currentUser) }
    DisposableEffect(account) {
        val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
        account?.auth?.addAuthStateListener(listener)
        onDispose { account?.auth?.removeAuthStateListener(listener) }
    }
    return user
}

@Composable
internal fun AccountLogin(account: SahayaAccount, initial: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf(Form.Login) }
    var email by rememberSaveable { mutableStateOf("") }
    // Do not retain a password in the Activity state Bundle or on disk.
    var password by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val resetSent = "Jika email terdaftar, cek kotak masuk dan spam untuk tautan reset."
    fun switch(to: Form) { mode = to; password = ""; reveal = false; message = null }
    fun runAuth(action: suspend () -> Unit, done: () -> Unit) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try { action(); done() }
            catch (e: Exception) { message = accountError(e) }
            finally { busy = false; password = ""; reveal = false }
        }
    }
    fun back() { if (!busy) { if (mode == Form.Login) close() else switch(Form.Login) } }
    BackHandler { back() }
    BoxWithConstraints(Modifier.fillMaxSize().background(AccountBackground).safeDrawingPadding().imePadding()) {
        val viewport = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = viewport),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (!initial || mode != Form.Login) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    TextButton(onClick = ::back, enabled = !busy) { Txt("‹  Kembali", 13, true, AccountGreen) }
                }
                Spacer(Modifier.height(if (initial && mode == Form.Login) 26.dp else 4.dp))
                Art(R.drawable.v3_helmet, Modifier.size(if (mode == Form.Login) 112.dp else 88.dp), "Logo SAHAYA")
                Txt(when (mode) { Form.Login -> "Sahaya"; Form.Register -> "Daftar akun"; Form.Reset -> "Lupa sandi?" },
                    if (mode == Form.Login) 48 else 30, true)
                Txt(when (mode) {
                    Form.Login -> "Teman baik di perjalanan kerja."
                    Form.Register -> "Buat akun dengan email kamu."
                    Form.Reset -> "Masukkan email untuk menerima tautan reset."
                }, 13)
                Spacer(Modifier.height(24.dp))
                if (mode == Form.Login) {
                    OutlinedButton(onClick = { runAuth({ account.signInGoogle(context) }, close) }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp), shape = Pill,
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = Color(0xFF1F1F1F))) {
                        Art(R.drawable.google_sign_in_mark, Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Lanjutkan dengan Google", style = MaterialTheme.typography.labelLarge)
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f), color = Color(0xFFD2E0D3))
                        Txt("atau masuk dengan email", 12, modifier = Modifier.padding(horizontal = 10.dp))
                        HorizontalDivider(Modifier.weight(1f), color = Color(0xFFD2E0D3))
                    }
                }
                AccountField("Email", email, { email = it.take(254) }, "driver@email.com", !busy)
                if (mode != Form.Reset) {
                    Gap(12)
                    AccountField("Kata Sandi", password, { password = it.take(512) }, "Masukkan kata sandi", !busy,
                        secret = true, reveal = reveal, onReveal = { reveal = !reveal })
                    if (mode == Form.Login) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        TextButton(onClick = { switch(Form.Reset) }, enabled = !busy) { Txt("Lupa sandi?", 13, true, AccountGreen) }
                    } else {
                        Gap(6)
                        Txt("Gunakan minimal 6 karakter.", 12, modifier = Modifier.align(Alignment.Start))
                    }
                }
                message?.let { Txt(it, 12, color = if (it == resetSent) AccountGreen else MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
                Gap(if (mode == Form.Login) 4 else 18)
                Button(onClick = {
                    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
                        message = "Masukkan alamat email yang valid."
                    } else if (mode == Form.Register && password.length < 6) {
                        message = "Kata sandi minimal 6 karakter."
                    } else if (mode != Form.Reset && password.isEmpty()) {
                        message = "Masukkan kata sandi."
                    } else when (mode) {
                        Form.Login -> runAuth({ account.signInEmail(email, password) }, close)
                        Form.Register -> runAuth({ account.register(email, password) }, close)
                        Form.Reset -> runAuth({ account.resetPassword(email) }) { message = resetSent }
                    }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = Pill,
                    colors = ButtonDefaults.buttonColors(containerColor = AccountGreen, contentColor = Color.White)) {
                    Text(if (busy) "Memproses…" else when (mode) {
                        Form.Login -> "Masuk"; Form.Register -> "Daftar"; Form.Reset -> "Kirim tautan reset"
                    }, style = MaterialTheme.typography.titleSmall)
                }
                if (mode == Form.Login) Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt("Belum punya akun?", 14)
                    TextButton(enabled = !busy, onClick = { switch(Form.Register) }) { Txt("Daftar", 14, true, AccountGreen) }
                }
                if (initial && mode == Form.Login) TextButton(enabled = !busy, onClick = close) {
                    Txt("Lanjut tanpa akun", 13, true, AccountGreen)
                }
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Gap(12)
                Surface(shape = Pill, color = Color(0xFFC8EBD0)) { Txt("Kota Bogor", 12, true, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) }
                Art(R.drawable.v3_wave, Modifier.fillMaxWidth().height(53.dp), scale = ContentScale.FillBounds)
            }
        }
    }
}

@Composable
private fun AccountField(label: String, value: String, change: (String) -> Unit, hint: String, enabled: Boolean,
    secret: Boolean = false, reveal: Boolean = false, onReveal: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Txt(label, 13, true)
        OutlinedTextField(value, change, enabled = enabled, singleLine = true,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            placeholder = { Text(hint) }, shape = Pill,
            keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Email),
            visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
            trailingIcon = if (secret) ({ TextButton(enabled = enabled, onClick = onReveal) { Txt(if (reveal) "Sembunyi" else "Lihat", 11, true, AccountGreen) } }) else null)
    }
}

@Composable
internal fun AccountSettings(account: SahayaAccount, user: FirebaseUser, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(user.uid) { mutableStateOf(user.displayName.orEmpty()) }
    var verified by remember(user.uid) { mutableStateOf(user.isEmailVerified) }
    var logout by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val passwordProvider = user.providerData.any { it.providerId == "password" }
    fun run(messageOnSuccess: String? = null, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try { action(); if (messageOnSuccess != null) message = messageOnSuccess }
            catch (e: Exception) { message = accountError(e) }
            finally { busy = false }
        }
    }
    if (logout) {
        AlertDialog(onDismissRequest = { if (!busy) logout = false }, title = { Text("Keluar dari akun?") },
            text = { Text("Riwayat kerja dan draf tetap tersimpan di HP ini.") },
            confirmButton = { TextButton(enabled = !busy, onClick = { run { account.signOut(context); close() } }) { Text("Keluar") } },
            dismissButton = { TextButton(enabled = !busy, onClick = { logout = false }) { Text("Batal") } })
        return
    }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("Atur akun") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(user.email.orEmpty())
            if (passwordProvider) {
                Text(if (verified) "Email terverifikasi" else "Email belum terverifikasi")
                if (!verified) {
                    TextButton(enabled = !busy, onClick = { run("Cek kotak masuk dan spam.") { account.sendVerification() } }) { Text("Kirim verifikasi email") }
                    TextButton(enabled = !busy, onClick = { run { account.reload(); verified = user.isEmailVerified; if (!verified) message = "Email belum terverifikasi." } }) { Text("Cek status verifikasi") }
                }
                user.email?.let { email -> TextButton(enabled = !busy, onClick = { run("Cek kotak masuk dan spam untuk tautan reset.") { account.resetPassword(email) } }) { Text("Reset kata sandi") } }
            } else Text("Masuk dengan Google")
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Nama akun") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
            message?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            TextButton(enabled = !busy, onClick = { logout = true }) { Text("Keluar", color = MaterialTheme.colorScheme.error) }
        } }, confirmButton = { TextButton(enabled = !busy && name.isNotBlank() && name.trim() != user.displayName,
            onClick = { run("Nama akun disimpan.") { account.rename(name) } }) { Text(if (busy) "Memproses…" else "Simpan nama") } },
        dismissButton = { TextButton(enabled = !busy, onClick = close) { Text("Tutup") } })
}

private fun accountError(e: Exception): String? = when (e) {
    is CancellationException -> throw e
    is GetCredentialCancellationException -> null
    is NoCredentialException -> "Tidak ada akun Google yang tersedia. Tambahkan akun di HP atau masuk dengan email."
    is FirebaseNetworkException -> "Koneksi bermasalah. Periksa internet lalu coba lagi."
    is FirebaseTooManyRequestsException -> "Terlalu banyak percobaan. Coba lagi nanti."
    is FirebaseAuthException -> when (e.errorCode) {
        "ERROR_INVALID_EMAIL" -> "Masukkan alamat email yang valid."
        "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" -> "Email atau kata sandi tidak cocok."
        "ERROR_EMAIL_ALREADY_IN_USE", "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" -> "Coba masuk dengan cara yang sudah kamu pakai, atau pilih Lupa sandi."
        "ERROR_WEAK_PASSWORD" -> "Kata sandi terlalu lemah. Gunakan minimal 6 karakter."
        "ERROR_USER_DISABLED" -> "Akun ini tidak dapat digunakan."
        else -> "Akun belum bisa diproses. Coba lagi."
    }
    else -> "Belum berhasil. Coba lagi atau gunakan cara masuk lain."
}

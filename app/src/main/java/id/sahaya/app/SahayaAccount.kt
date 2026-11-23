package id.sahaya.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.ClearCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.tasks.await

internal class SahayaAccount internal constructor(internal val app: FirebaseApp, private val webClient: String) {
    val auth = FirebaseAuth.getInstance(app)

    suspend fun signInGoogle(context: Context) {
        val activity = requireNotNull(context.findAccountActivity())
        val result = CredentialManager.create(activity).getCredential(activity,
            GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(webClient).build()).build())
        val credential = result.credential as? CustomCredential ?: error("Unexpected credential")
        check(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
    }

    suspend fun signInEmail(email: String, password: String) {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun register(email: String, password: String) {
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun resetPassword(email: String) {
        auth.setLanguageCode("id")
        try { auth.sendPasswordResetEmail(email.trim()).await() }
        catch (e: FirebaseAuthInvalidUserException) {
            if (e.errorCode != "ERROR_USER_NOT_FOUND") throw e
        }
    }

    suspend fun sendVerification() {
        auth.setLanguageCode("id")
        checkNotNull(auth.currentUser).sendEmailVerification().await()
    }

    suspend fun rename(name: String) {
        checkNotNull(auth.currentUser).updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
    }

    suspend fun reload() { checkNotNull(auth.currentUser).reload().await() }

    suspend fun signOut(context: Context) {
        auth.signOut()
        try { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
        catch (_: ClearCredentialException) { /* Firebase session is already cleared. */ }
    }

    companion object {
        private const val APP_NAME = "sahaya-rest-pilot"

        fun open(context: Context): SahayaAccount? {
            val application = context.applicationContext
            fun resource(name: String): String? {
                val id = application.resources.getIdentifier(name, "string", application.packageName)
                return if (id != 0) application.getString(id) else null
            }
            val web = resource("sahaya_pilot_web_client") ?: return null
            val appId = resource("sahaya_pilot_app_id") ?: return null
            val apiKey = resource("sahaya_pilot_api_key") ?: return null
            val app = FirebaseApp.getApps(application).firstOrNull { it.name == APP_NAME }
                ?: FirebaseApp.initializeApp(application, FirebaseOptions.Builder().setProjectId("sahaya-pilot")
                    .setApplicationId(appId).setApiKey(apiKey).build(), APP_NAME)
            return SahayaAccount(app, web)
        }
    }
}

private tailrec fun Context.findAccountActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.takeUnless { it === this }?.findAccountActivity()
    else -> null
}

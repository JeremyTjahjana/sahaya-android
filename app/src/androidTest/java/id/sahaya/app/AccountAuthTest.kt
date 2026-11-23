package id.sahaya.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AccountAuthTest {
    @Test fun emailAccountCanRegisterRenameResetAndSignBackInAfterLogout() = runBlocking {
        // Explicit opt-in; never call the real Firebase project from this test.
        assumeTrue(InstrumentationRegistry.getArguments().getString("authEmulator") == "true")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val id = UUID.randomUUID().toString()
        val app = FirebaseApp.initializeApp(context, FirebaseOptions.Builder().setProjectId("demo-sahaya-auth")
            .setApplicationId("1:1234:android:abcd").setApiKey("demo-test-key").build(), "sahaya-auth-test-$id")
        val account = SahayaAccount(app, "unused")
        account.auth.useEmulator("10.0.2.2", 9099)
        val email = "$id@example.test"
        val password = UUID.randomUUID().toString()
        try {
            withTimeout(30_000) {
                account.register(email, password)
                val user = requireNotNull(account.auth.currentUser)
                val uid = user.uid
                assertEquals(email, user.email)
                assertFalse(user.isEmailVerified)
                account.rename("Driver QA")
                account.reload()
                assertEquals("Driver QA", account.auth.currentUser?.displayName)
                account.sendVerification()
                account.signOut(context)
                assertNull(account.auth.currentUser)
                account.resetPassword(email)
                account.signInEmail(email, password)
                assertEquals(uid, account.auth.currentUser?.uid)
                account.auth.currentUser?.delete()?.await()
            }
        } finally {
            account.auth.signOut()
            app.delete()
        }
        Unit
    }
}

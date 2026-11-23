package id.sahaya.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun claimProviderCall(context: Context, provider: ProviderApi): Boolean = withContext(Dispatchers.IO) {
    RollingProviderLimit(context.applicationContext.getSharedPreferences("provider-limits", Context.MODE_PRIVATE))
        .claim(provider)
}

internal class RollingProviderLimit(private val prefs: SharedPreferences) {
    companion object { private val lock = Any() }

    fun claim(provider: ProviderApi, now: () -> Long = System::currentTimeMillis): Boolean = synchronized(lock) {
        val key = "rolling_${provider.name}"
        val raw = try { prefs.getString(key, null) } catch (_: ClassCastException) { return false }
        val stored = raw?.split(',')?.map { it.toLongOrNull() ?: return false }.orEmpty()
        val next = nextProviderAttempts(stored, now()) ?: return false
        prefs.edit().putString(key, next.joinToString(",")).commit()
    }
}

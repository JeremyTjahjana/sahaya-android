package id.sahaya.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.google.android.libraries.places.api.model.PhotoMetadata
import com.google.android.libraries.places.api.net.kotlin.awaitFetchResolvedPhotoUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private val cardPhotoCache = object : LruCache<String, Bitmap>(40) {}

@Suppress("DEPRECATION") // Places 6.1.0 retains URI resolution; the UI Kit widget does not fit the thumbnail slot.
internal suspend fun loadGoogleCardPhoto(context: Context, metadata: PhotoMetadata, canFetch: () -> Boolean): Bitmap? {
    if (!BuildConfig.PLACES_ENABLED || !canFetch() || !context.hasMapLocationPermission()) return null
    val cacheKey = metadata.toString()
    cardPhotoCache.get(cacheKey)?.let { return it }
    val client = newPlacesClient(context) ?: return null
    if (!claimProviderCall(context, ProviderApi.Places) || !canFetch() || !context.hasMapLocationPermission()) return null
    return withTimeoutOrNull(10_000L) {
        try {
            val uri = client.awaitFetchResolvedPhotoUri(metadata) {
                setMaxWidth(320)
                setMaxHeight(320)
            }.uri ?: return@withTimeoutOrNull null
            if (uri.scheme != "https") return@withTimeoutOrNull null
            withContext(Dispatchers.IO) {
                val connection = URL(uri.toString()).openConnection() as HttpsURLConnection
                try {
                    connection.instanceFollowRedirects = true
                    connection.useCaches = false
                    connection.connectTimeout = 5_000
                    connection.readTimeout = 5_000
                    if (connection.responseCode != 200) null else connection.inputStream.use { BitmapFactory.decodeStream(it) }
                } finally {
                    connection.disconnect()
                }
            }?.also { cardPhotoCache.put(cacheKey, it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}

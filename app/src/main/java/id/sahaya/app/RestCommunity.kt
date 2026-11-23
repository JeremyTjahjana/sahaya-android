package id.sahaya.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

internal const val REST_APPROVALS = 5
internal const val REST_PRICE_LIMIT = 10_000_000L

internal enum class RestFacility(val key: String, val label: String) {
    Shade("shade", "Teduh"), Toilet("toilet", "Toilet"), Parking("parking", "Parkir")
}

internal data class RestPoint(val lat: Double, val lon: Double) {
    val valid get() = lat in -90.0..90.0 && lon in -180.0..180.0
}

internal data class RestPayload(
    val name: String, val category: PlaceCategory, val point: RestPoint,
    val facilities: Set<RestFacility>, val price: PlacePrice?, val note: String,
) {
    val valid get() = name.isNotBlank() && name.length <= 80 && point.valid && note.length <= 240 &&
        (price == null || price.min in 0..REST_PRICE_LIMIT && price.max in price.min..REST_PRICE_LIMIT)

    fun fields(): Map<String, Any?> {
        require(valid)
        return mapOf("name" to name, "category" to category.name, "lat" to point.lat,
            "lon" to point.lon, "facilities" to RestFacility.entries.filter { it in facilities }.map { it.key },
            "priceMin" to price?.min, "priceMax" to price?.max, "note" to note)
    }

    fun place(id: String) = BogorPlace("pilot:$id", name, category, point.lat, point.lon, null)

    companion object {
        fun parse(data: Map<*, *>): RestPayload? {
            val name = data["name"] as? String ?: return null
            val category = PlaceCategory.entries.firstOrNull { it.name == data["category"] } ?: return null
            val lat = (data["lat"] as? Number)?.toDouble() ?: return null
            val lon = (data["lon"] as? Number)?.toDouble() ?: return null
            val facilities = data["facilities"] as? List<*> ?: return null
            val min = data["priceMin"] as? Long
            val max = data["priceMax"] as? Long
            if ((min == null) != (max == null)) return null
            return RestPayload(name, category, RestPoint(lat, lon),
                RestFacility.entries.filter { it.key in facilities }.toSet(),
                if (min != null && max != null) PlacePrice(min, max) else null,
                data["note"] as? String ?: return null).takeIf { it.valid }
        }
    }
}

internal data class RestProposal(
    val id: String, val payload: RestPayload, val author: String, val voters: Set<String>,
) {
    fun canConfirm(uid: String) = author != uid && uid !in voters && voters.size < REST_APPROVALS
}

internal data class PublicRestPlace(val id: String, val payload: RestPayload)

internal class RestCommunity private constructor(app: FirebaseApp, private val webClient: String) {
    val auth: FirebaseAuth = FirebaseAuth.getInstance(app)
    private val db = FirebaseFirestore.getInstance(app).apply {
        firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
    }
    private val proposed get() = db.collection("restProposals")
    private val publicPlaces get() = db.collection("publicRestPlaces")

    suspend fun signIn(context: Context) {
        val activity = requireNotNull(context.findActivity())
        val response = CredentialManager.create(activity).getCredential(activity,
            GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(webClient).build()).build())
        val credential = response.credential as? CustomCredential ?: error("Unexpected credential")
        check(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
    }

    suspend fun signOut(context: Context) {
        auth.signOut()
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    }

    suspend fun submit(id: String, payload: RestPayload) {
        val uid = checkNotNull(auth.currentUser?.uid)
        val ref = proposed.document(id)
        val data = payload.fields()
        db.runTransaction { txn ->
            val snapshot = txn.get(ref)
            check(auth.currentUser?.uid == uid)
            if (snapshot.exists()) {
                val existing = snapshot.proposal()
                check(existing?.author == uid && existing.payload == payload)
            } else txn.set(ref, mapOf("authorUid" to uid, "payload" to data,
                "votes" to emptyMap<String, Boolean>(), "createdAt" to FieldValue.serverTimestamp()))
            Unit
        }.await()
    }

    suspend fun isReviewer(uid: String) = db.collection("pilotDrivers").document(uid)
        .get(Source.SERVER).await().getBoolean("active") == true

    suspend fun pending(): List<RestProposal> {
        var query: Query = proposed.orderBy("createdAt", Query.Direction.DESCENDING).limit(50)
        val results = mutableListOf<RestProposal>()
        repeat(4) {
            val docs = query.get(Source.SERVER).await().documents
            results += docs.mapNotNull { it.proposal() }.filter { it.voters.size < REST_APPROVALS }
            if (docs.size < 50 || results.size >= 50) return results.take(50)
            query = query.startAfter(docs.last())
        }
        return results.take(50)
    }

    suspend fun published(): List<PublicRestPlace> = publicPlaces.limit(50).get(Source.SERVER).await()
        .documents.mapNotNull { doc -> doc.data?.let(RestPayload::parse)?.let { PublicRestPlace(doc.id, it) } }

    suspend fun confirm(id: String): Boolean {
        val uid = checkNotNull(auth.currentUser?.uid)
        val ref = proposed.document(id)
        return db.runTransaction { transaction ->
            val snapshot = transaction.get(ref)
            val proposal = checkNotNull(snapshot.proposal())
            check(auth.currentUser?.uid == uid)
            if (!proposal.canConfirm(uid)) return@runTransaction false
            transaction.update(ref, FieldPath.of("votes", uid), true)
            val fifth = proposal.voters.size == REST_APPROVALS - 1
            if (fifth) transaction.set(publicPlaces.document(id), proposal.payload.fields())
            fifth
        }.await()
    }

    companion object {
        private const val APP_NAME = "sahaya-rest-pilot"
        private var instance: RestCommunity? = null

        fun open(context: Context): RestCommunity? {
            instance?.let { return it }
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
            return RestCommunity(app, web).also { instance = it }
        }
    }
}

private fun DocumentSnapshot.proposal(): RestProposal? {
    val raw = get("payload") as? Map<*, *> ?: return null
    val payload = RestPayload.parse(raw) ?: return null
    val author = getString("authorUid") ?: return null
    val voters = (get("votes") as? Map<*, *>)?.keys?.filterIsInstance<String>()?.toSet() ?: return null
    return RestProposal(id, payload, author, voters)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.takeUnless { it === this }?.findActivity()
    else -> null
}

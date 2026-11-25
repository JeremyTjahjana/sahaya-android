package id.sahaya.app

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.widget.PlaceDetailsFragment
import com.google.android.libraries.places.widget.PlaceDetailsFragment.Content
import com.google.android.libraries.places.widget.PlaceLoadListener
import com.google.android.libraries.places.widget.model.Orientation

internal class GooglePlaceSheet : DialogFragment(R.layout.dialog_google_place) {
    private fun consented() = context?.let {
        it.getSharedPreferences("work", android.content.Context.MODE_PRIVATE).getBoolean("places_consent", false) && it.hasMapLocationPermission()
    } == true
    private val consentListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (!consented()) dismissAllowingStateLoss()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireContext().getSharedPreferences("work", android.content.Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(consentListener)
    }
    override fun onDestroy() {
        context?.getSharedPreferences("work", android.content.Context.MODE_PRIVATE)?.unregisterOnSharedPreferenceChangeListener(consentListener)
        super.onDestroy()
    }
    override fun onResume() {
        super.onResume()
        if (!consented()) dismissAllowingStateLoss()
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (!consented()) { dismissAllowingStateLoss(); return }
        val status = view.findViewById<android.widget.TextView?>(R.id.sahaya_google_detail_status)
        view.findViewById<View?>(R.id.sahaya_google_close)?.setOnClickListener { dismiss() }
        view.findViewById<View?>(R.id.sahaya_google_close_bottom)?.setOnClickListener { dismiss() }
        if (!BuildConfig.PLACES_ENABLED || !requireContext().googleMapsReady() || newPlacesClient(requireContext())==null) {
            status?.text="Detail Google belum diaktifkan. Tutup untuk kembali ke daftar."
            return
        }
        val id = requireArguments().getString(ARG) ?: return dismiss()
        view.findViewById<View?>(R.id.sahaya_google_external)?.setOnClickListener {
            val uri=android.net.Uri.parse("https://www.google.com/maps/search/").buildUpon()
                .appendQueryParameter("api","1").appendQueryParameter("query","Tempat").appendQueryParameter("query_place_id",id).build()
            try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,uri)) } catch (_: android.content.ActivityNotFoundException) { }
        }
        val restored = childFragmentManager.findFragmentByTag(CHILD) as? PlaceDetailsFragment
        val fragment = restored ?: PlaceDetailsFragment.newInstance(
            listOf(Content.MEDIA, Content.PRICE, Content.RATING, Content.REVIEWS, Content.TYPE),
            Orientation.VERTICAL, R.style.SahayaPlacesTheme,
        )
        fragment.setPlaceLoadListener(object : PlaceLoadListener {
            override fun onSuccess(place: Place) { if (consented() && this@GooglePlaceSheet.view === view) status?.visibility = View.GONE }
            override fun onFailure(e: Exception) {
                if (consented() && this@GooglePlaceSheet.view === view) { status?.visibility = View.VISIBLE; status?.text = "Detail Google belum tersedia" }
            }
        })
        if (restored != null) { status?.text="Detail dipulihkan. Jika kosong, tutup lalu ketuk tempat untuk mencoba kembali."; return }
        childFragmentManager.beginTransaction().replace(R.id.sahaya_google_details_container, fragment, CHILD).commitNow()
        view.post { if (consented() && this.view === view && isAdded && fragment.isAdded) fragment.loadWithPlaceId(id) }
    }
    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * .84f).toInt())
            setGravity(Gravity.BOTTOM)
        }
    }
    companion object {
        internal const val ARG = "google_place_id"
        private const val CHILD = "google_place_body"
        private const val SHEET = "google_place_sheet"
        fun showOnce(host: FragmentActivity, placeId: String) {
            val manager = host.supportFragmentManager
            if (placeId.isBlank() || manager.isStateSaved || manager.findFragmentByTag(SHEET) != null) return
            GooglePlaceSheet().apply { arguments = Bundle().apply { putString(ARG, placeId) } }.showNow(manager, SHEET)
        }
    }
}

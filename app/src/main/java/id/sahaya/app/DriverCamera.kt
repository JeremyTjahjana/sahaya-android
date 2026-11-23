package id.sahaya.app

internal fun driverCameraZoom(centered: Boolean, currentZoom: Float, hasRoute: Boolean, gesturing: Boolean): Float? = when {
    hasRoute || gesturing -> null
    centered -> currentZoom
    else -> 16f
}
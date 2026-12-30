package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Reads the device's real current approximate location (area + city) using
 * Android LocationManagerCompat + Geocoder.
 *
 * Returns "" if location permission is not granted or the device GPS/Location
 * toggle is turned OFF — never fabricates or simulates coordinates.
 */
object DeviceLocationHelper {

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isDeviceLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return try {
            LocationManagerCompat.isLocationEnabled(lm)
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentAreaLabel(context: Context): String {
        if (!hasLocationPermission(context) || !isDeviceLocationEnabled(context)) {
            return ""
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return ""

        val location = withContext(Dispatchers.IO) {
            val bestLast = findBestLastKnownLocation(lm)
            val isFresh = bestLast != null &&
                (System.currentTimeMillis() - bestLast.time) < 2 * 60 * 1000L
            if (isFresh) {
                bestLast
            } else {
                requestFreshLocation(context, lm) ?: bestLast
            }
        } ?: return ""

        return withContext(Dispatchers.IO) {
            reverseGeocodeArea(context, location)
        }
    }

    @SuppressLint("MissingPermission")
    private fun findBestLastKnownLocation(lm: LocationManager): Location? {
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (provider in providers) {
            val candidate = try {
                if (lm.isProviderEnabled(provider)) lm.getLastKnownLocation(provider) else null
            } catch (_: Exception) {
                null
            } ?: continue
            if (best == null || candidate.time > best.time) {
                best = candidate
            }
        }
        return best
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocation(context: Context, lm: LocationManager): Location? {
        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return null
        }
        return withTimeoutOrNull(4500L) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                try {
                    LocationManagerCompat.getCurrentLocation(
                        lm,
                        provider,
                        signal,
                        ContextCompat.getMainExecutor(context)
                    ) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private suspend fun reverseGeocodeArea(context: Context, location: Location): String {
        if (!Geocoder.isPresent()) {
            return formatFallbackCoords(location)
        }
        val geocoder = Geocoder(context, Locale.getDefault())
        val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(3500L) {
                suspendCancellableCoroutine { cont ->
                    try {
                        geocoder.getFromLocation(
                            location.latitude,
                            location.longitude,
                            1,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (cont.isActive) cont.resume(addresses.firstOrNull())
                                }

                                override fun onError(errorMessage: String?) {
                                    if (cont.isActive) cont.resume(null)
                                }
                            }
                        )
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        } else {
            try {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()
            } catch (_: Exception) {
                null
            }
        }

        return formatAddressLabel(address) ?: formatFallbackCoords(location)
    }

    private fun formatAddressLabel(addr: Address?): String? {
        if (addr == null) return null
        val area = addr.subLocality?.takeIf { it.isNotBlank() }
            ?: addr.thoroughfare?.takeIf { it.isNotBlank() }
            ?: addr.featureName?.takeIf { it.isNotBlank() && !it.all { c -> c.isDigit() } }
        val city = addr.locality?.takeIf { it.isNotBlank() }
            ?: addr.subAdminArea?.takeIf { it.isNotBlank() }
            ?: addr.adminArea?.takeIf { it.isNotBlank() }

        val parts = listOfNotNull(area, city).distinct()
        val combined = parts.joinToString(", ").take(80)
        return combined.takeIf { it.isNotBlank() }
    }

    private fun formatFallbackCoords(location: Location): String {
        return String.format(
            Locale.getDefault(),
            "%.2f°, %.2f°",
            location.latitude,
            location.longitude
        )
    }
}

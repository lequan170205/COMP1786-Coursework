package com.expensetracker.admin.util

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.os.Build
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Holds the result of a successful location lookup.
 */
data class LocationData(
    val latitude: Double,
    val longitude: Double,
    /** Human-readable address, resolved via reverse geocoding. May be null. */
    val address: String?,
)

/**
 * Hilt-injectable utility that wraps FusedLocationProviderClient and Geocoder.
 * All blocking operations run on Dispatchers.IO.
 */
@Singleton
class LocationManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    private val geocoder: Geocoder by lazy { Geocoder(context) }

    /**
     * Attempts to get the last known location and reverse-geocode it to a human-readable address.
     *
     * @return Result.success(LocationData) or Result.failure(exception)
     * Callers must already hold fine/coarse location permission.
     */
    @SuppressLint("MissingPermission")
    suspend fun getLastKnownLocation(): Result<LocationData> = withContext(Dispatchers.IO) {
        try {
            // Use getCurrentLocation with CancellationToken for a fresh location if available,
            // falling back to getLastLocation
            val location = getCurrentOrLastLocation()
                ?: return@withContext Result.failure(
                    Exception("Unable to determine location. Please ensure GPS is enabled."),
                )

            val address = resolveAddress(location.latitude, location.longitude)

            Result.success(
                LocationData(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    address = address,
                ),
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun getCurrentOrLastLocation(): android.location.Location? {
        // Try getCurrentLocation first — more accurate, may return null
        val cancellationToken = CancellationTokenSource()
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancellationToken.cancel() }
            fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                cancellationToken.token,
            ).addOnSuccessListener { location ->
                continuation.resume(location)
            }.addOnFailureListener {
                // Fallback to last known
                fusedLocationClient.lastLocation.addOnSuccessListener { last ->
                    continuation.resume(last)
                }.addOnFailureListener {
                    continuation.resume(null)
                }
            }
        }
    }

    /**
     * Reverse geocodes lat/lng to a human-readable address string.
     * Returns null if Geocoder fails or returns no results.
     */
    @Suppress("DEPRECATION")
    private suspend fun resolveAddress(lat: Double, lng: Double): String? =
        withContext(Dispatchers.IO) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // Use async version for Android 13+
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(lat, lng, 1) { results ->
                            cont.resume(results.firstOrNull()?.let { formatAddress(it) })
                        }
                    }
                } else {
                    // Use blocking version for older Android
                    val results = geocoder.getFromLocation(lat, lng, 1)
                    results?.firstOrNull()?.let { formatAddress(it) }
                }
            } catch (_: Exception) {
                null
            }
        }

    private fun formatAddress(address: android.location.Address): String? {
        return buildString {
            address.thoroughfare?.let { append(it) }
            address.locality?.let {
                if (isNotEmpty()) append(", ")
                append(it)
            }
            address.adminArea?.let {
                if (isNotEmpty()) append(", ")
                append(it)
            }
            address.countryName?.let {
                if (isNotEmpty()) append(", ")
                append(it)
            }
        }.takeIf { it.isNotEmpty() }
    }
}

package com.example.hardware

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.domain.GeoPoint
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class GpsReading(
    val point: GeoPoint,
    val accuracyMeters: Float,
    val speedMetersPerSec: Float,
    val bearingDeg: Float,
    val hasBearing: Boolean,
    val timestampMs: Long
)

class LocationTracker(private val context: Context) {

    private val appContext = context.applicationContext
    private val client = LocationServices.getFusedLocationProviderClient(appContext)
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isSystemLocationEnabled(): Boolean {
        val lm = locationManager ?: return false
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(intervalMs: Long = 1500L): Flow<GpsReading> = callbackFlow {
        if (!hasLocationPermission()) {
            close()
            return@callbackFlow
        }

        var lastEmittedLocation: Location? = null

        fun emitIfUseful(loc: Location?) {
            if (loc == null) return
            val prev = lastEmittedLocation
            if (prev != null) {
                val ageDiffMs = loc.time - prev.time
                val prevAcc = if (prev.hasAccuracy()) prev.accuracy else 999f
                val newAcc = if (loc.hasAccuracy()) loc.accuracy else 999f
                // Si une position plus précise vient tout juste d'être émise (< 4s), ignore un rebond réseau beaucoup moins précis
                if (ageDiffMs < 4000L && newAcc > prevAcc * 2.5f && newAcc > 45f) {
                    return
                }
            }
            lastEmittedLocation = loc
            trySend(loc.toGpsReading())
        }

        // Seed rapidement avec la meilleure dernière position connue (Fused + LocationManager)
        runCatching {
            client.lastLocation.addOnSuccessListener { loc -> emitIfUseful(loc) }
        }
        val lm = locationManager
        if (lm != null) {
            val bestLast = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            ).mapNotNull { provider ->
                runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            }.maxByOrNull { it.time }
            emitIfUseful(bestLast)
        }

        // 1. FusedLocationProvider configuré pour accepter immédiatement même les positions peu précises
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis((intervalMs / 2L).coerceAtLeast(500L))
            .setMinUpdateDistanceMeters(0f)
            .setWaitForAccurateLocation(false)
            .build()

        val fusedCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                emitIfUseful(result.lastLocation)
            }
        }
        runCatching {
            client.requestLocationUpdates(request, fusedCallback, Looper.getMainLooper())
        }

        // 2. Fallback natif LocationManager (GPS + Réseau) pour rester jouable avec une puce GPS de mauvaise qualité
        val legacyListeners = mutableListOf<LocationListener>()
        if (lm != null) {
            val providers = buildList {
                if (runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.GPS_PROVIDER)
                }
                if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.NETWORK_PROVIDER)
                }
            }
            providers.forEach { provider ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        emitIfUseful(location)
                    }

                    @Deprecated("Deprecated in Android API")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                val registered = runCatching {
                    lm.requestLocationUpdates(provider, intervalMs, 0f, listener, Looper.getMainLooper())
                    true
                }.getOrDefault(false)
                if (registered) {
                    legacyListeners += listener
                }
            }
        }

        awaitClose {
            runCatching { client.removeLocationUpdates(fusedCallback) }
            if (lm != null) {
                legacyListeners.forEach { listener ->
                    runCatching { lm.removeUpdates(listener) }
                }
            }
        }
    }

    private fun Location.toGpsReading(): GpsReading {
        val acc = if (hasAccuracy() && accuracy > 0f) accuracy else 50f
        return GpsReading(
            point = GeoPoint(latitude, longitude),
            accuracyMeters = acc,
            speedMetersPerSec = if (hasSpeed()) speed else 0f,
            bearingDeg = if (hasBearing()) bearing else 0f,
            hasBearing = hasBearing(),
            timestampMs = if (time > 0L) time else System.currentTimeMillis()
        )
    }
}

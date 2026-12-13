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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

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
    fun observeLocationUpdates(
        intervalMs: Long = 1500L,
        highAccuracy: Boolean = true
    ): Flow<GpsReading> = callbackFlow {
        if (!hasLocationPermission()) {
            close()
            return@callbackFlow
        }

        var lastEmittedLocation: Location? = null
        var receivedFusedFix = false
        val legacyListeners = mutableListOf<LocationListener>()
        val lm = locationManager

        fun stopLegacyListeners() {
            if (lm != null && legacyListeners.isNotEmpty()) {
                legacyListeners.forEach { listener ->
                    runCatching { lm.removeUpdates(listener) }
                }
                legacyListeners.clear()
            }
        }

        fun emitIfUseful(loc: Location?, fromFused: Boolean = false) {
            if (loc == null) return
            if (!loc.latitude.isFinite() || !loc.longitude.isFinite()) return
            if (loc.latitude == 0.0 && loc.longitude == 0.0) return
            if (loc.latitude !in -90.0..90.0 || loc.longitude !in -180.0..180.0) return

            if (fromFused) {
                receivedFusedFix = true
                // Dès que Fused répond normalement, on libère les listeners LocationManager de secours pour économiser la batterie
                stopLegacyListeners()
            }

            val prev = lastEmittedLocation
            if (prev != null) {
                val ageDiffMs = loc.time - prev.time
                val prevAcc = if (prev.hasAccuracy()) prev.accuracy else 999f
                val newAcc = if (loc.hasAccuracy()) loc.accuracy else 999f
                // Ignore un rebond réseau beaucoup moins précis juste après un fix GPS net
                if (ageDiffMs < 4000L && newAcc > prevAcc * 2.5f && newAcc > 45f) {
                    return
                }
            }
            lastEmittedLocation = loc
            trySend(loc.toGpsReading())
        }

        fun attachLegacyFallback() {
            if (lm == null || legacyListeners.isNotEmpty()) return
            val providers = buildList {
                if (highAccuracy && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.GPS_PROVIDER)
                }
                if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.NETWORK_PROVIDER)
                }
            }
            providers.forEach { provider ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        emitIfUseful(location, fromFused = false)
                    }

                    @Deprecated("Deprecated in Android API")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                val registered = runCatching {
                    lm.requestLocationUpdates(provider, intervalMs, if (highAccuracy) 1f else 5f, listener, Looper.getMainLooper())
                    true
                }.getOrDefault(false)
                if (registered) {
                    legacyListeners += listener
                }
            }
        }

        // Seed rapide avec la meilleure dernière position connue
        runCatching {
            client.lastLocation.addOnSuccessListener { loc -> emitIfUseful(loc, fromFused = false) }
        }
        if (lm != null) {
            val bestLast = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            ).mapNotNull { provider ->
                runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            }.maxByOrNull { it.time }
            emitIfUseful(bestLast, fromFused = false)
        }

        // 1. Source principale unique : FusedLocationProvider (économise la batterie vs 3 providers simultanés)
        val priority = if (highAccuracy) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        val request = LocationRequest.Builder(priority, intervalMs)
            .setMinUpdateIntervalMillis((intervalMs / 2L).coerceAtLeast(800L))
            .setMinUpdateDistanceMeters(if (highAccuracy) 1f else 5f)
            .setWaitForAccurateLocation(false)
            .build()

        val fusedCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                emitIfUseful(result.lastLocation, fromFused = true)
            }
        }
        val fusedRegistered = runCatching {
            client.requestLocationUpdates(request, fusedCallback, Looper.getMainLooper())
            true
        }.getOrDefault(false)

        // 2. Fallback LocationManager uniquement si Fused échoue ou ne renvoie aucun fix sous 6s
        val fallbackWatcherJob = launch {
            if (!fusedRegistered) {
                attachLegacyFallback()
            } else {
                delay(6_000L)
                if (!receivedFusedFix) {
                    attachLegacyFallback()
                }
            }
        }

        awaitClose {
            fallbackWatcherJob.cancel()
            runCatching { client.removeLocationUpdates(fusedCallback) }
            stopLegacyListeners()
        }
    }

    private fun Location.toGpsReading(): GpsReading {
        val acc = if (hasAccuracy() && accuracy > 0f && accuracy.isFinite()) accuracy else 50f
        return GpsReading(
            point = GeoPoint(latitude, longitude),
            accuracyMeters = acc,
            speedMetersPerSec = if (hasSpeed() && speed.isFinite()) speed else 0f,
            bearingDeg = if (hasBearing() && bearing.isFinite()) bearing else 0f,
            hasBearing = hasBearing(),
            timestampMs = if (time > 0L) time else System.currentTimeMillis()
        )
    }
}

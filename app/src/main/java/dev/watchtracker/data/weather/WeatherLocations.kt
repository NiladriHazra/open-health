package dev.watchtracker.data.weather

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Forward city lookup only. Do not request a device position, reverse-geocode, or retain street addresses. */
internal suspend fun searchWeatherCities(context: Context, query: String): List<WeatherPlace> {
    val term = query.trim()
    if (term.length !in 2..96 || term.none(Char::isLetter) || term.any(Char::isISOControl)) return emptyList()
    if (!Geocoder.isPresent()) throw WeatherException(WeatherFailure.SEARCH)
    val geocoder = Geocoder(context, Locale.getDefault())
    return withTimeoutOrNull(15_000L) {
        if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine<List<WeatherPlace>> { continuation ->
                geocoder.getFromLocationName(term, 5, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (continuation.isActive) continuation.resume(cities(addresses))
                    }
                    override fun onError(errorMessage: String?) {
                        if (continuation.isActive) continuation.resumeWithException(WeatherException(WeatherFailure.SEARCH))
                    }
                })
            }
        } else {
            @Suppress("DEPRECATION")
            runInterruptible(Dispatchers.IO) { cities(geocoder.getFromLocationName(term, 5).orEmpty()) }
        }
    } ?: throw WeatherException(WeatherFailure.SEARCH)
}

private fun cities(addresses: List<Address>): List<WeatherPlace> = addresses.mapNotNull { address ->
    if (!address.hasLatitude() || !address.hasLongitude()) return@mapNotNull null
    val city = address.locality ?: address.subAdminArea ?: address.adminArea ?: return@mapNotNull null
    val label = listOfNotNull(city, address.adminArea, address.countryName)
        .map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(", ")
    runCatching { WeatherPlace(label, address.latitude, address.longitude) }.getOrNull()
}.distinct().take(5)

/** Only a user-invoked foreground action may call this. The UI owns the coarse permission request. */
internal suspend fun currentWeatherPlace(context: Context): WeatherPlace {
    if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
        throw WeatherException(WeatherFailure.PERMISSION)
    }
    val manager = context.getSystemService(LocationManager::class.java) ?: throw WeatherException(WeatherFailure.LOCATION)
    if (!manager.isLocationEnabled) throw WeatherException(WeatherFailure.LOCATION)
    val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .firstOrNull { manager.hasProvider(it) && manager.isProviderEnabled(it) }
        ?: throw WeatherException(WeatherFailure.LOCATION)
    val place = withTimeoutOrNull(18_000L) {
        suspendCancellableCoroutine<WeatherPlace?> { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            manager.getCurrentLocation(provider, signal, context.mainExecutor) { fix ->
                if (continuation.isActive) continuation.resume(fix?.let {
                    runCatching { WeatherPlace("Saved area", it.latitude, it.longitude) }.getOrNull()
                })
            }
        }
    }
    return place ?: throw WeatherException(WeatherFailure.LOCATION)
}

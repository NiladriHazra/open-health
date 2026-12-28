package dev.watchtracker.ui.connectors

import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.watchtracker.R
import dev.watchtracker.data.connectors.CatalogApp
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bundled brand icons, by catalogue id and by Android package. */
internal object BrandLogos {
    private val byId = mapOf(
        "strava" to R.drawable.logo_strava,
        "whoop" to R.drawable.logo_whoop,
        "garmin" to R.drawable.logo_garmin,
        "polar" to R.drawable.logo_polar,
        "peloton" to R.drawable.logo_peloton,
        "nike_run_club" to R.drawable.logo_nike_run_club,
        "suunto" to R.drawable.logo_suunto,
        "zepp" to R.drawable.logo_zepp,
        "mi_fitness" to R.drawable.logo_mi_fitness,
        "alltrails" to R.drawable.logo_alltrails,
        "alltrails_mcp" to R.drawable.logo_alltrails,
        "withings" to R.drawable.logo_withings,
        "omron" to R.drawable.logo_omron,
        "myfitnesspal" to R.drawable.logo_myfitnesspal,
        "cronometer" to R.drawable.logo_cronometer,
        "loseit" to R.drawable.logo_loseit,
        "oura" to R.drawable.logo_oura,
        "ultrahuman" to R.drawable.logo_ultrahuman,
        "sleep_as_android" to R.drawable.logo_sleep_as_android,
        "sleep_cycle" to R.drawable.logo_sleep_cycle,
        "exist" to R.drawable.logo_exist,
        "dexcom" to R.drawable.cgm_sensor_g7,
        "google_health" to R.drawable.connector_workouts,
        "mindbody" to R.drawable.logo_mindbody,
        "fitbit" to R.drawable.logo_fitbit,
    )

    private val byPackage = mapOf(
        "com.sec.android.app.shealth" to R.drawable.logo_samsung_health,
        "com.samsung.android.app.watchmanager" to R.drawable.logo_galaxy_wearable,
        "com.google.android.apps.healthdata" to R.drawable.logo_health_connect,
        "com.google.android.healthconnect.controller" to R.drawable.logo_health_connect,
        "com.google.android.apps.fitness" to R.drawable.logo_google_fit,
        "com.fitbit.FitbitMobile" to R.drawable.logo_fitbit,
        "com.mindbodyonline.connect" to R.drawable.logo_mindbody,
    )

    fun forId(id: String): Int? = byId[id]

    fun forPackage(pkg: String): Int? = byPackage[pkg]
        ?: dev.watchtracker.data.connectors.ServiceCatalog.KNOWN.firstOrNull { it.pkg == pkg }?.let { byId[it.id] }

    /** Data the phone recorded itself (Android writes it under a per-device package), or the system. */
    fun isPhone(pkg: String): Boolean = pkg == "android" || pkg.startsWith("com.android.healthconnect.phone")
}

private fun logoShape(size: Dp) = RoundedCornerShape(size * 0.26f)

/** A brand icon as a rounded square with a hairline edge, like an app icon. */
@Composable
internal fun BrandLogo(res: Int, name: String, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val shape = logoShape(size)
    Image(
        painterResource(res),
        name,
        modifier.size(size).clip(shape).hairline(shape, strength = 0.6f),
        contentScale = ContentScale.Crop,
    )
}

/** Logo for a catalogue tile: the bundled icon when we have one, otherwise the online one. */
@Composable
internal fun AppLogo(app: CatalogApp, size: Dp = 40.dp) {
    val res = BrandLogos.forId(app.id) ?: app.pkg?.let(BrandLogos::forPackage)
    if (res != null) BrandLogo(res, app.name, size) else RemoteLogo(app.logoUrl, app.name, size)
}

/**
 * Logo for any app on the phone: bundled icon first, a phone mark for data the phone recorded,
 * then the installed app's own icon, then a neutral app mark.
 */
@Composable
internal fun PackageLogo(pkg: String, name: String, size: Dp = 28.dp) {
    BrandLogos.forPackage(pkg)?.let { return BrandLogo(it, name, size) }
    if (BrandLogos.isPhone(pkg)) return MarkLogo(Icons.Outlined.PhoneAndroid, name, size)
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
    }
    val shape = logoShape(size)
    val image = icon
    if (image != null) {
        Image(image, name, Modifier.size(size).clip(shape).hairline(shape, strength = 0.6f))
    } else {
        MarkLogo(Icons.Outlined.Apps, name, size)
    }
}

/** A plain icon in the logo shape, for sources without a brand mark. */
@Composable
internal fun MarkLogo(icon: ImageVector, name: String, size: Dp) {
    val shape = logoShape(size)
    Box(Modifier.size(size).clip(shape).background(Palette.surfaceHigh).hairline(shape, strength = 0.6f), contentAlignment = Alignment.Center) {
        Icon(icon, name, tint = Palette.textSecondary, modifier = Modifier.size(size * 0.58f))
    }
}

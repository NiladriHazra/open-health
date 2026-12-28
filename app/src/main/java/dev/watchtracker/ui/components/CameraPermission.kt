package dev.watchtracker.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** Only an outstanding user request can turn a permission result into a camera launch. */
internal class CameraPermission {
    enum class Action { Capture, Request, Denied, Ignore }
    private var waiting = false

    fun tap(granted: Boolean): Action = when {
        waiting -> Action.Ignore
        granted -> Action.Capture
        else -> Action.Request.also { waiting = true }
    }

    fun result(granted: Boolean, stillGranted: Boolean): Action {
        if (!waiting) return Action.Ignore
        waiting = false
        return if (granted && stillGranted) Action.Capture else Action.Denied
    }
}

/** ACTION_IMAGE_CAPTURE also requires the runtime grant when CAMERA is in the manifest. */
@Composable
internal fun rememberCameraAction(
    enabled: Boolean = true,
    owner: Any? = null,
    onDenied: (String) -> Unit,
    capture: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    // A restored screen or a different draft needs a fresh tap, even if an old result arrives.
    val access = remember(owner, enabled) { CameraPermission() }
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    fun finish(allowed: Boolean) {
        when (access.result(allowed, granted())) {
            CameraPermission.Action.Capture -> capture()
            CameraPermission.Action.Denied -> onDenied("Camera access is off. Choose a photo or allow camera access in Android settings.")
            else -> Unit
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), ::finish)
    return {
        if (enabled) when (access.tap(granted())) {
            CameraPermission.Action.Capture -> capture()
            CameraPermission.Action.Request -> try {
                permission.launch(Manifest.permission.CAMERA)
            } catch (_: RuntimeException) {
                finish(false)
            }
            else -> Unit
        }
    }
}

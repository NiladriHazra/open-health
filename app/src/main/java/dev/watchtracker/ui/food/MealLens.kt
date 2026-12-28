package dev.watchtracker.ui.food

import android.content.Context
import android.util.Size
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.core.view.doOnAttach
import androidx.core.view.doOnLayout
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import dev.watchtracker.ui.screens.CoachDraft
import dev.watchtracker.ui.screens.CoachFileSession
import java.io.OutputStream

/** Only show useful zoom ranges actually exposed by this lens. Some devices start at 1x. */
internal fun mealZoomStops(min: Float, max: Float): List<Float> {
    if (!min.isFinite() || !max.isFinite() || min <= 0f || max < min) return emptyList()
    return buildList {
        if (min <= .9f) add(min)
        if (1f in min..max) add(1f)
        if (2f in min..max) add(2f)
    }.takeIf { it.size > 1 }.orEmpty()
}

/** A single foreground meal camera. No video, image analysis, MediaStore writes or shared
 * provider shutdown. The owner detaches only the two use cases this screen bound. */
@Stable
internal class MealLens(
    private val app: Context, private val owner: LifecycleOwner,
    private val session: CoachFileSession, private val draft: CoachDraft, private val replacing: Int?,
) {
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var still: ImageCapture? = null
    private var camera: Camera? = null
    private var view: PreviewView? = null
    private var pending: OutputStream? = null
    private var disposed = false
    var streaming by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var unavailable by mutableStateOf(false)
        private set
    var issue by mutableStateOf<String?>(null)
        private set
    var flashAvailable by mutableStateOf(false)
        private set
    var flash by mutableStateOf(false)
        private set
    var stops by mutableStateOf(emptyList<Float>())
        private set
    var zoom by mutableFloatStateOf(1f)
        private set

    private val streamObserver = Observer<PreviewView.StreamState> {
        streaming = it == PreviewView.StreamState.STREAMING
    }
    private val zoomObserver = Observer<ZoomState> { value ->
        stops = mealZoomStops(value.minZoomRatio, value.maxZoomRatio)
        zoom = value.zoomRatio
    }
    private val cameraObserver = Observer<CameraState> { state ->
        if (state.error != null) unavailable = true
    }

    fun attach(target: PreviewView) {
        view = target
        target.previewStreamState.observe(owner, streamObserver)
        val future = runCatching { ProcessCameraProvider.getInstance(app) }.getOrElse {
            unavailable = true
            return
        }
        future.addListener({
            if (disposed) return@addListener
            target.doOnAttach {
                target.doOnLayout {
                    if (!disposed) runCatching { bind(target, future.get()) }.onFailure { unavailable = true }
                }
            }
        }, app.mainExecutor)
    }

    private fun bind(target: PreviewView, source: ProcessCameraProvider) {
        val selector = listOf(CameraSelector.DEFAULT_BACK_CAMERA, CameraSelector.DEFAULT_FRONT_CAMERA)
            .firstOrNull { source.hasCamera(it) } ?: run { unavailable = true; return }
        val rotation = target.display?.rotation ?: Surface.ROTATION_0
        val live = Preview.Builder().setTargetRotation(rotation).build()
        val resolution = ResolutionSelector.Builder().setResolutionStrategy(
            ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
        ).build()
        val shot = ImageCapture.Builder().setTargetRotation(rotation)
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(resolution).build()
        live.setSurfaceProvider(target.surfaceProvider)
        val group = UseCaseGroup.Builder().addUseCase(live).addUseCase(shot)
            .setViewPort(requireNotNull(target.viewPort)).build()
        provider = source
        preview = live
        still = shot
        val bound = source.bindToLifecycle(owner, selector, group)
        camera = bound
        flashAvailable = bound.cameraInfo.hasFlashUnit()
        bound.cameraInfo.zoomState.observe(owner, zoomObserver)
        bound.cameraInfo.cameraState.observe(owner, cameraObserver)
    }

    fun zoomTo(ratio: Float) {
        if (busy || !streaming || ratio !in stops) return
        val bound = camera ?: return
        val result = bound.cameraControl.setZoomRatio(ratio)
        result.addListener({
            if (!disposed && runCatching { result.get() }.isFailure) issue = "Couldn’t change zoom."
        }, app.mainExecutor)
    }

    fun toggleFlash() {
        if (!flashAvailable || busy || !streaming) return
        val shot = still ?: return
        shot.flashMode = if (flash) ImageCapture.FLASH_MODE_OFF else ImageCapture.FLASH_MODE_ON
        flash = !flash
    }

    /** Called only by the shutter. CameraX writes directly into the session's private JPEG.
     * Ownership checks keep delayed callbacks out of a replacement draft after dismissal. */
    fun capture(onSaved: () -> Unit) {
        val shot = still ?: return
        if (disposed || !streaming || unavailable || busy || draft.loading) return
        busy = true
        issue = null
        session.begin(draft)
        try {
            val uri = session.cameraUri(app)
            val stream = requireNotNull(app.contentResolver.openOutputStream(uri, "w"))
            pending = stream
            val output = ImageCapture.OutputFileOptions.Builder(stream).build()
            shot.takePicture(output, app.mainExecutor, object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    if (stream === pending) finish(true, onSaved)
                }

                override fun onError(exception: ImageCaptureException) {
                    if (stream === pending) finish(false, onSaved)
                }
            })
        } catch (_: Exception) {
            finish(false, onSaved)
        }
    }

    private fun finish(saved: Boolean, onSaved: () -> Unit) {
        val closed = runCatching { pending?.close() }.isSuccess
        pending = null
        busy = false
        val ok = saved && closed && !disposed
        session.cameraResult(app, ok, replacing)
        if (ok) onSaved() else if (!disposed) issue = "Couldn’t take that photo. Try again."
    }

    fun close() {
        if (disposed) return
        disposed = true
        view?.previewStreamState?.removeObserver(streamObserver)
        camera?.cameraInfo?.zoomState?.removeObserver(zoomObserver)
        camera?.cameraInfo?.cameraState?.removeObserver(cameraObserver)
        if (busy) finish(false) {}
        provider?.unbind(*listOfNotNull(preview, still).toTypedArray())
        view = null
        provider = null
        camera = null
        still = null
        preview = null
    }
}

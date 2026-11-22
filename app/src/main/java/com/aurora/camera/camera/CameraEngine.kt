package com.aurora.camera.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.aurora.camera.capabilities.CameraCapability
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.io.File
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

sealed interface CameraStatus { data object Idle : CameraStatus; data object Opening : CameraStatus; data object Ready : CameraStatus; data object Capturing : CameraStatus; data class Error(val message: String) : CameraStatus }
sealed interface CameraEvent { data class PhotoSaved(val uri: Uri) : CameraEvent; data class Focused(val success: Boolean) : CameraEvent; data class Failed(val message: String) : CameraEvent }

/** Owns Camera2 resources. Start it only while the host is visible and permitted. */
class CameraEngine(private val context: Context) {
    private val manager = context.getSystemService(CameraManager::class.java)
    private var workerThread: HandlerThread? = null; private var worker: Handler? = null
    private var device: CameraDevice? = null; private var session: CameraCaptureSession? = null; private var reader: ImageReader? = null
    private var previewSurface: Surface? = null; private var cameraId: String? = null; private var capability: CameraCapability? = null
    private var torch = false; private var zoomRatio = 1f; private var displayRotation = 0; private var opening = false; private var generation = 0L
    private val _status = MutableStateFlow<CameraStatus>(CameraStatus.Idle); val status: StateFlow<CameraStatus> = _status
    private val _events = MutableSharedFlow<CameraEvent>(extraBufferCapacity = 4); val events: SharedFlow<CameraEvent> = _events
    private val _zoom = MutableStateFlow(1f); val zoom: StateFlow<Float> = _zoom
    private val _activeCamera = MutableStateFlow<CameraCapability?>(null); val activeCamera: StateFlow<CameraCapability?> = _activeCamera

    @SuppressLint("MissingPermission") fun start(view: SurfaceView, selected: CameraCapability, rotation: Int) {
        if (cameraId == selected.id && _status.value is CameraStatus.Ready) return
        stopResources(keepThread = true); val requestGeneration = ++generation; ensureWorker(); cameraId = selected.id; capability = selected; _activeCamera.value = selected
        displayRotation = rotation; zoomRatio = 1f; _zoom.value = zoomRatio; torch = false; _status.value = CameraStatus.Opening
        val holder = view.holder
        if (holder.surface.isValid) openAfterSurface(holder, requestGeneration) else holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) { holder.removeCallback(this); openAfterSurface(holder, requestGeneration) }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) { if (requestGeneration == generation) stop() }
        })
    }

    @SuppressLint("MissingPermission") private fun openAfterSurface(holder: SurfaceHolder, requestGeneration: Long) {
        val id = cameraId ?: return
        if (requestGeneration != generation || opening || _status.value !is CameraStatus.Opening || !holder.surface.isValid) return
        opening = true; previewSurface = holder.surface
        val caps = capability ?: return fail("Camera capability data is unavailable")
        val jpegSize = chooseJpegSize(caps.jpegSizes) ?: return fail("This camera has no supported JPEG output")
        reader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 2).also { imageReader -> imageReader.setOnImageAvailableListener({ source ->
            source.acquireNextImage()?.use { image ->
                try { val bytes = ByteArray(image.planes[0].buffer.remaining()); image.planes[0].buffer.get(bytes)
                    saveJpeg(bytes)?.let { _events.tryEmit(CameraEvent.PhotoSaved(it)) } ?: _events.tryEmit(CameraEvent.Failed("Unable to save photograph"))
                } catch (error: Exception) { _events.tryEmit(CameraEvent.Failed("Photo save failed: ${error.message ?: "unknown error"}")) }
                finally { if (_status.value is CameraStatus.Capturing) _status.value = CameraStatus.Ready }
            }
        }, worker) }
        try { manager.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) { opening = false; if (requestGeneration != generation || !holder.surface.isValid) { camera.close(); return }; device = camera; createSession(requestGeneration) }
            override fun onDisconnected(camera: CameraDevice) { opening = false; camera.close(); fail("Camera disconnected") }
            override fun onError(camera: CameraDevice, error: Int) { opening = false; camera.close(); fail("Camera error $error") }
        }, worker) } catch (error: Exception) { opening = false; fail("Unable to open camera: ${error.message}") }
    }

    private fun createSession(requestGeneration: Long) { val camera = device ?: return; val preview = previewSurface ?: return fail("Preview surface unavailable"); val image = reader?.surface ?: return fail("Image output unavailable")
        try { camera.createCaptureSession(listOf(preview, image), object : CameraCaptureSession.StateCallback() { override fun onConfigured(configured: CameraCaptureSession) { if (requestGeneration != generation) { configured.close(); return }; session = configured; repeatPreview() }; override fun onConfigureFailed(configured: CameraCaptureSession) { fail("Camera session configuration failed") } }, worker) }
        catch (error: Exception) { fail("Camera session setup failed: ${error.message ?: "unsupported camera configuration"}") }
    }
    private fun requestBuilder(template: Int): CaptureRequest.Builder? { val camera = device ?: return null; return try { camera.createCaptureRequest(template).apply { previewSurface?.let(::addTarget); set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE); set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON); set(CaptureRequest.FLASH_MODE, if (torch) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF); applyZoom(this) } } catch (error: Exception) { fail("This camera does not support preview: ${error.message ?: "unknown error"}"); null } }
    private fun repeatPreview() { val request = requestBuilder(CameraDevice.TEMPLATE_PREVIEW)?.build() ?: return; try { session?.setRepeatingRequest(request, null, worker); _status.value = CameraStatus.Ready } catch (error: Exception) { fail("Preview failed: ${error.message}") } }
    fun capture() { if (_status.value !is CameraStatus.Ready) return; val builder = requestBuilder(CameraDevice.TEMPLATE_STILL_CAPTURE) ?: return; val image = reader?.surface ?: return; builder.addTarget(image); builder.set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation()); _status.value = CameraStatus.Capturing; try { session?.capture(builder.build(), null, worker) } catch (error: Exception) { _status.value = CameraStatus.Ready; fail("Capture failed: ${error.message}") } }

    fun focusAt(normalizedX: Float, normalizedY: Float) { val caps = capability ?: return; val active = caps.activeArray ?: return
        if (!caps.supportsTapFocus || _status.value !is CameraStatus.Ready) return
        val box = max(64, min(active.width(), active.height()) / 12); val centerX = (active.left + active.width() * normalizedX.coerceIn(0f, 1f)).toInt(); val centerY = (active.top + active.height() * normalizedY.coerceIn(0f, 1f)).toInt()
        val rect = Rect((centerX - box).coerceIn(active.left, active.right - 1), (centerY - box).coerceIn(active.top, active.bottom - 1), (centerX + box).coerceIn(active.left + 1, active.right), (centerY + box).coerceIn(active.top + 1, active.bottom)); val meter = MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX)
        val builder = requestBuilder(CameraDevice.TEMPLATE_PREVIEW) ?: return; if (caps.supportsAfRegions) builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(meter)); if (caps.supportsAeRegions) builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(meter)); builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO); builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
        try { session?.capture(builder.build(), object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                when (result.get(CaptureResult.CONTROL_AF_STATE)) {
                    CaptureResult.CONTROL_AF_STATE_ACTIVE_SCAN -> Unit
                    CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED, CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED -> { _events.tryEmit(CameraEvent.Focused(true)); repeatPreview() }
                    CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED, CaptureResult.CONTROL_AF_STATE_PASSIVE_UNFOCUSED, CaptureResult.CONTROL_AF_STATE_INACTIVE -> { _events.tryEmit(CameraEvent.Focused(false)); repeatPreview() }
                    else -> Unit
                }
            }
        }, worker) } catch (error: Exception) { _events.tryEmit(CameraEvent.Failed("Focus failed")) }
    }
    fun setZoom(requested: Float) { val caps = capability ?: return; if (!caps.supportsZoom) return; val range: Range<Float>? = if (Build.VERSION.SDK_INT >= 30) manager.getCameraCharacteristics(caps.id).get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) else null; zoomRatio = requested.coerceIn(range?.lower ?: 1f, range?.upper ?: caps.maxDigitalZoom.coerceAtLeast(1f)); _zoom.value = zoomRatio; repeatPreview() }
    fun toggleTorch() { if (capability?.flashAvailable == true) { torch = !torch; repeatPreview() } }
    private fun applyZoom(builder: CaptureRequest.Builder) { val caps = capability ?: return; if (Build.VERSION.SDK_INT >= 30 && caps.supportsZoomRatio) { builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoomRatio); return }; val active = caps.activeArray ?: return; if (zoomRatio <= 1f) { builder.set(CaptureRequest.SCALER_CROP_REGION, active); return }; val width = (active.width() / zoomRatio).toInt(); val height = (active.height() / zoomRatio).toInt(); builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(active.centerX() - width / 2, active.centerY() - height / 2, active.centerX() + width / 2, active.centerY() + height / 2)) }
    private fun jpegOrientation(): Int { val camera = capability ?: return 0; val deviceDegrees = when (displayRotation) { 1 -> 90; 2 -> 180; 3 -> 270; else -> 0 }; return if (camera.facing == "Front") (camera.sensorOrientation - deviceDegrees + 360) % 360 else (camera.sensorOrientation + deviceDegrees) % 360 }
    private fun chooseJpegSize(sizes: List<Size>): Size? = sizes.filter { it.width > 0 && it.height > 0 }.maxByOrNull { it.width.toLong() * it.height }
    private fun saveJpeg(bytes: ByteArray): Uri? { val name = "AURORA_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"; val values = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Aurora"); put(MediaStore.Images.Media.IS_PENDING, 1) } else { val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Aurora").apply { mkdirs() }; put(MediaStore.Images.Media.DATA, File(directory, name).absolutePath) } }; val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null; return try { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("Output stream unavailable"); if (Build.VERSION.SDK_INT >= 29) context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null); uri } catch (error: Exception) { context.contentResolver.delete(uri, null, null); null } }
    private fun ensureWorker() { if (worker == null) { workerThread = HandlerThread("AuroraCamera").also { it.start() }; worker = Handler(workerThread!!.looper) } }
    private fun fail(message: String) { _status.value = CameraStatus.Error(message); _events.tryEmit(CameraEvent.Failed(message)) }
    fun stop() { generation++; stopResources(); workerThread?.quitSafely(); workerThread = null; worker = null; _status.value = CameraStatus.Idle }
    private fun stopResources(keepThread: Boolean = false) { opening = false; session?.close(); session = null; device?.close(); device = null; reader?.close(); reader = null; previewSurface = null }
}

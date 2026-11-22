package com.aurora.camera.capabilities

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.util.Range
import android.util.Size

data class CameraCapability(
    val id: String,
    val facing: String,
    val hardwareLevel: String,
    val sensorOrientation: Int,
    val activeArray: Rect?,
    val focalLengths: FloatArray,
    val physicalCameraIds: Set<String>,
    val flashAvailable: Boolean,
    val supportsRaw: Boolean,
    val supportsManualSensor: Boolean,
    val supportsAfRegions: Boolean,
    val supportsAeRegions: Boolean,
    val supportsZoomRatio: Boolean,
    val maxDigitalZoom: Float,
    val afModes: IntArray,
    val isoRange: Range<Int>?,
    val exposureTimeRange: Range<Long>?,
    val jpegSizes: List<Size>,
    val yuvSizes: List<Size>,
    val fpsRanges: Array<Range<Int>>
) {
    val displayName: String get() = "$facing camera · $id"
    val supportsTapFocus: Boolean get() = supportsAfRegions || supportsAeRegions
    val supportsZoom: Boolean get() = supportsZoomRatio || maxDigitalZoom > 1f
}

/** Maps only advertised Camera2 capabilities; UI never invents missing support. */
class CameraCapabilityManager(private val context: Context) {
    fun discover(): List<CameraCapability> {
        val manager = context.getSystemService(CameraManager::class.java)
        return manager.cameraIdList.map { id ->
            val c = manager.getCameraCharacteristics(id)
            val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet().orEmpty()
            val config = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val raw = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps
            val manual = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps
            val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> "Rear"; CameraCharacteristics.LENS_FACING_FRONT -> "Front"; else -> "External"
            }
            val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                else -> "LEGACY"
            }
            CameraCapability(
                id = id,
                facing = facing,
                hardwareLevel = level,
                sensorOrientation = c.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0,
                activeArray = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE),
                focalLengths = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS) ?: floatArrayOf(),
                physicalCameraIds = if (Build.VERSION.SDK_INT >= 28) c.physicalCameraIds else emptySet(),
                flashAvailable = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true,
                supportsRaw = raw,
                supportsManualSensor = manual,
                supportsAfRegions = (c.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0) > 0,
                supportsAeRegions = (c.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0) > 0,
                supportsZoomRatio = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) != null,
                maxDigitalZoom = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f,
                afModes = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: intArrayOf(),
                isoRange = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE),
                exposureTimeRange = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE),
                jpegSizes = config?.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty(),
                yuvSizes = config?.getOutputSizes(ImageFormat.YUV_420_888)?.toList().orEmpty(),
                fpsRanges = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: emptyArray()
            )
        }
    }
}

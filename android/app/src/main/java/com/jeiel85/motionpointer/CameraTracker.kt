package com.jeiel85.motionpointer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView

/**
 * 후면 카메라로 PC 마커를 추적해 호모그래피를 만든다.
 * 마커를 찾을 때마다 [onHomography]로 새 기준을 넘긴다. 추적을 시작하거나 되찾으면 [onFound]를,
 * 일정 시간 못 찾으면 [onLost]를 상태가 바뀔 때 한 번씩 호출한다. 카메라를 열거나 유지할 수 없으면 [onError]를 호출한다.
 * 콜백은 카메라 스레드(또는 [start]를 부른 스레드)에서 불린다.
 */
@SuppressLint("MissingPermission") // 호출 전에 MainActivity가 CAMERA 권한을 확인한다.
class CameraTracker(
    private val context: Context,
    private val preview: TextureView,
    private val onHomography: (Homography) -> Unit,
    private val onFound: () -> Unit,
    private val onLost: () -> Unit,
    private val onError: (String) -> Unit,
) {
    private val thread = HandlerThread("camera-tracker").apply { start() }
    private val handler = Handler(thread.looper)
    private val detector = MarkerDetector()
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    @Volatile private var closed = false
    private val loss = TrackingLossTimer()

    fun start() {
        if (preview.isAvailable) openCamera() else preview.surfaceTextureListener = listener
    }

    fun close() {
        closed = true
        session?.close()
        camera?.close()
        reader?.close()
        session = null
        camera = null
        reader = null
        thread.quitSafely()
    }

    private val listener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = openCamera()
        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    }

    private fun fail(message: String) {
        if (!closed) onError(message)
    }

    private fun openCamera() {
        if (closed || camera != null) return
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        // 카메라가 다른 앱에서 쓰이는 중이거나 정책으로 막혀 있으면 CameraAccessException이 난다.
        // 이 함수는 UI 스레드에서 불리므로 잡지 않으면 앱이 종료된다.
        val cameraId = try {
            manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()
        } catch (e: CameraAccessException) {
            fail("카메라를 열 수 없습니다: ${e.message}")
            return
        } ?: run {
            fail("이 폰에서 쓸 수 있는 카메라를 찾지 못했습니다.")
            return
        }

        val imageReader = ImageReader.newInstance(IMAGE_WIDTH, IMAGE_HEIGHT, ImageFormat.YUV_420_888, 2)
        imageReader.setOnImageAvailableListener({ source ->
            val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                process(image)
            } finally {
                image.close()
            }
        }, handler)
        reader = imageReader

        try {
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    if (closed) {
                        device.close()
                        return
                    }
                    camera = device
                    createSession(device, imageReader.surface)
                }

                override fun onDisconnected(device: CameraDevice) {
                    device.close()
                    camera = null
                    fail("카메라 연결이 끊겼습니다. 다른 앱이 카메라를 쓰고 있는지 확인하세요.")
                }

                override fun onError(device: CameraDevice, error: Int) {
                    device.close()
                    camera = null
                    fail("카메라 오류가 발생했습니다(코드 $error).")
                }
            }, handler)
        } catch (e: CameraAccessException) {
            fail("카메라를 열 수 없습니다: ${e.message}")
        } catch (e: SecurityException) {
            fail("카메라 권한이 없습니다.")
        } catch (e: IllegalArgumentException) {
            fail("카메라를 열 수 없습니다: ${e.message}")
        }
    }

    private fun createSession(device: CameraDevice, imageSurface: Surface) {
        val texture = preview.surfaceTexture ?: run {
            fail("카메라 미리보기를 준비하지 못했습니다.")
            return
        }
        val previewSurface = Surface(texture)
        // 이 콜백들은 카메라 스레드에서 돈다. 그 사이 카메라가 닫히면 아래 호출이 예외를 던지는데,
        // 잡지 않으면 앱 프로세스가 끝난다.
        try {
            device.createCaptureSession(listOf(previewSurface, imageSurface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(configured: CameraCaptureSession) {
                    if (closed) {
                        configured.close()
                        return
                    }
                    session = configured
                    try {
                        val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(previewSurface)
                            addTarget(imageSurface)
                            set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                        }
                        configured.setRepeatingRequest(request.build(), null, handler)
                    } catch (e: CameraAccessException) {
                        fail("카메라 촬영을 시작하지 못했습니다: ${e.message}")
                    } catch (e: IllegalStateException) {
                        fail("카메라 촬영을 시작하지 못했습니다: ${e.message}")
                    }
                }

                override fun onConfigureFailed(configured: CameraCaptureSession) {
                    fail("카메라 촬영 설정에 실패했습니다.")
                }
            }, handler)
        } catch (e: CameraAccessException) {
            fail("카메라 촬영을 준비하지 못했습니다: ${e.message}")
        } catch (e: IllegalStateException) {
            fail("카메라 촬영을 준비하지 못했습니다: ${e.message}")
        }
    }

    private fun process(image: Image) {
        val plane = image.planes[0]
        val luma = ByteArray(IMAGE_WIDTH * IMAGE_HEIGHT)
        val buffer = plane.buffer
        buffer.rewind()
        if (plane.pixelStride == 1) {
            for (row in 0 until IMAGE_HEIGHT) {
                buffer.position(row * plane.rowStride)
                buffer.get(luma, row * IMAGE_WIDTH, IMAGE_WIDTH)
            }
        } else {
            for (row in 0 until IMAGE_HEIGHT) {
                for (column in 0 until IMAGE_WIDTH) {
                    luma[row * IMAGE_WIDTH + column] =
                        buffer.get(row * plane.rowStride + column * plane.pixelStride)
                }
            }
        }

        val homography = detector.detect(luma, IMAGE_WIDTH, IMAGE_HEIGHT, IMAGE_WIDTH)
            ?.let { Homography.fromCorrespondences(it, MarkerLayout.destinations()) }
        when (loss.onFrame(homography != null, SystemClock.elapsedRealtimeNanos())) {
            TrackingLossTimer.Event.LOST -> onLost()
            TrackingLossTimer.Event.FOUND -> onFound()
            TrackingLossTimer.Event.NONE -> Unit
        }
        if (homography != null) onHomography(homography)
    }

    companion object {
        const val IMAGE_WIDTH = 640
        const val IMAGE_HEIGHT = 480
    }
}

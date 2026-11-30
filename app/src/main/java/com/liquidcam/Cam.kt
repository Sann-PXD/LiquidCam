package com.liquidcam

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min

/** Otak kamera: CameraX + semua state UI. */
@kotlin.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
class Cam(private val ctx: Context, private val owner: LifecycleOwner, private val scope: CoroutineScope) {
    // ===== Pengaturan (tersimpan di DataStore) =====
    val flash = S("flash", 0); val grid = S("grid", 0); val timer = S("timer", 0)
    val filter = S("filter", 0); val inten = S("inten", 100); val beauty = S("beauty", 0); val bStr = S("bstr", 5)
    val enhance = S("enh", 1); val sharp = S("sharp", 0); val ratio = S("ratio", 0)
    val front = S("front", 0); val fps = S("fps", 0); val eis = S("eis", 0)
    val mark = S("mark", 0); val geo = S("geo", 0); val tapCap = S("tap", 0)
    val pIdx = S("pidx", 0); val vIdx = S("vidx", -1)
    val mode = S(null, 0) // 0 Photo, 1 Video, 2 Night
    private val all = listOf(flash, grid, timer, filter, inten, beauty, bStr, enhance, sharp, ratio, front, fps, eis, mark, geo, tapCap, pIdx, vIdx)

    // ===== State UI =====
    val zoom = mutableFloatStateOf(1f); val zmax = mutableFloatStateOf(4f)
    val recording = mutableStateOf(false); val recSec = mutableIntStateOf(0)
    val cd = mutableIntStateOf(0); val busy = mutableStateOf(false); val screenFlash = mutableStateOf(false)
    val thumb = mutableStateOf<ImageBitmap?>(null); var lastUri: Uri? = null
    val focusPt = mutableStateOf<Offset?>(null); val focusKey = mutableIntStateOf(0)
    val menu = mutableStateOf(false); val lock = mutableStateOf(false)
    val manual = mutableStateOf(false); val mfVal = mutableFloatStateOf(0f); val minFocus = mutableFloatStateOf(0f)
    val showInfo = mutableStateOf(false); val info = mutableStateOf("")
    val showHist = mutableStateOf(false); val hist = mutableStateOf(FloatArray(32))
    val showSharp = mutableStateOf(false); val roll = mutableFloatStateOf(0f)
    val photoSizes = mutableStateOf(listOf<Size>()); val vidQs = mutableStateOf(listOf<Quality>())
    val ok60 = mutableStateOf(false)
    val err = mutableStateOf("") // pesan error singkat, ditampilkan di layar
    val ver: String = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }
    var boxRatio = 9f / 16f
    var onTap: (() -> Unit)? = null

    val pv = PreviewView(ctx).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE // TextureView: bisa difilter GPU
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }
    private val main = ContextCompat.getMainExecutor(ctx)
    private val bg = Executors.newSingleThreadExecutor()
    private val anEx = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val sm = ctx.getSystemService(SensorManager::class.java)
    private var provider: ProcessCameraProvider? = null
    var camera: Camera? = null
    private var ic: ImageCapture? = null
    private var vc: VideoCapture<Recorder>? = null
    private var rec: Recording? = null
    private var cdJob: Job? = null
    @Volatile private var infoOn = false
    @Volatile private var lux = 100f
    private var lastInfo = 0L; private var lastHist = 0L; private var lastX = -1f; private var lastY = -1f

    // ===== Util setting =====
    fun save(s: S) { scope.launch { Prefs.save(ctx, s) } }
    fun set(s: S, x: Int) { s.v = x; save(s) }
    fun vi() = if (vIdx.v >= 0) vIdx.v else vidQs.value.indexOf(Quality.FHD).coerceAtLeast(0)
    fun buzz() { pv.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }

    fun start() {
        scope.launch {
            Prefs.load(ctx, all)
            val f = ProcessCameraProvider.getInstance(ctx)
            f.addListener({ provider = f.get(); bind(); initThumb() }, main)
        }
    }

    // ===== Bind use case =====
    fun bind() {
        val p = provider ?: return
        p.unbindAll()
        val vid = mode.v == 1
        val sel = if (front.v == 1) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val arS = if (ratio.v == 0) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val uses = ArrayList<UseCase>()
        val r60 = Range(60, 60)
        val stab = CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON

        val pb = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(arS).build())
        val px = Camera2Interop.Extender(pb)
        // Info ISO/shutter dibaca dari hasil capture (dibatasi 2x/detik biar ringan)
        px.setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, res: TotalCaptureResult) {
                val t = System.currentTimeMillis()
                if (infoOn && t - lastInfo > 500) {
                    lastInfo = t
                    val iso = res.get(CaptureResult.SENSOR_SENSITIVITY); val ex = res.get(CaptureResult.SENSOR_EXPOSURE_TIME)
                    val txt = "ISO ${iso ?: "-"}  " + (if (ex != null && ex > 0) "1/${(1e9 / ex).toInt()}s" else "-")
                    ui.post { info.value = txt }
                }
            }
        })
        if (vid && fps.v == 1) px.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, r60)
        if (vid && eis.v > 0) px.setCaptureRequestOption(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, stab)
        uses += pb.build().also { it.setSurfaceProvider(pv.surfaceProvider) }

        if (vid) {
            val q = vidQs.value.getOrNull(vi()) ?: Quality.FHD
            val vb = VideoCapture.Builder(
                Recorder.Builder().setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(q))).build()
            )
            val vx = Camera2Interop.Extender(vb)
            if (fps.v == 1) vx.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, r60)
            if (eis.v > 0) vx.setCaptureRequestOption(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, stab)
            val v = vb.build(); vc = v; ic = null; uses += v
        } else {
            val st = photoSizes.value.getOrNull(pIdx.v)
                ?.let { ResolutionStrategy(it, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER) }
                ?: ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY
            val i = ImageCapture.Builder()
                .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(arS).setResolutionStrategy(st).build())
                .setCaptureMode(if (mode.v == 2) ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY else ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            ic = i; vc = null; uses += i
            if (showHist.value) { // analisis hanya aktif kalau histogram dinyalakan
                val an = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                an.setAnalyzer(anEx) { analyze(it) }
                uses += an
            }
        }
        val cam = try { p.bindToLifecycle(owner, sel, *uses.toTypedArray()) } catch (e: Exception) {
            err.value = "Kamera gagal dibuka: ${e.message}"
            return
        }
        err.value = ""
        camera = cam
        probe(cam)
        // Night: exposure boost
        val er = cam.cameraInfo.exposureState.exposureCompensationRange
        cam.cameraControl.setExposureCompensationIndex(if (mode.v == 2) (er.upper * .7f).toInt() else 0)
        zmax.floatValue = min(cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f, 8f).coerceAtLeast(1.5f)
        zoom.floatValue = zoom.floatValue.coerceIn(1f, zmax.floatValue)
        applyZoom(); applyFlash(); paint()
        lock.value = false; manual.value = false
    }

    /** Tanya HP: resolusi foto, kualitas video, dan 60fps yang DIDUKUNG saja */
    private fun probe(cam: Camera) {
        val i = Camera2CameraInfo.from(cam.cameraInfo)
        val want = if (ratio.v == 0) 16f / 9 else 4f / 3
        val sz = i.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(ImageFormat.JPEG).orEmpty()
            .filter { abs(it.width.toFloat() / it.height - want) < .03f && it.width * it.height >= 1_000_000 }
            .sortedByDescending { it.width * it.height }
        photoSizes.value = listOfNotNull(sz.firstOrNull(), sz.getOrNull(sz.size / 2), sz.lastOrNull()).distinct()
        vidQs.value = QualitySelector.getSupportedQualities(cam.cameraInfo)
            .filter { it == Quality.UHD || it == Quality.FHD || it == Quality.HD || it == Quality.SD }
        ok60.value = i.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.any { it.upper >= 60 } == true
        minFocus.floatValue = i.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
    }

    /** Filter + beauty real-time di viewfinder via hardware layer (GPU). Video: tanpa filter. */
    fun paint() {
        val m = if (mode.v == 1) ColorMatrix() else Fx.total(filter.v, inten.v, beauty.v == 1, bStr.v, mode.v == 2)
        pv.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = ColorMatrixColorFilter(m) })
    }

    // ===== Kontrol =====
    fun setMode(m: Int) { if (recording.value || m == mode.v) return; mode.v = m; bind() }
    fun setRatio(r: Int) { if (recording.value) return; set(ratio, r); set(pIdx, 0); bind() }
    fun switchCam() { if (recording.value) return; set(front, 1 - front.v); set(pIdx, 0); zoom.floatValue = 1f; bind() }
    fun setPhotoIdx(i: Int) { set(pIdx, i); bind() }
    fun setVidIdx(i: Int) { set(vIdx, i); bind() }
    fun setFps(v: Int) { set(fps, v); bind() }
    fun setEis(v: Int) { set(eis, v); bind() }
    fun setFlash(v: Int) { set(flash, v); applyFlash() }
    fun toggleHist() { showHist.value = !showHist.value; if (!recording.value) bind() }
    fun setInfo(b: Boolean) { showInfo.value = b; infoOn = b }

    private fun crop() = if (mode.v == 1) when (eis.v) { 1 -> 1.1f; 2 -> 1.15f; else -> 1f } else 1f // crop 10-15% buat EIS
    private fun applyZoom() { camera?.cameraControl?.setZoomRatio(zoom.floatValue * crop()) }
    fun zoomTo(z: Float) { zoom.floatValue = z.coerceIn(1f, zmax.floatValue); applyZoom() }

    fun applyFlash() {
        val back = front.v == 0
        ic?.flashMode = if (!back) ImageCapture.FLASH_MODE_OFF else when (flash.v) {
            1 -> ImageCapture.FLASH_MODE_ON; 2 -> ImageCapture.FLASH_MODE_AUTO; else -> ImageCapture.FLASH_MODE_OFF
        }
        camera?.cameraControl?.enableTorch(back && mode.v == 1 && flash.v == 1)
        sensors()
    }

    fun focus(x: Float, y: Float) {
        lastX = x; lastY = y
        val b = FocusMeteringAction.Builder(pv.meteringPointFactory.createPoint(x, y))
        if (lock.value) b.disableAutoCancel() else b.setAutoCancelDuration(3, TimeUnit.SECONDS)
        camera?.cameraControl?.startFocusAndMetering(b.build())
        focusPt.value = Offset(x, y); focusKey.intValue++
    }

    /** Kunci AE/AF di titik terakhir (atau tengah layar) */
    fun toggleLock() {
        lock.value = !lock.value
        val cc = camera?.cameraControl ?: return
        if (lock.value) {
            val pt = pv.meteringPointFactory.createPoint(if (lastX < 0) pv.width / 2f else lastX, if (lastY < 0) pv.height / 2f else lastY)
            cc.startFocusAndMetering(FocusMeteringAction.Builder(pt).disableAutoCancel().build())
        } else cc.cancelFocusAndMetering()
    }

    /** Fokus manual: matikan AF, atur jarak lensa (0 = jauh, 1 = paling dekat) */
    fun manualFocus(on: Boolean, f: Float = 0f) {
        val c2 = Camera2CameraControl.from(camera?.cameraControl ?: return)
        if (!on) c2.clearCaptureRequestOptions()
        else c2.setCaptureRequestOptions(
            CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, f * minFocus.floatValue).build()
        )
    }

    // ===== Jepret / rekam =====
    fun shoot() {
        buzz()
        if (rec != null) { rec?.stop(); return }
        if (cdJob?.isActive == true) { cdJob?.cancel(); cd.intValue = 0; return }
        if (busy.value) return
        cdJob = scope.launch {
            for (i in listOf(0, 3, 5, 10)[timer.v] downTo 1) { cd.intValue = i; delay(1000) }
            cd.intValue = 0
            if (mode.v == 1) record() else capture()
        }
    }

    private fun capture() {
        val c = ic ?: return
        // Kamera depan: screen flash (layar putih)
        val scr = front.v == 1 && (flash.v == 1 || (flash.v == 2 && lux < 25f))
        scope.launch {
            busy.value = true
            if (scr) { screenFlash.value = true; delay(300) }
            c.takePicture(bg, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    screenFlash.value = false
                    val rot = image.imageInfo.rotationDegrees
                    val buf = image.planes[0].buffer
                    val bytes = ByteArray(buf.remaining()); buf.get(bytes); image.close()
                    scope.launch(Dispatchers.Default) { finish(bytes, rot) } // proses berat di background
                }
                override fun onError(exception: ImageCaptureException) {
                    screenFlash.value = false; busy.value = false
                    err.value = "Gagal jepret: ${exception.message}"
                }
            })
        }
    }

    private fun finish(bytes: ByteArray, rot: Int) {
        try {
            var b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (rot != 0) {
                val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
                b.recycle(); b = r
            }
            val out = Fx.process(ctx, b, Cfg(filter.v, inten.v, beauty.v == 1, bStr.v, mode.v == 2, enhance.v == 1, sharp.v, boxRatio, mark.v == 1))
            val u = Fx.save(ctx, out, location())
            out.recycle()
            u?.let { showThumb(it) }
        } catch (e: Throwable) {
            err.value = "Gagal menyimpan foto: ${e.javaClass.simpleName} ${e.message ?: ""}"
        } finally { busy.value = false }
    }

    private fun record() {
        val v = vc ?: return
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "LC_${System.currentTimeMillis()}")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/LiquidCam")
        }
        val o = MediaStoreOutputOptions.Builder(ctx.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(cv).build()
        var p = v.output.prepareRecording(ctx, o)
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) p = p.withAudioEnabled()
        rec = p.start(main) { ev ->
            when (ev) {
                is VideoRecordEvent.Start -> { recording.value = true }
                is VideoRecordEvent.Status -> { recSec.intValue = (ev.recordingStats.recordedDurationNanos / 1_000_000_000L).toInt() }
                is VideoRecordEvent.Finalize -> {
                    recording.value = false; recSec.intValue = 0; rec = null
                    if (ev.hasError()) { err.value = "Gagal merekam video (kode ${ev.error})" } else { showThumb(ev.outputResults.outputUri) }
                }
                else -> {}
            }
        }
    }

    // ===== Galeri / lokasi =====
    private fun showThumb(u: Uri) {
        lastUri = u
        try { thumb.value = ctx.contentResolver.loadThumbnail(u, Size(160, 160), null).asImageBitmap() } catch (e: Exception) {}
    }

    private fun initThumb() {
        scope.launch(Dispatchers.IO) {
            try {
                val q = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "relative_path LIKE ?")
                    putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("%LiquidCam%"))
                    putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf("date_added"))
                    putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
                    putInt(ContentResolver.QUERY_ARG_LIMIT, 1)
                }
                ctx.contentResolver.query(MediaStore.Files.getContentUri("external"), arrayOf("_id", "media_type"), q, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val base = if (c.getInt(1) == 3) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        showThumb(ContentUris.withAppendedId(base, c.getLong(0)))
                    }
                }
            } catch (e: Exception) {}
        }
    }

    fun gallery() {
        try {
            val u = lastUri
            val i = if (u != null) Intent(Intent.ACTION_VIEW).setDataAndType(u, ctx.contentResolver.getType(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            else Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {}
    }

    private fun location(): Location? {
        if (geo.v == 0 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val lm = ctx.getSystemService(LocationManager::class.java)
        return try { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) } catch (e: Exception) { null }
    }

    // ===== Histogram & sensor =====
    private fun analyze(img: ImageProxy) {
        val t = System.currentTimeMillis()
        if (t - lastHist > 250) {
            lastHist = t
            val pl = img.planes[0]; val buf = pl.buffer; val rs = pl.rowStride
            val b = IntArray(32)
            var y = 0
            while (y < img.height) {
                var x = 0
                while (x < img.width) { b[(buf.get(y * rs + x).toInt() and 255) shr 3]++; x += 6 }
                y += 6
            }
            val m = (b.maxOrNull() ?: 1).coerceAtLeast(1)
            hist.value = FloatArray(32) { b[it] / m.toFloat() }
        }
        img.close()
    }

    private val sl = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (e.sensor.type == Sensor.TYPE_LIGHT) lux = e.values[0]
            else roll.floatValue = Math.toDegrees(Math.atan2(e.values[0].toDouble(), e.values[1].toDouble())).toFloat()
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    fun sensors() {
        sm.unregisterListener(sl)
        if (flash.v == 2 && front.v == 1) sm.registerListener(sl, sm.getDefaultSensor(Sensor.TYPE_LIGHT), SensorManager.SENSOR_DELAY_NORMAL)
        if (grid.v == 1) sm.registerListener(sl, sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_UI)
    }

    // ===== Gestur preview: pinch zoom, tap fokus, long-press menu =====
    private val sg = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { zoomTo(zoom.floatValue * d.scaleFactor); return true }
    })
    private val gd = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean { onTap?.invoke(); focus(e.x, e.y); if (tapCap.v == 1) shoot(); return true }
        override fun onLongPress(e: MotionEvent) { buzz(); menu.value = true }
    })

    init {
        pv.setOnTouchListener { _, e -> sg.onTouchEvent(e); if (!sg.isInProgress) gd.onTouchEvent(e); true }
        owner.lifecycle.addObserver(LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_STOP -> { sm.unregisterListener(sl); rec?.stop() }
                Lifecycle.Event.ON_START -> sensors()
                else -> {}
            }
        })
    }
}

package com.example.dlsbot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import kotlinx.coroutines.delay

/** Ghi màn hình ở nửa độ phân giải; chỉ chuyển ảnh sang Bitmap khi bộ não yêu cầu (grab). */
class ScreenCapture : Service() {

    class Frame(val bmp: Bitmap, val w: Int, val h: Int)

    companion object {
        @Volatile var inst: ScreenCapture? = null
        const val SCALE = 0.5f
    }

    @Volatile private var latest: Frame? = null
    @Volatile private var want = false

    private var proj: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vd: VirtualDisplay? = null
    private val thread = HandlerThread("cap").apply { start() }
    private var released = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startFg()
        released = false
        val code = intent?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = mpm.getMediaProjection(code, data)
        proj = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { release() }
        }, Handler(thread.looper))

        val (sw, sh) = screenSize(this)
        val cw = (sw * SCALE).toInt()
        val ch = (sh * SCALE).toInt()
        val r = ImageReader.newInstance(cw, ch, PixelFormat.RGBA_8888, 2)
        reader = r
        r.setOnImageAvailableListener({ rd ->
            val img = try { rd.acquireLatestImage() } catch (e: Exception) { null }
            if (img != null) {
                try {
                    if (want) {
                        val pl = img.planes[0]
                        val bw = pl.rowStride / pl.pixelStride
                        val bmp = Bitmap.createBitmap(bw, img.height, Bitmap.Config.ARGB_8888)
                        bmp.copyPixelsFromBuffer(pl.buffer)
                        latest = Frame(bmp, img.width, img.height)
                        want = false
                    }
                } catch (e: Exception) {
                    want = false
                } finally { img.close() }
            }
        }, Handler(thread.looper))

        vd = mp.createVirtualDisplay(
            "dlsbot", cw, ch, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
        )
        inst = this
        return START_NOT_STICKY
    }

    /** Lấy 1 khung hình mới nhất (tối đa chờ ~500ms). */
    suspend fun grab(): Frame? {
        latest = null
        want = true
        val t0 = SystemClock.uptimeMillis()
        while (latest == null && SystemClock.uptimeMillis() - t0 < 500) delay(8)
        want = false
        return latest
    }

    private fun startFg() {
        val ch = "cap"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ch, "Ghi màn hình", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, ch)
            .setContentTitle("DLS Bot đang đọc màn hình")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)
    }

    private fun release() {
        if (released) return
        released = true
        inst = null
        try { vd?.release() } catch (_: Exception) { }
        try { reader?.close() } catch (_: Exception) { }
        try { proj?.stop() } catch (_: Exception) { }
        vd = null; reader = null; proj = null
    }

    override fun onDestroy() {
        release()
        thread.quitSafely()
        super.onDestroy()
    }
}

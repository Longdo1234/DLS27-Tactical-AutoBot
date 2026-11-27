package com.example.dlsbot

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Dịch vụ Trợ năng: vẽ bảng điều khiển nổi, gửi cử chỉ chạm và chạy bộ não của bot. */
class BotService : AccessibilityService() {

    companion object { @Volatile var inst: BotService? = null }

    private lateinit var cfg: Config
    private lateinit var wm: WindowManager
    private lateinit var ctl: Controller
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ui = Handler(Looper.getMainLooper())
    private var job: Job? = null
    private var panel: View? = null
    private var setupView: View? = null
    private var statusTv: TextView? = null

    override fun onServiceConnected() {
        inst = this
        cfg = Config(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        ctl = Controller(this, cfg)
        showPanel()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        job?.cancel(); job = null
        if (::ctl.isInitialized) ctl.releaseNow()
        hideSetup(); hidePanel()
        inst = null
        scope.cancel()
    }

    // ---------------- chạy / dừng ----------------

    fun start() {
        if (job?.isActive == true) return
        val cap = ScreenCapture.inst
        if (cap == null) { toast("Chưa cấp quyền ghi màn hình (bước 2 trong app)"); return }
        job = scope.launch {
            val loop = launch { ctl.loop() }
            try {
                Brain(cfg, ctl, cap) { say(it) }.run()
            } finally {
                loop.cancel()
            }
        }
        say("Đang chạy...")
    }

    fun stop() {
        val j = job
        job = null
        scope.launch {
            j?.cancelAndJoin()
            delay(90)
            ctl.releaseNow()
        }
        say("Đã dừng")
    }

    // ---------------- giao diện nổi ----------------

    private fun dirLabel() = when (cfg.dirMode) { 0 -> "Hướng: Auto"; 1 -> "Hướng: →"; else -> "Hướng: ←" }

    fun showPanel() {
        if (panel != null) return
        val dp = resources.displayMetrics.density
        fun tv(t: String, onClick: () -> Unit) = TextView(this).apply {
            text = t
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
            setOnClickListener { onClick() }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(tv("▶ Chạy") { start() })
        row.addView(tv("■ Dừng") { stop() })
        row.addView(tv("⚙ Setup") { showSetup() })
        val dirTv = tv(dirLabel()) {}
        dirTv.setOnClickListener {
            cfg.dirMode = when (cfg.dirMode) { 0 -> 1; 1 -> -1; else -> 0 }
            dirTv.text = dirLabel()
        }
        row.addView(dirTv)

        val st = TextView(this).apply {
            setTextColor(Color.YELLOW)
            textSize = 11f
            text = "Sẵn sàng"
            setPadding((10 * dp).toInt(), 0, (10 * dp).toInt(), (4 * dp).toInt())
        }
        statusTv = st

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0x99000000.toInt())
            addView(row)
            addView(st)
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 8; y = 8 }
        wm.addView(col, lp)
        panel = col
    }

    private fun hidePanel() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        panel = null
        statusTv = null
    }

    fun showSetup() {
        if (setupView != null) return
        stop()
        val v = SetupView(this, cfg) { ui.post { hideSetup() } }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        wm.addView(v, lp)
        setupView = v
    }

    private fun hideSetup() {
        setupView?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        setupView = null
    }

    private fun say(s: String) { ui.post { statusTv?.text = s } }
    private fun toast(s: String) { ui.post { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() } }
}

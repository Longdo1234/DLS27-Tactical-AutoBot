package com.example.dlsbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.graphics.PointF
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Điều khiển cảm ứng "như người": giữ joystick liên tục (nối các nét vẽ), giữ/nhấn nút A B C cùng lúc.
 * Cách dùng: gọi stick()/hold()/tap() từ bất kỳ coroutine nào, còn loop() chạy một mình để gửi cử chỉ.
 */
class Controller(private val svc: AccessibilityService, private val cfg: Config) {
    companion object { const val FRAME = 70L }

    @Volatile private var sx = 0f
    @Volatile private var sy = 0f
    private val held = ConcurrentHashMap.newKeySet<Btn>()
    private val taps = ConcurrentLinkedQueue<Btn>()

    private var joy: StrokeDescription? = null
    private val joyPt = PointF()
    private val bStroke = HashMap<Btn, StrokeDescription>()

    fun stick(x: Float, y: Float) {
        val m = hypot(x, y)
        if (m > 1f) { sx = x / m; sy = y / m } else { sx = x; sy = y }
    }
    fun hold(b: Btn) { held.add(b) }
    fun release(b: Btn) { held.remove(b) }
    fun tap(b: Btn) { taps.add(b) }
    fun clearInputs() { sx = 0f; sy = 0f; held.clear(); taps.clear() }

    private fun resetChains() { joy = null; bStroke.clear() }

    suspend fun loop() {
        while (currentCoroutineContext().isActive) {
            val (w, h) = screenSize(svc)
            val strokes = ArrayList<StrokeDescription>()
            val used = HashSet<Btn>()

            // --- joystick ---
            val jcx = cfg.f("jx") * w
            val jcy = cfg.f("jy") * h
            val jr = cfg.f("jr") * h
            val wantJoy = abs(sx) + abs(sy) > 0.04f
            val prev = joy
            if (wantJoy) {
                val tx = jcx + sx * jr
                val ty = jcy + sy * jr
                val path = Path()
                if (prev == null) {
                    path.moveTo(jcx, jcy); path.lineTo(tx, ty)
                } else {
                    path.moveTo(joyPt.x, joyPt.y)
                    if (hypot(tx - joyPt.x, ty - joyPt.y) > 1f) path.lineTo(tx, ty)
                }
                val s = if (prev == null) StrokeDescription(path, 0, FRAME, true)
                        else prev.continueStroke(path, 0, FRAME, true)
                joy = s; joyPt.set(tx, ty); strokes.add(s)
            } else if (prev != null) {
                strokes.add(prev.continueStroke(Path().apply { moveTo(joyPt.x, joyPt.y) }, 0, 1, false))
                joy = null
            }

            // --- nút giữ ---
            for (b in Btn.values()) {
                val q = cfg.btn(b)
                val bx = q.x * w
                val by = q.y * h
                val st = bStroke[b]
                if (held.contains(b)) {
                    val path = Path().apply { moveTo(bx, by) }
                    val s = if (st == null) StrokeDescription(path, 0, FRAME, true)
                            else st.continueStroke(path, 0, FRAME, true)
                    bStroke[b] = s; strokes.add(s); used.add(b)
                } else if (st != null) {
                    strokes.add(st.continueStroke(Path().apply { moveTo(bx, by) }, 0, 1, false))
                    bStroke.remove(b); used.add(b)
                }
            }

            // --- nút chạm nhanh ---
            while (true) {
                val b = taps.poll() ?: break
                if (b in used) continue
                val q = cfg.btn(b)
                val path = Path().apply { moveTo(q.x * w + Random.nextInt(-6, 7), q.y * h + Random.nextInt(-6, 7)) }
                strokes.add(StrokeDescription(path, 0, Random.nextLong(45, 85), false))
                used.add(b)
            }

            if (strokes.isEmpty()) { delay(FRAME / 2); continue }

            val g = try {
                GestureDescription.Builder().also { bd -> strokes.forEach { bd.addStroke(it) } }.build()
            } catch (e: Exception) { resetChains(); delay(FRAME); continue }

            val ok = suspendCancellableCoroutine<Boolean> { c ->
                val started = svc.dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(d: GestureDescription?) { if (c.isActive) c.resume(true) }
                    override fun onCancelled(d: GestureDescription?) { if (c.isActive) c.resume(false) }
                }, null)
                if (!started && c.isActive) c.resume(false)
            }
            if (!ok) { resetChains(); delay(FRAME) }
        }
    }

    /** Nhả hết mọi ngón đang "giữ" (gọi sau khi dừng loop). */
    fun releaseNow() {
        clearInputs()
        val strokes = ArrayList<StrokeDescription>()
        joy?.let { strokes.add(it.continueStroke(Path().apply { moveTo(joyPt.x, joyPt.y) }, 0, 1, false)) }
        val (w, h) = screenSize(svc)
        for ((b, st) in bStroke) {
            val q = cfg.btn(b)
            strokes.add(st.continueStroke(Path().apply { moveTo(q.x * w, q.y * h) }, 0, 1, false))
        }
        resetChains()
        if (strokes.isEmpty()) return
        try {
            val bd = GestureDescription.Builder()
            strokes.forEach { bd.addStroke(it) }
            svc.dispatchGesture(bd.build(), null, null)
        } catch (_: Exception) { }
    }
}

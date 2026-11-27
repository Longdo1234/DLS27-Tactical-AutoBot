package com.example.dlsbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Công cụ setup: kéo các chấm đến đúng vị trí joystick, nút A B C và khung minimap rồi bấm LƯU. */
class SetupView(ctx: Context, private val cfg: Config, private val done: () -> Unit) : View(ctx) {

    private class H(val label: String, val color: Int, var x: Float = 0f, var y: Float = 0f)

    private val joy = H("JOY", Color.CYAN)
    private val joyR = H("R", Color.CYAN)
    private val a = H("A", Color.GREEN)
    private val b = H("B", Color.rgb(255, 165, 0))
    private val c = H("C", Color.MAGENTA)
    private val tl = H("MAP", Color.YELLOW)
    private val br = H("MAP", Color.YELLOW)
    private val all = listOf(joy, joyR, a, b, c, tl, br)

    private var loaded = false
    private var active: H? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val saveR = RectF()
    private val cancelR = RectF()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (loaded) return
        loaded = true
        val fw = w.toFloat(); val fh = h.toFloat()
        joy.x = cfg.f("jx") * fw; joy.y = cfg.f("jy") * fh
        joyR.x = joy.x + cfg.f("jr") * fh; joyR.y = joy.y
        a.x = cfg.f("ax") * fw; a.y = cfg.f("ay") * fh
        b.x = cfg.f("bx") * fw; b.y = cfg.f("by") * fh
        c.x = cfg.f("cx") * fw; c.y = cfg.f("cy") * fh
        tl.x = cfg.f("ml") * fw; tl.y = cfg.f("mt") * fh
        br.x = cfg.f("mr") * fw; br.y = cfg.f("mb") * fh
        saveR.set(fw / 2 - 260, fh - 110, fw / 2 - 20, fh - 30)
        cancelR.set(fw / 2 + 20, fh - 110, fw / 2 + 260, fh - 30)
    }

    override fun onDraw(cv: Canvas) {
        cv.drawColor(0x66000000)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = Color.CYAN
        cv.drawCircle(joy.x, joy.y, abs(joyR.x - joy.x), paint)
        paint.color = Color.YELLOW
        cv.drawRect(min(tl.x, br.x), min(tl.y, br.y), max(tl.x, br.x), max(tl.y, br.y), paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        for (h in all) {
            paint.color = h.color
            cv.drawCircle(h.x, h.y, 42f, paint)
            paint.color = Color.BLACK
            paint.textSize = 30f
            cv.drawText(h.label, h.x, h.y + 11f, paint)
        }

        paint.color = Color.WHITE
        paint.textSize = 30f
        cv.drawText(
            "Kéo JOY vào tâm joystick (R chỉnh bán kính), A/B/C vào đúng nút, 2 chấm MAP ôm khung minimap",
            width / 2f, 60f, paint
        )
        paint.color = Color.rgb(0, 160, 0); cv.drawRoundRect(saveR, 16f, 16f, paint)
        paint.color = Color.rgb(160, 0, 0); cv.drawRoundRect(cancelR, 16f, 16f, paint)
        paint.color = Color.WHITE
        paint.textSize = 36f
        cv.drawText("LƯU", saveR.centerX(), saveR.centerY() + 12f, paint)
        cv.drawText("HUỶ", cancelR.centerX(), cancelR.centerY() + 12f, paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (saveR.contains(e.x, e.y)) { save(); done(); return true }
                if (cancelR.contains(e.x, e.y)) { done(); return true }
                val near = all.minByOrNull { hypot(it.x - e.x, it.y - e.y) }
                active = if (near != null && hypot(near.x - e.x, near.y - e.y) < 110f) near else null
            }
            MotionEvent.ACTION_MOVE -> {
                val h = active
                if (h != null) {
                    if (h === joy) {
                        val dx = joyR.x - joy.x
                        joy.x = e.x; joy.y = e.y
                        joyR.x = joy.x + dx; joyR.y = joy.y
                    } else if (h === joyR) {
                        h.x = max(e.x, joy.x + 40f); h.y = joy.y
                    } else {
                        h.x = e.x; h.y = e.y
                    }
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> active = null
        }
        return true
    }

    private fun save() {
        val w = width.toFloat(); val h = height.toFloat()
        cfg.setF("jx", joy.x / w); cfg.setF("jy", joy.y / h); cfg.setF("jr", abs(joyR.x - joy.x) / h)
        cfg.setF("ax", a.x / w); cfg.setF("ay", a.y / h)
        cfg.setF("bx", b.x / w); cfg.setF("by", b.y / h)
        cfg.setF("cx", c.x / w); cfg.setF("cy", c.y / h)
        cfg.setF("ml", min(tl.x, br.x) / w); cfg.setF("mt", min(tl.y, br.y) / h)
        cfg.setF("mr", max(tl.x, br.x) / w); cfg.setF("mb", max(tl.y, br.y) / h)
    }
}

package com.example.dlsbot

import android.graphics.Color
import android.graphics.PointF

/** Kết quả đọc minimap. Toạ độ tính bằng pixel trong khung minimap (w x h). */
class Scene(
    val ball: PointF?,
    val own: List<PointF>,
    val opp: List<PointF>,
    val w: Float,
    val h: Float
)

/**
 * Đọc minimap bằng màu:
 *  - chấm ĐỎ = đội mình
 *  - chấm màu khác (xanh dương, vàng, tím...) = đối thủ
 *  - chấm TRẮNG nhỏ, tròn = bóng
 * Nếu minimap của bạn khác màu thì chỉnh ngưỡng trong hàm analyze().
 */
object Vision {

    private class Blob(val cx: Float, val cy: Float, val area: Int, val bw: Int, val bh: Int)

    fun analyze(f: ScreenCapture.Frame, cfg: Config): Scene {
        val l = (cfg.f("ml") * f.w).toInt().coerceIn(0, f.w - 8)
        val t = (cfg.f("mt") * f.h).toInt().coerceIn(0, f.h - 8)
        val r = (cfg.f("mr") * f.w).toInt().coerceIn(l + 8, f.w)
        val b = (cfg.f("mb") * f.h).toInt().coerceIn(t + 8, f.h)
        val rw = r - l
        val rh = b - t

        val px = IntArray(rw * rh)
        f.bmp.getPixels(px, 0, rw, l, t, rw, rh)

        val red = BooleanArray(px.size)
        val opp = BooleanArray(px.size)
        val white = BooleanArray(px.size)
        val hsv = FloatArray(3)
        for (i in px.indices) {
            val c = px[i]
            Color.RGBToHSV(Color.red(c), Color.green(c), Color.blue(c), hsv)
            val hue = hsv[0]; val s = hsv[1]; val v = hsv[2]
            if (v < 0.4f) continue
            if (s < 0.2f && v > 0.9f) { white[i] = true; continue }
            if (s > 0.5f) {
                if (hue <= 20f || hue >= 340f) red[i] = true
                else if (hue < 70f || hue > 170f) opp[i] = true   // 70..170 là màu cỏ, bỏ qua
            }
        }

        val own = blobs(red, rw, rh).filter { it.area in 3..150 }.map { PointF(it.cx, it.cy) }
        val ops = blobs(opp, rw, rh).filter { it.area in 3..150 }.map { PointF(it.cx, it.cy) }
        val ballBlob = blobs(white, rw, rh)
            .filter { it.area in 3..45 && maxOf(it.bw, it.bh) <= 2 * minOf(it.bw, it.bh) }
            .minByOrNull { Math.abs(it.bw - it.bh) }
        return Scene(ballBlob?.let { PointF(it.cx, it.cy) }, own, ops, rw.toFloat(), rh.toFloat())
    }

    private fun blobs(m: BooleanArray, w: Int, h: Int): List<Blob> {
        val seen = BooleanArray(m.size)
        val stack = IntArray(m.size)
        val out = ArrayList<Blob>()
        for (s in m.indices) {
            if (!m[s] || seen[s]) continue
            var sp = 0
            stack[sp++] = s; seen[s] = true
            var n = 0; var sx = 0L; var sy = 0L
            var minX = w; var maxX = 0; var minY = h; var maxY = 0
            while (sp > 0) {
                val i = stack[--sp]
                val x = i % w; val y = i / w
                n++; sx += x; sy += y
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val ni = ny * w + nx
                    if (m[ni] && !seen[ni]) { seen[ni] = true; stack[sp++] = ni }
                }
            }
            out.add(Blob(sx.toFloat() / n, sy.toFloat() / n, n, maxX - minX + 1, maxY - minY + 1))
        }
        return out
    }
}

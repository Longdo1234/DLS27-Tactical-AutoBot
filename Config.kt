package com.example.dlsbot

import android.content.Context
import android.graphics.PointF
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager

/** Ba nút hành động trong game. Vai trò của từng nút chỉnh ở object Roles (file Plays.kt). */
enum class Btn { A, B, C }

/** Kích thước màn hình thật theo chiều ngang (game chạy ngang): (rộng, cao). */
fun screenSize(ctx: Context): Pair<Int, Int> {
    val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    val w: Int
    val h: Int
    if (Build.VERSION.SDK_INT >= 30) {
        val b = wm.maximumWindowMetrics.bounds
        w = b.width(); h = b.height()
    } else {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
        w = m.widthPixels; h = m.heightPixels
    }
    return maxOf(w, h) to minOf(w, h)
}

/** Cấu hình lưu trong máy. Mọi vị trí lưu theo tỉ lệ 0..1 để không phụ thuộc độ phân giải. */
class Config(ctx: Context) {
    companion object {
        const val DEFAULT_MODEL = "gemini-3.1-flash-lite"
        private val DEFS = mapOf(
            "jx" to 0.13f, "jy" to 0.72f, "jr" to 0.17f,   // joystick: tâm x,y và bán kính (tỉ lệ theo chiều cao)
            "ax" to 0.90f, "ay" to 0.80f,
            "bx" to 0.80f, "by" to 0.66f,
            "cx" to 0.92f, "cy" to 0.58f,
            "ml" to 0.35f, "mt" to 0.02f, "mr" to 0.65f, "mb" to 0.16f  // khung minimap
        )
    }

    private val p = ctx.getSharedPreferences("dlsbot", Context.MODE_PRIVATE)

    var apiKey: String
        get() = p.getString("key", "") ?: ""
        set(v) { p.edit().putString("key", v.trim()).apply() }

    var model: String
        get() = p.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) { p.edit().putString("model", v.trim()).apply() }

    /** 0 = tự nhận hướng tấn công, 1 = sang phải, -1 = sang trái */
    var dirMode: Int
        get() = p.getInt("dir", 0)
        set(v) { p.edit().putInt("dir", v).apply() }

    fun f(k: String): Float = p.getFloat(k, DEFS[k] ?: 0f)
    fun setF(k: String, v: Float) { p.edit().putFloat(k, v).apply() }

    fun btn(b: Btn): PointF = when (b) {
        Btn.A -> PointF(f("ax"), f("ay"))
        Btn.B -> PointF(f("bx"), f("by"))
        Btn.C -> PointF(f("cx"), f("cy"))
    }
}

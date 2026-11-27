package com.example.dlsbot

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Màn hình cài đặt ban đầu: nhập khoá Gemini, bật Trợ năng, cấp quyền ghi màn hình, mở bảng điều khiển nổi. */
class MainActivity : Activity() {

    private lateinit var cfg: Config

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Config(this)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }

        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        fun addBtn(t: String, f: () -> Unit) {
            root.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        }

        root.addView(TextView(this).apply { text = "DLS Bot"; textSize = 24f })
        root.addView(TextView(this).apply {
            text = "Để trống khoá Gemini thì bot vẫn chạy offline bằng thư viện bài tấn công có sẵn."
        })
        val key = EditText(this).apply {
            hint = "Gemini API key (không bắt buộc)"
            setText(cfg.apiKey)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val model = EditText(this).apply {
            hint = "Tên model Gemini"
            setText(cfg.model)
        }
        root.addView(key)
        root.addView(model)

        addBtn("Lưu cấu hình") {
            cfg.apiKey = key.text.toString()
            cfg.model = model.text.toString().trim().ifEmpty { Config.DEFAULT_MODEL }
            Toast.makeText(this, "Đã lưu", Toast.LENGTH_SHORT).show()
        }
        addBtn("1. Bật Trợ năng cho DLS Bot") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addBtn("2. Cấp quyền ghi màn hình") {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            @Suppress("DEPRECATION")
            startActivityForResult(mpm.createScreenCaptureIntent(), 1)
        }
        addBtn("3. Hiện bảng điều khiển nổi") {
            val s = BotService.inst
            if (s == null) Toast.makeText(this, "Chưa bật Trợ năng ở bước 1", Toast.LENGTH_LONG).show()
            else s.showPanel()
        }
        root.addView(TextView(this).apply {
            text = "\nCách dùng: vào game (xoay ngang) -> bấm ⚙ Setup trên bảng nổi để đặt joystick, nút A B C và khung minimap -> bấm ▶ Chạy."
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, ScreenCapture::class.java)
                .putExtra("code", resultCode)
                .putExtra("data", data)
            startForegroundService(i)
            Toast.makeText(this, "Đã bật ghi màn hình", Toast.LENGTH_SHORT).show()
        }
    }
}

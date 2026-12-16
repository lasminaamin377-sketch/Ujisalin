package com.combos.uji

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var view: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var ref80: Double? = null
    private var ref1k: Double? = null

    private val tick = object : Runnable {
        override fun run() {
            show()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }
        fun button(label: String, action: () -> Unit) {
            box.addView(Button(this).apply { text = label; setOnClickListener { action() } })
        }
        button("Mulai") { begin() }
        button("Simpan sebagai acuan") {
            if (CaptureService.running) { ref80 = CaptureService.db80; ref1k = CaptureService.db1k }
        }
        button("Berhenti") { stopService(Intent(this, CaptureService::class.java)) }
        view = TextView(this).apply { textSize = 26f; setPadding(0, 48, 0, 0) }
        box.addView(view)
        setContentView(box)
    }

    private fun show() {
        if (!CaptureService.running) {
            view.text = if (CaptureService.message.isEmpty()) "Belum berjalan" else CaptureService.message
            return
        }
        val a = CaptureService.db80
        val b = CaptureService.db1k
        var t = "80 Hz : %.1f dB\n1000 Hz : %.1f dB".format(a, b)
        val r80 = ref80
        val r1k = ref1k
        if (r80 != null && r1k != null) {
            t += "\n\nSelisih dari acuan\n80 Hz : %+.1f dB\n1000 Hz : %+.1f dB".format(a - r80, b - r1k)
        }
        if (a <= -100 && b <= -100) t += "\n\nHening: putar YouTube dulu"
        view.text = t
    }

    private fun begin() {
        val need = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (need.isNotEmpty()) { requestPermissions(need.toTypedArray(), 1); return }
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mgr.createScreenCaptureIntent(), 2)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            @Suppress("DEPRECATION")
            startActivityForResult(mgr.createScreenCaptureIntent(), 2)
        } else view.text = "Izin rekam audio ditolak"
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 2 && resultCode == RESULT_OK && data != null) {
            startForegroundService(Intent(this, CaptureService::class.java).putExtra("code", resultCode).putExtra("data", data))
        }
    }

    override fun onResume() { super.onResume(); handler.post(tick) }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }
}

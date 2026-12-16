package com.combos.uji

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import kotlin.math.*

class CaptureService : Service() {
    companion object {
        @Volatile var db80 = -120.0
        @Volatile var db1k = -120.0
        @Volatile var running = false
        @Volatile var message = ""
    }

    private var projection: MediaProjection? = null
    private var worker: Thread? = null
    @Volatile private var stop = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == "stop" || running) {
            if (!running || intent?.action == "stop") stopSelf()
            return START_NOT_STICKY
        }
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("uji", "Uji Salinan", NotificationManager.IMPORTANCE_LOW))
            val n = Notification.Builder(this, "uji")
                .setContentTitle("Uji Salinan berjalan")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build()
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)

            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            @Suppress("DEPRECATION")
            val data = intent.getParcelableExtra<Intent>("data")!!
            val p = mgr.getMediaProjection(intent.getIntExtra("code", 0), data)!!
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
            }, Handler(Looper.getMainLooper()))
            projection = p
            startCapture(p)
        } catch (e: Throwable) {
            message = "Gagal: ${e.message}"
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startCapture(p: MediaProjection) {
        val rate = 48000
        val config = AudioPlaybackCaptureConfiguration.Builder(p)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val record = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(rate * 4)
            .setAudioPlaybackCaptureConfig(config)
            .build()
        record.startRecording()
        running = true
        message = ""
        stop = false
        worker = Thread {
            // 1 detik per pembacaan supaya angkanya tenang
            val buf = FloatArray(rate)
            while (!stop) {
                var filled = 0
                while (filled < buf.size && !stop) {
                    val r = record.read(buf, filled, min(4800, buf.size - filled), AudioRecord.READ_BLOCKING)
                    if (r <= 0) { stop = true; message = "Salinan terputus" } else filled += r
                }
                if (filled == buf.size) {
                    db80 = level(buf, 80.0, rate)
                    db1k = level(buf, 1000.0, rate)
                }
            }
            try { record.stop() } catch (_: Throwable) {}
            record.release()
        }.also { it.start() }
    }

    /** Level satu frekuensi (Goertzel, jendela Hann), dalam dB terhadap skala penuh. */
    private fun level(x: FloatArray, hz: Double, rate: Int): Double {
        val c = 2.0 * cos(2.0 * PI * hz / rate)
        var s1 = 0.0
        var s2 = 0.0
        for (i in x.indices) {
            val w = 0.5 - 0.5 * cos(2.0 * PI * i / x.size)
            val s = x[i] * w + c * s1 - s2
            s2 = s1
            s1 = s
        }
        val mag = sqrt(max(0.0, s1 * s1 + s2 * s2 - c * s1 * s2)) * 4.0 / x.size
        return 20.0 * log10(max(mag, 1e-6))
    }

    override fun onDestroy() {
        stop = true
        worker?.join(1500)
        running = false
        projection?.stop()
        projection = null
        super.onDestroy()
    }
}

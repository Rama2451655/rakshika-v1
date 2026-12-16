package com.riya.assistant.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** One text-to-speech engine kept ready, so caller names are spoken without a cold start. */
object CallVoice {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    /** The microphone waits until this time, so it does not cut off the announcement. */
    @Volatile
    var busyUntil = 0L
        private set

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var repeatText: String? = null
    private var repeatUntil = 0L
    private val repeat = Runnable {
        val text = repeatText ?: return@Runnable
        if (System.currentTimeMillis() < repeatUntil) {
            busyUntil = System.currentTimeMillis() + 5_000L
            speakNow(text)
        } else stop()   // safety limit, in case the end of the call is never reported
    }

    private var sensors: SensorManager? = null
    private var liftListener: SensorEventListener? = null

    /** Stops speaking when the phone is picked up (tilted away from how it was lying). It keeps ringing. */
    private fun watchForLift(context: Context) {
        stopWatching()
        val manager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val listener = object : SensorEventListener {
            private var smooth: FloatArray? = null
            private var start: FloatArray? = null
            private var samples = 0
            override fun onSensorChanged(event: SensorEvent) {
                // Smoothing removes the ringing vibration, leaving only real movement.
                val now = smooth ?: event.values.copyOf().also { smooth = it }
                for (i in 0..2) now[i] += 0.15f * (event.values[i] - now[i])
                if (++samples < 20) return
                val first = start ?: now.copyOf().also { start = it }
                var moved = 0f
                for (i in 0..2) moved += (now[i] - first[i]) * (now[i] - first[i])
                if (moved > 12f) stop()
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        sensors = manager
        liftListener = listener
        manager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
    }

    private fun stopWatching() {
        liftListener?.let { sensors?.unregisterListener(it) }
        liftListener = null
    }

    private fun finished() {
        busyUntil = 0L
        stopWatching()
    }

    private const val PREFS = "call_voice"
    private const val SAVED_RING = "saved_ring"

    private fun audio(c: Context) = c.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager

    /** Turns the ringtone down to about 20% while ringing, so "answer" or "reject" can be heard. */
    private fun lowerRinger(context: Context) {
        runCatching {
            val am = audio(context)
            val ring = android.media.AudioManager.STREAM_RING
            val current = am.getStreamVolume(ring)
            val low = maxOf(1, am.getStreamMaxVolume(ring) / 5)
            val prefs = context.getSharedPreferences(PREFS, 0)
            if (current > low && !prefs.contains(SAVED_RING)) {
                prefs.edit().putInt(SAVED_RING, current).commit()   // saved first, in case the app is closed
                am.setStreamVolume(ring, low, 0)
            }
        }
    }

    fun restoreRinger(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, 0)
            if (prefs.contains(SAVED_RING)) {
                audio(context).setStreamVolume(android.media.AudioManager.STREAM_RING, prefs.getInt(SAVED_RING, 0), 0)
                prefs.edit().remove(SAVED_RING).apply()
            }
        }
    }

    fun warmUp(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        // Say it again after a short gap, which also lets "answer" or "reject" be heard.
                        busyUntil = 0L
                        main.removeCallbacks(repeat)
                        if (repeatText != null) main.postDelayed(repeat, 3_000L)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { finished() }
                })
                pending?.let { speakNow(it) }
                pending = null
            } else {
                tts?.shutdown()
                tts = null   // try again on the next call
                finished()
            }
        }
    }

    fun announce(context: Context, text: String) {
        busyUntil = System.currentTimeMillis() + 5_000L
        main.removeCallbacks(repeat)
        repeatText = text
        repeatUntil = System.currentTimeMillis() + 90_000L
        watchForLift(context)
        lowerRinger(context)
        val app = context.applicationContext
        main.postDelayed({ restoreRinger(app) }, 90_000L)
        if (ready) speakNow(text) else { pending = text; warmUp(context) }
    }

    fun stop() {
        pending = null
        repeatText = null
        main.removeCallbacks(repeat)
        finished()
        tts?.stop()
    }

    private fun speakNow(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "caller_announce")
    }
}

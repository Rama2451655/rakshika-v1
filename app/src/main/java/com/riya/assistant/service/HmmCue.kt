package com.riya.assistant.service

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * The instant "Hmm?" answer when the wake name is heard.
 *
 * It is synthesised (a short, soft, nasal hum that rises a little), so it plays in a few milliseconds with no
 * speech-engine start-up delay, no file and no internet. It is generated once and kept in memory.
 */
object HmmCue {
    private const val RATE = 22_050
    @Volatile private var pcm: ShortArray? = null
    @Volatile private var lastPlayedAt = 0L

    private fun build(): ShortArray {
        val seconds = 0.42
        val n = (RATE * seconds).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i / n.toDouble()
            val f0 = 330.0 + 130.0 * t                       // gentle rise, like a questioning "hmm?"
            phase += 2.0 * PI * f0 / RATE
            var v = 0.0
            for (k in 1..14) {
                val f = f0 * k
                // nasal murmur: strong energy around 250 Hz, a little around 1 kHz, little above
                val w = exp(-((f - 500.0) * (f - 500.0)) / (2 * 300.0 * 300.0)) +
                    0.18 * exp(-((f - 1400.0) * (f - 1400.0)) / (2 * 300.0 * 300.0))
                v += w * sin(k * phase) / k.toDouble().coerceAtLeast(1.0).let { Math.pow(it, 0.35) }
            }
            val attack = min(1.0, i / (RATE * 0.045))
            val release = min(1.0, (n - i) / (RATE * 0.13))
            val vibrato = 1.0 + 0.04 * sin(2.0 * PI * 5.5 * i / RATE)
            out[i] = (v * 0.55 * attack * release * vibrato * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    @Volatile private var hmmTrack: android.media.AudioTrack? = null
    @Volatile private var ackTrack: android.media.AudioTrack? = null
    @Volatile private var ackPcm: ShortArray? = null
    @Volatile private var lastAckAt = 0L

    private fun buildAck(): ShortArray {
        val n = (RATE * 0.10).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i / n.toDouble()
            phase += 2.0 * PI * (520.0 + 150.0 * t) / RATE      // a soft rising "mm-hm" blip
            val env = min(1.0, i / (RATE * 0.012)) * min(1.0, (n - i) / (RATE * 0.05))
            out[i] = (sin(phase) * 0.22 * env * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun makeTrack(data: ShortArray): android.media.AudioTrack =
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(data.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build().also { it.write(data, 0, data.size) }

    /** Builds the sounds AND their audio tracks ahead of time, so the first "Meghana" plays within a few milliseconds. */
    fun prepare() {
        if (hmmTrack != null && ackTrack != null) return
        Thread({
            runCatching {
                val h = pcm ?: build().also { pcm = it }
                if (hmmTrack == null) hmmTrack = makeTrack(h)
                val a = ackPcm ?: buildAck().also { ackPcm = it }
                if (ackTrack == null) ackTrack = makeTrack(a)
            }
        }, "MeghanaHmmPrep").start()
    }

    private fun replay(t: android.media.AudioTrack?): Boolean = runCatching {
        if (t == null) return false
        t.stop()
        t.reloadStaticData()
        t.play()
        true
    }.getOrDefault(false)

    /** Short soft blip: "I heard your question, working on it". Instant feedback while the answer is being fetched. */
    fun playAck() {
        val now = System.currentTimeMillis()
        if (now - lastAckAt < 500L) return
        lastAckAt = now
        if (!replay(ackTrack)) prepare()
    }

    /** Plays the hum on its own thread; never blocks the caller. Repeated triggers within 700 ms are ignored. */
    fun play() {
        val now = System.currentTimeMillis()
        if (now - lastPlayedAt < 700L) return
        lastPlayedAt = now
        Thread({
            runCatching {
                val data = pcm ?: build().also { pcm = it }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(data.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(data, 0, data.size)
                track.play()
                Thread.sleep(550L)
                runCatching { track.stop() }
                track.release()
            }
        }, "MeghanaHmm").start()
    }
}

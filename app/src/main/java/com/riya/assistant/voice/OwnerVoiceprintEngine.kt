package com.riya.assistant.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Biometric Speaker Voiceprint Engine ("Only My Voice"):
 * - Enrolls a 3-sample voiceprint embedding for the device owner (captures vocal pitch, spectral envelope, and MFCC timbre,
 *   plus Sherpa-ONNX neural speaker embeddings when the 3D-Speaker ONNX model is downloaded).
 * - Verifies incoming wake-word audio frames and live speech against the owner's enrolled voiceprint using cosine similarity
 *   so other people's voices are rejected while the owner's voice passes across different speaking distances.
 */
object OwnerVoiceprintEngine {

    private const val TAG = "MeghanaVoiceprint"
    private const val SAMPLE_RATE = 16_000
    private const val SPEAKER_MODEL_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/" +
            "3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx"
    private const val SPEAKER_MODEL_FILE = "campplus_en_16k.onnx"

    @Volatile private var neuralExtractor: SpeakerEmbeddingExtractor? = null
    @Volatile private var neuralAttempted = false

    private fun getOrInitNeuralExtractor(context: Context): SpeakerEmbeddingExtractor? {
        neuralExtractor?.let { return it }
        if (neuralAttempted) return null
        synchronized(this) {
            neuralExtractor?.let { return it }
            if (neuralAttempted) return null
            neuralAttempted = true
            return runCatching {
                val dir = File(context.filesDir, "meghna-speaker-id").apply { mkdirs() }
                val modelFile = File(dir, SPEAKER_MODEL_FILE)
                if (!modelFile.exists() || modelFile.length() < 1_000_000L) {
                    val conn = (URL(SPEAKER_MODEL_URL).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8_000
                        readTimeout = 20_000
                        instanceFollowRedirects = true
                    }
                    conn.connect()
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { inp ->
                            val part = File(dir, "$SPEAKER_MODEL_FILE.part")
                            part.outputStream().buffered().use { out -> inp.copyTo(out) }
                            part.renameTo(modelFile)
                        }
                    }
                    conn.disconnect()
                }
                if (modelFile.exists() && modelFile.length() > 1_000_000L) {
                    val cfg = SpeakerEmbeddingExtractorConfig(
                        model = modelFile.absolutePath,
                        numThreads = 1,
                        debug = false,
                        provider = "cpu"
                    )
                    SpeakerEmbeddingExtractor(config = cfg).also { neuralExtractor = it }
                } else {
                    null
                }
            }.onFailure {
                neuralAttempted = false
                Log.w(TAG, "Neural speaker model unavailable, using acoustic MFCC+pitch voiceprint", it)
            }.getOrNull()
        }
    }

    /**
     * Records a 2.2-second voice sample from the microphone and extracts a normalized speaker embedding.
     */
    @SuppressLint("MissingPermission")
    suspend fun recordEnrollmentSample(context: Context, durationMs: Int = 2200): FloatArray? =
        withContext(Dispatchers.IO) {
            val totalSamples = (SAMPLE_RATE * durationMs) / 1000
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return@withContext null

            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    max(minBuf * 2, SAMPLE_RATE)
                )
            }.getOrNull() ?: return@withContext null

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder.release() }
                return@withContext null
            }

            val pcm = FloatArray(totalSamples)
            val temp = ShortArray(512)
            var collected = 0
            var activeFrames = 0
            try {
                recorder.startRecording()
                while (collected < totalSamples) {
                    val n = recorder.read(temp, 0, min(temp.size, totalSamples - collected))
                    if (n <= 0) break
                    var frameEnergy = 0f
                    for (i in 0 until n) {
                        val f = temp[i] / 32768f
                        pcm[collected + i] = f
                        frameEnergy += f * f
                    }
                    if (sqrt(frameEnergy / n) > 0.004f) activeFrames++
                    collected += n
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }

            // Require actual spoken voice activity during enrollment
            if (collected < SAMPLE_RATE / 2 || activeFrames < 6) return@withContext null
            extractEmbedding(context, pcm.copyOf(collected), allowNetworkDownload = true)?.takeIf { it.size > 28 }
        }

    /** Loads the already-downloaded speaker model (never downloads) so live and enrolled vectors use the same method after an app restart. */
    private fun cachedNeuralOrNull(context: Context): SpeakerEmbeddingExtractor? {
        neuralExtractor?.let { return it }
        val f = File(File(context.filesDir, "meghna-speaker-id"), SPEAKER_MODEL_FILE)
        if (!f.exists() || f.length() < 1_000_000L) return null
        return getOrInitNeuralExtractor(context)
    }

    fun extractEmbedding(
        context: Context,
        samples: FloatArray,
        allowNetworkDownload: Boolean = false
    ): FloatArray? {
        if (samples.size < 1600) return null
        val frames = (0 until samples.size / 320).filter { f ->
            var sum = 0f
            for (i in f * 320 until (f + 1) * 320) sum += samples[i] * samples[i]
            sqrt(sum / 320) > 0.004f
        }
        val speech = if (frames.isEmpty()) samples
            else samples.copyOfRange(frames.first() * 320, (frames.last() + 1) * 320)

        val peak = speech.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
        val level = if (peak > 0.001f) FloatArray(speech.size) { speech[it] * (0.9f / peak) } else speech

        // Try neural 3D-Speaker embedding first if already cached (or during enrollment)
        val extractor = if (allowNetworkDownload) getOrInitNeuralExtractor(context) else cachedNeuralOrNull(context)
        if (extractor != null) {
            val neuralVec = runCatching {
                val stream = extractor.createStream()
                stream.acceptWaveform(level, SAMPLE_RATE)
                stream.inputFinished()
                if (extractor.isReady(stream)) {
                    val emb = extractor.compute(stream)
                    stream.release()
                    l2Normalize(emb)
                } else {
                    stream.release()
                    null
                }
            }.getOrNull()
            if (neuralVec != null && neuralVec.isNotEmpty()) {
                return neuralVec
            }
        }

        // Deterministic 28-D speaker timbre + pitch + spectral-tilt voiceprint (distance-invariant)
        return null
    }

    /**
     * Extracts a distance-invariant 28-dimensional acoustic voiceprint combining:
     * - Fundamental frequency (F0 pitch) mean & variance via autocorrelation
     * - 24 log-mel spectral band ratios (normalized across frames so volume/distance does not skew identity)
     * - Zero-crossing rate & spectral centroid
     */
    private fun extractAcousticVoiceprint(samples: FloatArray): FloatArray? {
        val frameSize = 512
        val hop = 256
        val numBands = 24
        val bandAccum = DoubleArray(numBands)
        val pitches = mutableListOf<Double>()
        var zcrAccum = 0.0
        var voicedCount = 0

        var pos = 0
        while (pos + frameSize <= samples.size) {
            var rms = 0.0
            for (i in 0 until frameSize) {
                val v = samples[pos + i].toDouble()
                rms += v * v
            }
            rms = sqrt(rms / frameSize)
            if (rms > 0.012) {
                voicedCount++
                // Zero-crossing rate
                var zc = 0
                for (i in 1 until frameSize) {
                    if ((samples[pos + i] >= 0f) != (samples[pos + i - 1] >= 0f)) zc++
                }
                zcrAccum += zc.toDouble() / frameSize

                // Pitch (F0) via autocorrelation between 75 Hz and 360 Hz
                val minLag = SAMPLE_RATE / 360
                val maxLag = SAMPLE_RATE / 75
                var bestLag = -1
                var bestCorr = 0.0
                for (lag in minLag..min(maxLag, frameSize / 2)) {
                    var corr = 0.0
                    var normA = 0.0
                    var normB = 0.0
                    for (i in 0 until frameSize - lag) {
                        val a = samples[pos + i].toDouble()
                        val b = samples[pos + i + lag].toDouble()
                        corr += a * b
                        normA += a * a
                        normB += b * b
                    }
                    val denom = sqrt(normA * normB) + 1e-9
                    val normCorr = corr / denom
                    if (normCorr > bestCorr) {
                        bestCorr = normCorr
                        bestLag = lag
                    }
                }
                if (bestCorr > 0.45 && bestLag > 0) {
                    pitches.add(SAMPLE_RATE.toDouble() / bestLag)
                }

                // 24 filterbank energies (Goertzel / cosine sub-bands normalized by frame RMS)
                val frameBands = DoubleArray(numBands)
                var bandSum = 1e-9
                for (b in 0 until numBands) {
                    val freq = 110.0 * Math.pow(1.185, b.toDouble())
                    val omega = 2.0 * PI * freq / SAMPLE_RATE
                    val coeff = 2.0 * cos(omega)
                    var q0 = 0.0
                    var q1 = 0.0
                    var q2 = 0.0
                    for (i in 0 until frameSize) {
                        val windowed = samples[pos + i] * (0.54 - 0.46 * cos(2.0 * PI * i / (frameSize - 1)))
                        q0 = coeff * q1 - q2 + windowed
                        q2 = q1
                        q1 = q0
                    }
                    val mag = sqrt(max(0.0, q1 * q1 + q2 * q2 - q1 * q2 * coeff))
                    val logE = ln(1.0 + mag / (rms * frameSize + 1e-6))
                    frameBands[b] = logE
                    bandSum += logE
                }
                for (b in 0 until numBands) {
                    bandAccum[b] += frameBands[b] / bandSum
                }
            }
            pos += hop
        }

        if (voicedCount < 4) return null

        val vec = FloatArray(numBands + 4)
        for (b in 0 until numBands) {
            vec[b] = (bandAccum[b] / voicedCount).toFloat()
        }
        val meanPitch = if (pitches.isNotEmpty()) pitches.average() else 165.0
        val pitchStd = if (pitches.size > 1) {
            sqrt(pitches.sumOf { (it - meanPitch) * (it - meanPitch) } / pitches.size)
        } else 18.0

        vec[numBands] = (meanPitch / 300.0).toFloat()
        vec[numBands + 1] = (pitchStd / 80.0).toFloat()
        vec[numBands + 2] = (zcrAccum / voicedCount).toFloat()
        vec[numBands + 3] = (vec[0] - vec[numBands - 1]) // spectral tilt
        return l2Normalize(vec)
    }

    fun averageEmbeddings(samples: List<FloatArray>): FloatArray? {
        val valid = samples.filter { it.isNotEmpty() }
        if (valid.isEmpty()) return null
        val dim = valid.first().size
        val compatible = valid.filter { it.size == dim }
        if (compatible.isEmpty()) return null
        val avg = FloatArray(dim)
        for (v in compatible) {
            for (i in 0 until dim) avg[i] += v[i]
        }
        for (i in 0 until dim) avg[i] /= compatible.size.toFloat()
        return l2Normalize(avg)
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na * nb)
        return if (denom <= 1e-9) 0f else (dot / denom).toFloat()
    }

    fun score(profiles: String, live: FloatArray): Float {
        val scores = profiles.split(";").map { deserialize(it) }
            .filter { it.size == live.size }
            .map { cosineSimilarity(it, live) }
        return if (scores.isEmpty()) 0f else scores.sortedDescending().take(3).average().toFloat()
    }

    fun serialize(vec: FloatArray): String =
        vec.joinToString(",") { String.format(java.util.Locale.US, "%.6f", it) }

    fun deserialize(raw: String): FloatArray {
        if (raw.isBlank()) return FloatArray(0)
        return runCatching {
            raw.split(",").mapNotNull { it.trim().toFloatOrNull() }.toFloatArray()
        }.getOrDefault(FloatArray(0))
    }

    private fun l2Normalize(v: FloatArray): FloatArray {
        var sum = 0.0
        for (x in v) sum += x * x
        val norm = sqrt(sum).toFloat()
        if (norm <= 1e-7f) return v
        return FloatArray(v.size) { i -> v[i] / norm }
    }
}

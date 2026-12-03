package dev.securemessenger.data.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

data class RecordedVoice(
    val file: File,
    val mimeType: String,
    val durationMs: Long,
    val waveform: List<Int>,
)

internal fun downsampleWaveform(samples: List<Int>, maximumBars: Int = 48): List<Int> {
    if (samples.isEmpty()) return List(maximumBars) { 4 }
    if (samples.size <= maximumBars) return samples.map { it.coerceIn(4, 100) }
    return (0 until maximumBars).map { bar ->
        val start = bar * samples.size / maximumBars
        val end = ((bar + 1) * samples.size / maximumBars).coerceAtLeast(start + 1)
        samples.subList(start, end.coerceAtMost(samples.size)).max().coerceIn(4, 100)
    }
}

@Singleton
class VoiceRecordingRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var recorder: MediaRecorder? = null
    private var output: File? = null
    private var mimeType: String? = null
    private var startedAt = 0L
    private val amplitudes = mutableListOf<Int>()
    private val sampler = Executors.newSingleThreadScheduledExecutor()
    private var samplingTask: ScheduledFuture<*>? = null

    val isRecording: Boolean
        get() = recorder != null

    fun start() {
        check(recorder == null) { "Voice recording is already active" }
        amplitudes.clear()
        startedAt = System.currentTimeMillis()
        val opus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val file = File(context.cacheDir, "voice/${UUID.randomUUID()}.${if (opus) "ogg" else "m4a"}")
        file.parentFile?.mkdirs()
        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        try {
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                if (opus) {
                    setOutputFormat(MediaRecorder.OutputFormat.OGG)
                    setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
                } else {
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                }
                setOutputFile(file)
                prepare()
                start()
            }
            output = file
            mimeType = if (opus) "audio/ogg" else "audio/mp4"
            recorder = mediaRecorder
            samplingTask = sampler.scheduleWithFixedDelay({
                val amplitude = runCatching { mediaRecorder.maxAmplitude }.getOrDefault(0)
                val normalized = (sqrt(amplitude.coerceIn(0, 32767) / 32767.0) * 100).toInt()
                synchronized(amplitudes) { amplitudes += normalized }
            }, 100, 100, TimeUnit.MILLISECONDS)
        } catch (error: Throwable) {
            samplingTask?.cancel(true)
            samplingTask = null
            mediaRecorder.release()
            file.delete()
            throw error
        }
    }

    fun stop(): RecordedVoice {
        val current = recorder ?: error("No active voice recording")
        val file = output ?: error("Voice output is missing")
        val mime = mimeType ?: error("Voice MIME type is missing")
        val duration = (System.currentTimeMillis() - startedAt).coerceAtLeast(1)
        samplingTask?.cancel(true)
        samplingTask = null
        val waveform = synchronized(amplitudes) { downsampleWaveform(amplitudes.toList()) }
        try {
            current.stop()
        } catch (error: Throwable) {
            file.delete()
            throw error
        } finally {
            current.release()
            recorder = null
            output = null
            mimeType = null
        }
        return RecordedVoice(file, mime, duration, waveform)
    }

    fun cancel() {
        samplingTask?.cancel(true)
        samplingTask = null
        val current = recorder
        val file = output
        try {
            current?.stop()
        } catch (_: Exception) {
        } finally {
            current?.release()
            recorder = null
            output = null
            mimeType = null
        }
        file?.delete()
    }
}

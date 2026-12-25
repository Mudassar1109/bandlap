package online.bandlap.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Local mono PCM16 recorder and WAV player.
 * Echo cancellation and noise suppression are enabled when available to reduce
 * playback leaking from the device speaker into the microphone. Android may still
 * apply vendor audio policy when another app is playing audio.
 */
class AudioEngine(private val context: Context) {
    companion object {
        const val SAMPLE_RATE = 44_100
        private const val HEADER_BYTES = 44
    }

    private val recordingsDir = File(context.filesDir, "recordings").apply { mkdirs() }
    private val recording = AtomicBoolean(false)
    private val playing = AtomicBoolean(false)

    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var recordWorker: Thread? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var playbackWorker: Thread? = null
    @Volatile private var latestFile: File? = null
    @Volatile private var playbackBytesWritten: Long = 0L
    @Volatile private var playbackDataLength: Long = 0L

    fun isRecording() = recording.get()
    fun isPlaying() = playing.get()

    fun playbackPositionMs(): Long = playbackBytesWritten * 1000L / (SAMPLE_RATE * 2L)

    fun playbackDurationMs(): Long = playbackDataLength * 1000L / (SAMPLE_RATE * 2L)

    fun lastRecording(): File? {
        val current = latestFile?.takeIf { it.exists() && it.length() > HEADER_BYTES }
        if (current != null) return current
        return recordingsDir.listFiles { file -> file.isFile && file.extension.equals("wav", true) }
            ?.filter { it.length() > HEADER_BYTES }
            ?.maxByOrNull { it.lastModified() }
            ?.also { latestFile = it }
    }

    @Synchronized
    fun startRecording(): File {
        check(!recording.get()) { "Recording is already running." }
        stopPlayback()

        val minBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBytes > 0) { "Microphone format is not supported on this device." }

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val supportsUnprocessed = audioManager.getProperty(
            android.media.AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED
        ) == "true"
        val source = if (supportsUnprocessed) {
            MediaRecorder.AudioSource.UNPROCESSED
        } else {
            MediaRecorder.AudioSource.MIC
        }

        val recorder = AudioRecord(
            source,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBytes * 2, 16_384)
        )
        check(recorder.state == AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            "Could not initialize microphone."
        }

        // Reduce speaker-to-microphone echo when another app is playing audio.
        runCatching { AcousticEchoCanceler.create(recorder.audioSessionId)?.enabled = true }
        runCatching { NoiseSuppressor.create(recorder.audioSessionId)?.enabled = true }
        runCatching { AutomaticGainControl.create(recorder.audioSessionId)?.enabled = false }

        val file = File(recordingsDir, "take-${System.currentTimeMillis()}.wav")
        RandomAccessFile(file, "rw").use { it.setLength(0); it.write(ByteArray(HEADER_BYTES)) }

        audioRecord = recorder
        latestFile = file
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
            recorder.release()
            audioRecord = null
            "Microphone did not enter recording state."
        }
        recording.set(true)

        recordWorker = thread(name = "Bandlap-Recorder") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            RandomAccessFile(file, "rw").use { output ->
                output.seek(HEADER_BYTES.toLong())
                val samples = ShortArray(maxOf(1024, minBytes / 2))
                val pcmBytes = ByteArray(samples.size * 2)
                while (recording.get()) {
                    val count = recorder.read(samples, 0, samples.size, AudioRecord.READ_BLOCKING)
                    if (count > 0) {
                        for (i in 0 until count) {
                            val sample = samples[i].toInt()
                            pcmBytes[i * 2] = (sample and 0xff).toByte()
                            pcmBytes[i * 2 + 1] = ((sample ushr 8) and 0xff).toByte()
                        }
                        output.write(pcmBytes, 0, count * 2)
                    } else if (count < 0) {
                        recording.set(false)
                    }
                }
                val dataLength = (output.length() - HEADER_BYTES).coerceAtLeast(0).toInt()
                output.seek(0)
                writeWavHeader(output, dataLength)
            }
        }
        return file
    }

    @Synchronized
    fun stopRecording(): File? {
        if (recording.getAndSet(false)) {
            runCatching { audioRecord?.stop() }
            runCatching { recordWorker?.join(2_000) }
            runCatching { audioRecord?.release() }
            audioRecord = null
            recordWorker = null
        }
        val completed = lastRecording()
        if (completed != null) runCatching { normalizeRecordingForPlayback(completed) }
        return completed
    }

    /**
     * Raise quiet takes to a practical peak level after recording has stopped.
     * This changes the saved PCM WAV; background noise is raised too, so the
     * bounded gain avoids extreme amplification.
     */
    private fun normalizeRecordingForPlayback(file: File) {
        val dataBytes = (file.length() - HEADER_BYTES).coerceAtLeast(0L)
        if (dataBytes < 2L) return
        var peak = 0
        RandomAccessFile(file, "r").use { input ->
            input.seek(HEADER_BYTES.toLong())
            val buffer = ByteArray(16 * 1024)
            var remaining = dataBytes
            while (remaining >= 2L) {
                val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (count < 2) break
                var index = 0
                while (index + 1 < count) {
                    val sample = ((buffer[index + 1].toInt() shl 8) or (buffer[index].toInt() and 0xff)).toShort().toInt()
                    peak = maxOf(peak, kotlin.math.abs(sample))
                    index += 2
                }
                remaining -= count
            }
        }
        if (peak < 16) return
        val gain = (26_000f / peak.toFloat()).coerceIn(1f, 8f)
        if (gain <= 1.01f) return
        RandomAccessFile(file, "rw").use { output ->
            output.seek(HEADER_BYTES.toLong())
            val buffer = ByteArray(16 * 1024)
            var remaining = dataBytes
            while (remaining >= 2L) {
                val count = output.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (count < 2) break
                var index = 0
                while (index + 1 < count) {
                    val sample = ((buffer[index + 1].toInt() shl 8) or (buffer[index].toInt() and 0xff)).toShort().toInt()
                    val amplified = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    buffer[index] = (amplified and 0xff).toByte()
                    buffer[index + 1] = ((amplified shr 8) and 0xff).toByte()
                    index += 2
                }
                output.seek(output.filePointer - count)
                output.write(buffer, 0, count)
                remaining -= count
            }
        }
    }

    @Synchronized
    fun startPlayback(): Boolean {
        val file = lastRecording() ?: return false
        stopRecording()
        stopPlayback()
        val dataLength = (file.length() - HEADER_BYTES).toInt().coerceAtLeast(0)
        if (dataLength == 0) return false

        val minBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBytes <= 0) return false

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBytes, 8192))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return false
        }

        audioTrack = track
        track.setVolume(1.0f)
        playing.set(true)
        playbackWorker = thread(name = "Bandlap-Player") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            try {
                RandomAccessFile(file, "r").use { input ->
                    input.seek(HEADER_BYTES.toLong())
                    val buffer = ByteArray(8192)
                    var remaining = dataLength
                    var totalWritten = 0L
                    track.play()
                    while (playing.get() && remaining > 0) {
                        val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                        if (count <= 0) break
                        var offset = 0
                        while (playing.get() && offset < count) {
                            val written = track.write(buffer, offset, count - offset, AudioTrack.WRITE_BLOCKING)
                            if (written <= 0) break
                            offset += written
                            totalWritten += written
                            playbackBytesWritten = totalWritten
                        }
                        remaining -= count
                    }
                }
            } finally {
                playing.set(false)
                runCatching { if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop() }
                runCatching { track.release() }
                if (audioTrack === track) audioTrack = null
            }
        }
        return true
    }

    @Synchronized
    fun stopPlayback() {
        playing.set(false)
        val track = audioTrack
        runCatching { if (track?.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop() }
        runCatching { track?.flush() }
        val worker = playbackWorker
        if (worker != null && worker !== Thread.currentThread()) {
            runCatching { worker.join(1_500) }
        }
        // The playback worker owns and releases its AudioTrack. Only release here
        // if the worker never started.
        if (worker == null && track != null) runCatching { track.release() }
        audioTrack = null
        playbackWorker = null
    }

    fun release() {
        stopRecording()
        stopPlayback()
    }

    private fun writeWavHeader(file: RandomAccessFile, dataLength: Int) {
        val byteRate = SAMPLE_RATE * 2
        file.writeBytes("RIFF")
        file.writeIntLe(dataLength + 36)
        file.writeBytes("WAVEfmt ")
        file.writeIntLe(16)
        file.writeShortLe(1)
        file.writeShortLe(1)
        file.writeIntLe(SAMPLE_RATE)
        file.writeIntLe(byteRate)
        file.writeShortLe(2)
        file.writeShortLe(16)
        file.writeBytes("data")
        file.writeIntLe(dataLength)
    }

    private fun RandomAccessFile.writeIntLe(value: Int) {
        write(value and 0xff)
        write((value ushr 8) and 0xff)
        write((value ushr 16) and 0xff)
        write((value ushr 24) and 0xff)
    }

    private fun RandomAccessFile.writeShortLe(value: Int) {
        write(value and 0xff)
        write((value ushr 8) and 0xff)
    }
}

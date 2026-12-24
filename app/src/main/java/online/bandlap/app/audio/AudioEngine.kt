package online.bandlap.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Process
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Local mono PCM16 recorder and WAV player.
 * This is the first functional audio milestone, not the final multitrack engine.
 */
class AudioEngine(context: Context) {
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

    fun isRecording() = recording.get()
    fun isPlaying() = playing.get()
    fun lastRecording(): File? = latestFile?.takeIf { it.exists() && it.length() > HEADER_BYTES }

    @Synchronized
    fun startRecording(): File {
        check(!recording.get()) { "Recording is already running." }
        stopPlayback()

        val minBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBytes > 0) { "Microphone format is not supported on this device." }

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBytes * 2, 16_384)
        )
        check(recorder.state == AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            "Could not initialize microphone."
        }

        val file = File(recordingsDir, "take-${System.currentTimeMillis()}.wav")
        RandomAccessFile(file, "rw").use { it.setLength(0); it.write(ByteArray(HEADER_BYTES)) }

        audioRecord = recorder
        latestFile = file
        recording.set(true)
        recorder.startRecording()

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
            audioRecord?.release()
            audioRecord = null
            recordWorker = null
        }
        return lastRecording()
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
        playing.set(true)
        playbackWorker = thread(name = "Bandlap-Player") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            RandomAccessFile(file, "r").use { input ->
                input.seek(HEADER_BYTES.toLong())
                val buffer = ByteArray(8192)
                var remaining = dataLength
                track.play()
                while (playing.get() && remaining > 0) {
                    val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                    if (count <= 0) break
                    var offset = 0
                    while (playing.get() && offset < count) {
                        val written = track.write(buffer, offset, count - offset, AudioTrack.WRITE_BLOCKING)
                        if (written <= 0) break
                        offset += written
                    }
                    remaining -= count
                }
            }
            playing.set(false)
            runCatching { track.stop() }
            track.release()
            if (audioTrack === track) audioTrack = null
        }
        return true
    }

    @Synchronized
    fun stopPlayback() {
        playing.set(false)
        runCatching { audioTrack?.pause() }
        runCatching { audioTrack?.flush() }
        runCatching { playbackWorker?.join(1_000) }
        audioTrack?.let { runCatching { it.release() } }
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

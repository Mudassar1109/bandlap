package online.bandlap.app.audio

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.max

/**
 * Reads the PCM16 mono payload of a Bandlap WAV take and calculates normalized
 * peak amplitudes for a timeline waveform. Analysis runs off the audio thread.
 */
object WaveformAnalyzer {
    private const val WAV_HEADER_BYTES = 44L

    fun peaks(file: File, bars: Int = 180): List<Float> {
        require(bars > 0) { "bars must be greater than zero" }
        if (!file.exists() || file.length() <= WAV_HEADER_BYTES) return emptyList()

        RandomAccessFile(file, "r").use { input ->
            val dataBytes = file.length() - WAV_HEADER_BYTES
            val sampleCount = (dataBytes / 2L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            if (sampleCount == 0) return emptyList()

            val result = ArrayList<Float>(minOf(bars, sampleCount))
            val samplesPerBar = max(1, (sampleCount + bars - 1) / bars)
            input.seek(WAV_HEADER_BYTES)

            var consumed = 0
            while (consumed < sampleCount && result.size < bars) {
                val count = minOf(samplesPerBar, sampleCount - consumed)
                var peak = 0
                repeat(count) {
                    val lo = input.read()
                    val hi = input.read()
                    if (lo < 0 || hi < 0) return@repeat
                    val value = ((hi shl 8) or lo).toShort().toInt()
                    peak = max(peak, abs(value))
                }
                result.add((peak / 32768f).coerceIn(0f, 1f))
                consumed += count
            }
            val maximum = result.maxOrNull() ?: 0f
            if (maximum <= 0.0005f) return result
            // Scale the visible waveform to the take's own peak so quiet recordings remain readable.
            return result.map { (it / maximum).coerceIn(0f, 1f) }
        }
    }
}

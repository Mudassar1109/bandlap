package online.bandlap.app.audio

import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

/**
 * Editing primitives for Bandlap's canonical PCM16 mono 44.1 kHz WAV files.
 * Every operation writes a new file; the source take is never overwritten.
 */
object WavEditor {
    private const val HEADER_BYTES = 44
    private const val BYTES_PER_SAMPLE = 2
    private const val SAMPLE_RATE = 44_100
    private const val MAX_DATA_BYTES = Int.MAX_VALUE - HEADER_BYTES

    data class Info(val dataBytes: Int, val durationMs: Long) {
        val durationSamples: Long get() = dataBytes.toLong() / BYTES_PER_SAMPLE
    }

    fun inspect(source: File): Info {
        RandomAccessFile(source, "r").use { input ->
            require(input.length() >= HEADER_BYTES) { "File is too small to be a WAV audio file." }
            val header = ByteArray(HEADER_BYTES)
            input.readFully(header)
            require(String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(header, 8, 4, Charsets.US_ASCII) == "WAVE" &&
                String(header, 12, 4, Charsets.US_ASCII) == "fmt " &&
                String(header, 36, 4, Charsets.US_ASCII) == "data") {
                "Only standard PCM WAV files are supported in this editor."
            }
            require(u16(header, 20) == 1 && u16(header, 22) == 1 &&
                u32(header, 24) == SAMPLE_RATE.toLong() &&
                u16(header, 34) == 16) {
                "This WAV must be PCM16, mono, 44.1 kHz."
            }
            val dataBytes = minOf(u32(header, 40), input.length() - HEADER_BYTES).toInt()
            require(dataBytes >= BYTES_PER_SAMPLE) { "WAV contains no audio samples." }
            val aligned = dataBytes - dataBytes % BYTES_PER_SAMPLE
            return Info(aligned, aligned.toLong() * 1000L / (SAMPLE_RATE * BYTES_PER_SAMPLE))
        }
    }

    fun trim(source: File, output: File, startMs: Long, endMs: Long): File {
        val info = inspect(source)
        val start = msToByte(startMs, info.dataBytes)
        val end = msToByte(endMs, info.dataBytes)
        require(end > start) { "Trim end must be after trim start." }
        copyRange(source, output, start, end - start)
        return output
    }

    fun split(source: File, splitAtMs: Long, left: File, right: File): Pair<File, File> {
        val info = inspect(source)
        val split = msToByte(splitAtMs, info.dataBytes)
        require(split > 0 && split < info.dataBytes) { "Split point must be inside the audio." }
        copyRange(source, left, 0, split)
        copyRange(source, right, split, info.dataBytes - split)
        return left to right
    }

    fun duplicate(source: File, output: File): File {
        val info = inspect(source)
        copyRange(source, output, 0, info.dataBytes)
        return output
    }

    fun concatenate(first: File, second: File, output: File): File {
        val a = inspect(first)
        val b = inspect(second)
        require(a.dataBytes.toLong() + b.dataBytes <= MAX_DATA_BYTES) { "Combined WAV is too large." }
        RandomAccessFile(output, "rw").use { out ->
            out.setLength(0)
            out.write(ByteArray(HEADER_BYTES))
            appendPayload(first, out, a.dataBytes)
            appendPayload(second, out, b.dataBytes)
            val dataLength = (out.length() - HEADER_BYTES).toInt()
            out.seek(0)
            writeHeader(out, dataLength)
        }
        return output
    }

    fun paste(source: File, clip: File, output: File, atMs: Long): File {
        val sourceInfo = inspect(source)
        val clipInfo = inspect(clip)
        val position = msToByte(atMs, sourceInfo.dataBytes)
        require(sourceInfo.dataBytes.toLong() + clipInfo.dataBytes <= MAX_DATA_BYTES) { "Pasted WAV is too large." }
        RandomAccessFile(output, "rw").use { out ->
            out.setLength(0)
            out.write(ByteArray(HEADER_BYTES))
            appendRange(source, out, 0, position)
            appendPayload(clip, out, clipInfo.dataBytes)
            appendRange(source, out, position, sourceInfo.dataBytes - position)
            val dataLength = (out.length() - HEADER_BYTES).toInt()
            out.seek(0)
            writeHeader(out, dataLength)
        }
        return output
    }

    private fun msToByte(ms: Long, dataBytes: Int): Int {
        require(ms >= 0) { "Time cannot be negative." }
        val sample = ms * SAMPLE_RATE / 1000L
        return minOf(sample * BYTES_PER_SAMPLE, dataBytes.toLong()).toInt() and -2
    }

    private fun copyRange(source: File, output: File, offset: Int, length: Int) {
        RandomAccessFile(output, "rw").use { out ->
            out.setLength(0)
            out.write(ByteArray(HEADER_BYTES))
            RandomAccessFile(source, "r").use { input ->
                input.seek(HEADER_BYTES.toLong() + offset)
                transfer(input, out, length)
            }
            out.seek(0)
            writeHeader(out, length)
        }
    }

    private fun appendPayload(source: File, output: RandomAccessFile, length: Int) =
        appendRange(source, output, 0, length)

    private fun appendRange(source: File, output: RandomAccessFile, offset: Int, length: Int) {
        RandomAccessFile(source, "r").use { input ->
            input.seek(HEADER_BYTES.toLong() + offset)
            transfer(input, output, length)
        }
    }

    private fun transfer(input: RandomAccessFile, output: RandomAccessFile, length: Int) {
        val buffer = ByteArray(64 * 1024)
        var remaining = length
        while (remaining > 0) {
            val count = input.read(buffer, 0, minOf(buffer.size, remaining))
            require(count > 0) { "Unexpected end of WAV data." }
            output.write(buffer, 0, count)
            remaining -= count
        }
    }

    private fun writeHeader(file: RandomAccessFile, dataLength: Int) {
        file.writeBytes("RIFF")
        file.writeIntLe(dataLength + 36)
        file.writeBytes("WAVEfmt ")
        file.writeIntLe(16)
        file.writeShortLe(1)
        file.writeShortLe(1)
        file.writeIntLe(SAMPLE_RATE)
        file.writeIntLe(SAMPLE_RATE * BYTES_PER_SAMPLE)
        file.writeShortLe(BYTES_PER_SAMPLE)
        file.writeShortLe(16)
        file.writeBytes("data")
        file.writeIntLe(dataLength)
    }

    private fun u16(bytes: ByteArray, at: Int) =
        (bytes[at].toInt() and 0xff) or ((bytes[at + 1].toInt() and 0xff) shl 8)

    private fun u32(bytes: ByteArray, at: Int): Long =
        (bytes[at].toLong() and 0xff) or
            ((bytes[at + 1].toLong() and 0xff) shl 8) or
            ((bytes[at + 2].toLong() and 0xff) shl 16) or
            ((bytes[at + 3].toLong() and 0xff) shl 24)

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

package online.bandlap.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

class WavEditorTest {
    private fun wav(samples: IntArray): File {
        val file = File.createTempFile("bandlap-test-", ".wav")
        RandomAccessFile(file, "rw").use { out ->
            out.writeBytes("RIFF")
            out.writeIntLe(samples.size * 2 + 36)
            out.writeBytes("WAVEfmt ")
            out.writeIntLe(16)
            out.writeShortLe(1)
            out.writeShortLe(1)
            out.writeIntLe(44_100)
            out.writeIntLe(88_200)
            out.writeShortLe(2)
            out.writeShortLe(16)
            out.writeBytes("data")
            out.writeIntLe(samples.size * 2)
            samples.forEach { out.writeShortLe(it) }
        }
        return file
    }

    @Test fun trimKeepsRequestedDuration() {
        val source = wav(IntArray(44_100) { it })
        val output = File.createTempFile("bandlap-trim-", ".wav")
        WavEditor.trim(source, output, 250, 750)
        assertEquals(500L, WavEditor.inspect(output).durationMs)
    }

    @Test fun splitCreatesTwoValidAdjacentSegments() {
        val source = wav(IntArray(44_100) { it })
        val left = File.createTempFile("bandlap-left-", ".wav")
        val right = File.createTempFile("bandlap-right-", ".wav")
        WavEditor.split(source, 400, left, right)
        assertEquals(400L, WavEditor.inspect(left).durationMs)
        assertEquals(600L, WavEditor.inspect(right).durationMs)
    }

    @Test fun duplicateAndPastePreserveAudioDuration() {
        val source = wav(IntArray(22_050) { it })
        val clip = File.createTempFile("bandlap-clip-", ".wav")
        val pasted = File.createTempFile("bandlap-paste-", ".wav")
        WavEditor.duplicate(source, clip)
        WavEditor.paste(source, clip, pasted, 250)
        assertEquals(1_000L, WavEditor.inspect(pasted).durationMs)
        assertTrue(pasted.length() > source.length())
    }

    private fun RandomAccessFile.writeIntLe(value: Int) {
        write(value and 255); write((value ushr 8) and 255)
        write((value ushr 16) and 255); write((value ushr 24) and 255)
    }

    private fun RandomAccessFile.writeShortLe(value: Int) {
        write(value and 255); write((value ushr 8) and 255)
    }
}

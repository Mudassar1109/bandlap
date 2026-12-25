package online.bandlap.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.bandlap.app.audio.AudioEngine
import online.bandlap.app.audio.WavEditor
import online.bandlap.app.audio.WaveformAnalyzer
import java.io.File

@Composable
fun BandlapEditor(onBack: () -> Unit) {
    val context = LocalContext.current
    val dir = remember { File(context.filesDir, "recordings").apply { mkdirs() } }
    val engine = remember { AudioEngine(context.applicationContext) }
    val current = remember { mutableStateOf(engine.lastRecording()) }
    val peaks = remember { mutableStateOf(current.value?.let { runCatching { WaveformAnalyzer.peaks(it) }.getOrDefault(emptyList()) } ?: emptyList()) }
    val duration = remember { mutableStateOf(current.value?.let { runCatching { WavEditor.inspect(it).durationMs }.getOrDefault(0L) } ?: 0L) }
    val start = remember { mutableFloatStateOf(0f) }
    val end = remember { mutableFloatStateOf(1f) }
    val split = remember { mutableFloatStateOf(0.5f) }
    val undo = remember { mutableStateListOf<File>() }
    val redo = remember { mutableStateListOf<File>() }
    val clipboard = remember { mutableStateOf<File?>(null) }
    val message = remember { mutableStateOf("Import a WAV file or edit your latest recording.") }
    val playing = remember { mutableStateOf(false) }

    fun load(file: File) {
        current.value = file
        val info = WavEditor.inspect(file)
        duration.value = info.durationMs
        peaks.value = WaveformAnalyzer.peaks(file)
        start.floatValue = 0f
        end.floatValue = 1f
        split.floatValue = 0.5f
    }
    fun apply(file: File) {
        current.value?.let { undo.add(it) }
        redo.clear()
        load(file)
        message.value = "Edit applied. Original source preserved."
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val file = File(dir, "import-" + System.currentTimeMillis() + ".wav")
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Could not open selected file." }
                file.outputStream().use { input.copyTo(it) }
            }
            WavEditor.inspect(file)
            load(file)
            message.value = "WAV imported."
        }.onFailure { message.value = it.message ?: "Import failed." }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri).use { output ->
                requireNotNull(output) { "Could not create export file." }
                current.value!!.inputStream().use { it.copyTo(output) }
            }
            message.value = "WAV exported."
        }.onFailure { message.value = it.message ?: "Export failed." }
    }
    DisposableEffect(engine) { onDispose { engine.release() } }

    Column(Modifier.fillMaxSize().background(Color(0xFFFAFAFD)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("‹ Back", color = Color(0xFF7047E8), modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.weight(1f))
            Text("AUDIO EDITOR", color = Color(0xFF686B7C), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Text("Edit your audio", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Color(0xFF171827))
        Text("Import, trim, split, undo and export WAV audio.", color = Color(0xFF686B7C), fontSize = 13.sp)
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, Color(0xFFEAE8F1)), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(current.value?.name ?: "No audio selected", fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (peaks.value.isNotEmpty()) Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                    val step = size.width / peaks.value.size
                    peaks.value.forEachIndexed { i, p ->
                        val h = p.coerceIn(0.025f, 1f) * size.height * 0.45f
                        val x = step * i + step / 2f
                        drawLine(Color(0xFF7047E8), androidx.compose.ui.geometry.Offset(x, size.height / 2 - h), androidx.compose.ui.geometry.Offset(x, size.height / 2 + h), strokeWidth = maxOf(2f, step * 0.65f))
                    }
                } else Text("Select a WAV file to see its waveform.", color = Color(0xFF686B7C), fontSize = 12.sp)
                Text("Duration: " + editorTime(duration.value), color = Color(0xFF686B7C), fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { importer.launch(arrayOf("audio/wav", "audio/x-wav", "application/octet-stream")) }, modifier = Modifier.weight(1f)) { Text("Import WAV") }
                    Button(onClick = { current.value?.let { exporter.launch(it.name.substringBeforeLast('.') + "-edited.wav") } }, enabled = current.value != null, modifier = Modifier.weight(1f)) { Text("Export WAV") }
                }
                Button(onClick = {
                    if (playing.value) { engine.stopPlayback(); playing.value = false }
                    else { playing.value = engine.startPlayback(); if (!playing.value) message.value = "Preview could not start." }
                }, enabled = current.value != null, modifier = Modifier.fillMaxWidth()) { Text(if (playing.value) "Stop preview" else "Play preview") }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, Color(0xFFEAE8F1)), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Trim audio", fontWeight = FontWeight.Bold)
                Text("Start: " + (start.floatValue * duration.value).toLong() + " ms", fontSize = 12.sp, color = Color(0xFF686B7C))
                Slider(value = start.floatValue, onValueChange = { start.floatValue = it.coerceAtMost(end.floatValue - 0.01f).coerceAtLeast(0f) })
                Text("End: " + (end.floatValue * duration.value).toLong() + " ms", fontSize = 12.sp, color = Color(0xFF686B7C))
                Slider(value = end.floatValue, onValueChange = { end.floatValue = it.coerceAtLeast(start.floatValue + 0.01f).coerceAtMost(1f) })
                Button(onClick = {
                    val src = current.value ?: return@Button
                    runCatching {
                        val out = File(dir, "trim-" + System.currentTimeMillis() + ".wav")
                        WavEditor.trim(src, out, (start.floatValue * duration.value).toLong(), (end.floatValue * duration.value).toLong())
                        apply(out)
                    }.onFailure { message.value = it.message ?: "Trim failed." }
                }, enabled = current.value != null && end.floatValue - start.floatValue > 0.01f, modifier = Modifier.fillMaxWidth()) { Text("Apply trim") }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, Color(0xFFEAE8F1)), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Clip actions", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val src = current.value ?: return@OutlinedButton
                        runCatching {
                            val clip = File(dir, "clipboard-" + System.currentTimeMillis() + ".wav")
                            WavEditor.trim(src, clip, (start.floatValue * duration.value).toLong(), (end.floatValue * duration.value).toLong())
                            clipboard.value = clip
                            message.value = "Selected audio copied."
                        }.onFailure { message.value = it.message ?: "Copy failed." }
                    }, enabled = current.value != null && end.floatValue - start.floatValue > 0.01f, modifier = Modifier.weight(1f)) { Text("Copy range") }
                    OutlinedButton(onClick = {
                        val src = current.value ?: return@OutlinedButton
                        val clip = clipboard.value ?: return@OutlinedButton
                        runCatching {
                            val out = File(dir, "paste-" + System.currentTimeMillis() + ".wav")
                            WavEditor.paste(src, clip, out, (split.floatValue * duration.value).toLong())
                            apply(out)
                        }.onFailure { message.value = it.message ?: "Paste failed." }
                    }, enabled = current.value != null && clipboard.value != null, modifier = Modifier.weight(1f)) { Text("Paste at point") }
                }
                OutlinedButton(onClick = {
                    val src = current.value ?: return@OutlinedButton
                    runCatching {
                        val out = File(dir, "duplicate-" + System.currentTimeMillis() + ".wav")
                        WavEditor.concatenate(src, src, out)
                        apply(out)
                    }.onFailure { message.value = it.message ?: "Duplicate failed." }
                }, enabled = current.value != null, modifier = Modifier.fillMaxWidth()) { Text("Duplicate audio") }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, Color(0xFFEAE8F1)), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Split audio", fontWeight = FontWeight.Bold)
                Text("Position: " + (split.floatValue * duration.value).toLong() + " ms", fontSize = 12.sp, color = Color(0xFF686B7C))
                Slider(value = split.floatValue, onValueChange = { split.floatValue = it }, valueRange = 0.01f..0.99f)
                Button(onClick = {
                    val src = current.value ?: return@Button
                    runCatching {
                        val suffix = System.currentTimeMillis().toString()
                        val left = File(dir, "split-left-" + suffix + ".wav")
                        val right = File(dir, "split-right-" + suffix + ".wav")
                        WavEditor.split(src, (split.floatValue * duration.value).toLong(), left, right)
                        undo.add(src); redo.clear(); load(left)
                        message.value = "Split done. Right segment saved as " + right.name
                    }.onFailure { message.value = it.message ?: "Split failed." }
                }, enabled = current.value != null && duration.value > 1, modifier = Modifier.fillMaxWidth()) { Text("Split at position") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (undo.isNotEmpty()) {
                    current.value?.let { redo.add(it) }
                    load(undo.removeAt(undo.lastIndex))
                    message.value = "Undo complete."
                }
            }, enabled = undo.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Undo") }
            OutlinedButton(onClick = {
                if (redo.isNotEmpty()) {
                    current.value?.let { undo.add(it) }
                    load(redo.removeAt(redo.lastIndex))
                    message.value = "Redo complete."
                }
            }, enabled = redo.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Redo") }
        }
        Text(message.value, color = Color(0xFF686B7C), fontSize = 12.sp)
    }
}

private fun editorTime(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(seconds / 60L, seconds % 60L)
}

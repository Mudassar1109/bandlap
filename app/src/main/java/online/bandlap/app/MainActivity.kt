package online.bandlap.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import online.bandlap.app.audio.AudioEngine
import online.bandlap.app.audio.WaveformAnalyzer
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BandlapTheme {
                BandlapHome()
            }
        }
    }
}

@Composable
private fun BandlapTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFB8F36B),
            background = Color(0xFF10110F),
            surface = Color(0xFF1A1C18),
            onPrimary = Color(0xFF10110F),
            onBackground = Color(0xFFF4F5F0),
            onSurface = Color(0xFFF4F5F0)
        ),
        content = content
    )
}

@Composable
private fun BandlapHome() {
    val context = LocalContext.current
    val engine = remember { AudioEngine(context.applicationContext) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val recording = remember { mutableStateOf(false) }
    val playing = remember { mutableStateOf(false) }
    val status = remember { mutableStateOf("Ready to record") }
    val savedTake = remember { mutableStateOf<String?>(null) }
    val waveform = remember { mutableStateOf<List<Float>>(emptyList()) }

    LaunchedEffect(playing.value) {
        if (playing.value) {
            while (engine.isPlaying()) delay(100)
            playing.value = false
            if (status.value == "Playing last take") status.value = "Playback finished"
        }
    }

    DisposableEffect(engine, worker) {
        onDispose {
            worker.execute { engine.release() }
            worker.shutdown()
        }
    }

    val microphonePermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            worker.execute {
                runCatching { engine.startRecording() }
                    .onSuccess { file ->
                        savedTake.value = file.name
                        recording.value = true
                        playing.value = false
                        status.value = "Recording in progress"
                    }
                    .onFailure { error -> status.value = error.message ?: "Could not start recording" }
            }
        } else {
            status.value = "Microphone permission is required to record audio."
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Text(
                    text = "BANDLAP",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Make something\nsound different.",
                    fontSize = 32.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Your mobile multitrack studio.",
                    color = Color(0xFFB5B8AE),
                    fontSize = 15.sp
                )
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF24291F))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("VOICE RECORDER", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("Capture your first take", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                        Text(status.value, color = Color(0xFFB5B8AE), fontSize = 14.sp)
                        if (savedTake.value != null) {
                            Text("Last take: ${savedTake.value}", color = Color(0xFFB5B8AE), fontSize = 12.sp)
                            Text("AUDIO TRACK", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            WaveformView(peaks = waveform.value)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                enabled = !recording.value && !playing.value,
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        worker.execute {
                                            runCatching { engine.startRecording() }
                                                .onSuccess { file ->
                                                    savedTake.value = file.name
                                                    recording.value = true
                                                    status.value = "Recording in progress"
                                                }
                                                .onFailure { error -> status.value = error.message ?: "Could not start recording" }
                                        }
                                    } else {
                                        microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            ) { Text("Record") }
                            OutlinedButton(
                                enabled = recording.value,
                                onClick = {
                                    recording.value = false
                                    status.value = "Saving WAV take…"
                                    worker.execute {
                                        val file = engine.stopRecording()
                                        savedTake.value = file?.name
                                        waveform.value = file?.let { WaveformAnalyzer.peaks(it) } ?: emptyList()
                                        status.value = if (file != null) "WAV take saved locally" else "Recording stopped"
                                    }
                                }
                            ) { Text("Stop") }
                        }
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !recording.value && !playing.value && savedTake.value != null,
                            onClick = {
                                status.value = "Starting playback…"
                                worker.execute {
                                    val started = engine.startPlayback()
                                    if (!started) {
                                        playing.value = false
                                        status.value = "No playable recording found"
                                    } else {
                                        playing.value = true
                                        status.value = "Playing last take"
                                    }
                                }
                            }
                        ) { Text("Play last take") }
                        if (playing.value) {
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    worker.execute { engine.stopPlayback() }
                                    playing.value = false
                                    status.value = "Playback stopped"
                                }
                            ) { Text("Stop playback") }
                        }
                    }
                }
            }
            item {
                Text("STUDIO", fontSize = 12.sp, color = Color(0xFF9DA294), fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                StudioFeature("Multitrack editing", "Arrange voice, music, instruments and effects")
                StudioFeature("Effects & mastering", "Shape, mix and prepare your final audio")
                StudioFeature("Export", "MP3 · WAV · audio-only MP4")
            }
        }
    }
}

@Composable
private fun StudioFeature(title: String, description: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(4.dp))
                Text(description, color = Color(0xFFB5B8AE), fontSize = 13.sp)
            }
        }
    }
}

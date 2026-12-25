package online.bandlap.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import online.bandlap.app.audio.AudioEngine
import online.bandlap.app.audio.WaveformAnalyzer
import java.util.concurrent.Executors

private val Ink = Color(0xFF171827)
private val Muted = Color(0xFF686B7C)
private val Purple = Color(0xFF7047E8)
private val PalePurple = Color(0xFFF0EBFF)
private val Line = Color(0xFFEAE8F1)
private val CanvasWhite = Color(0xFFFAFAFD)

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
        colorScheme = lightColorScheme(
            primary = Purple,
            onPrimary = Color.White,
            background = CanvasWhite,
            surface = Color.White,
            onBackground = Ink,
            onSurface = Ink
        ),
        content = content
    )
}

@Composable
private fun BandlapHome() {
    val context = LocalContext.current
    val screen = remember { mutableStateOf("home") }
    if (screen.value == "editor") {
        BandlapEditor(onBack = { screen.value = "home" })
        return
    }
    val engine = remember { AudioEngine(context.applicationContext) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val recording = remember { mutableStateOf(false) }
    val playing = remember { mutableStateOf(false) }
    val playbackPositionMs = remember { mutableStateOf(0L) }
    val status = remember { mutableStateOf("Ready when you are") }
    val initialTake = remember { engine.lastRecording() }
    val savedTake = remember { mutableStateOf<String?>(initialTake?.name) }
    val waveform = remember { mutableStateOf(initialTake?.let { runCatching { WaveformAnalyzer.peaks(it) }.getOrDefault(emptyList()) } ?: emptyList()) }

    LaunchedEffect(playing.value) {
        if (playing.value) {
            while (engine.isPlaying()) {
                playbackPositionMs.value = engine.playbackPositionMs()
                delay(100)
            }
            playbackPositionMs.value = engine.playbackDurationMs()
            playing.value = false
            if (status.value == "Playing your latest take") status.value = "Playback finished"
        }
    }

    // Refresh actual WAV samples while recording so the waveform grows live.
    LaunchedEffect(recording.value) {
        while (recording.value) {
            val file = engine.lastRecording()
            if (file != null) {
                val latestPeaks = withContext(Dispatchers.IO) {
                    runCatching { WaveformAnalyzer.peaks(file, bars = 180) }.getOrDefault(emptyList())
                }
                waveform.value = latestPeaks
            }
            delay(220)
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
            status.value = "Microphone permission is needed to record."
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = CanvasWhite) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 18.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(shape = CircleShape, color = Purple, modifier = Modifier.size(46.dp)) {
                            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                Text("♫", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Column {
                            Text("Bandlap", color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            Text("Audio Editor & Studio", color = Muted, fontSize = 12.sp)
                        }
                    }
                    Text("⋯", color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(18.dp))
                Text("Record. Edit. Mix. Export.", color = Ink, fontSize = 27.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text("A simple, focused audio studio for creators.", color = Muted, fontSize = 14.sp)
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        ToolTile("●", "Record", "Voice & audio", true, Modifier.weight(1f))
                        ToolTile("≋", "Edit", "Trim & cut", false, Modifier.weight(1f), onClick = { screen.value = "editor" })
                        ToolTile("▱", "Studio", "Multitrack", false, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        ToolTile("☷", "Effects", "EQ & reverb", false, Modifier.weight(1f))
                        ToolTile("↗", "Export", "WAV & more", false, Modifier.weight(1f))
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(25.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Line),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Surface(color = PalePurple, shape = RoundedCornerShape(30.dp)) {
                                Text("  ●  VOICE RECORDER  ", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
                            }
                            Spacer(Modifier.weight(1f))
                            Text(status.value, color = Muted, fontSize = 11.sp)
                        }
                        Text(if (recording.value) "Recording…" else "Ready to capture audio", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (recording.value) "Recording…" else if (playing.value) "${formatPlaybackTime(playbackPositionMs.value)} / ${formatPlaybackTime(engine.playbackDurationMs())}" else if (savedTake.value != null) formatPlaybackTime(engine.playbackDurationMs()) else "00:00:00", color = Muted, fontSize = 25.sp, fontWeight = FontWeight.Medium)
                        if (savedTake.value != null) {
                            WaveformView(
                                peaks = waveform.value,
                                progress = if (playing.value) {
                                    val duration = engine.playbackDurationMs().coerceAtLeast(1L)
                                    playbackPositionMs.value.toFloat() / duration.toFloat()
                                } else if (recording.value) 1f else 0f,
                                isActive = recording.value || playing.value,
                                modifier = Modifier.height(72.dp)
                            )
                            Text(savedTake.value ?: "", color = Muted, fontSize = 11.sp, maxLines = 1)
                        } else {
                            EmptyWaveform()
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SmallAction("＋", "Add", enabled = false)
                            SmallAction(
                                "■",
                                if (playing.value) "Stop" else "Stop",
                                enabled = recording.value || playing.value,
                                onClick = {
                                    if (playing.value) {
                                        playing.value = false
                                        status.value = "Stopping playback…"
                                        worker.execute {
                                            engine.stopPlayback()
                                            status.value = "Playback stopped"
                                        }
                                    } else if (recording.value) {
                                        recording.value = false
                                        status.value = "Saving WAV take…"
                                        worker.execute {
                                            val file = engine.stopRecording()
                                            savedTake.value = file?.name
                                            waveform.value = file?.let { WaveformAnalyzer.peaks(it) } ?: emptyList()
                                            status.value = if (file != null) "WAV saved on device" else "Recording stopped"
                                        }
                                    }
                                }
                            )
                            Button(
                                onClick = {
                                    if (recording.value) return@Button
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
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
                                    } else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                enabled = !recording.value && !playing.value,
                                shape = CircleShape,
                                modifier = Modifier.size(76.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Purple, contentColor = Color.White)
                            ) {
                                Text("●", fontSize = 27.sp)
                            }
                            SmallAction("▶", "Play", enabled = !recording.value && !playing.value && savedTake.value != null, onClick = {
                                status.value = "Starting playback…"
                                playbackPositionMs.value = 0L
                                worker.execute {
                                    val started = engine.startPlayback()
                                    if (!started) {
                                        playing.value = false
                                        status.value = "No playable recording found"
                                    } else {
                                        playing.value = true
                                        status.value = "Playing your latest take"
                                    }
                                }
                            })
                            SmallAction("Ⅱ", "Pause", enabled = false)
                        }
                        Text(
                            if (recording.value) "Recording in progress" else "Tap the purple button to record",
                            color = Muted,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent recording", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("LATEST", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    shape = RoundedCornerShape(19.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Line)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(color = PalePurple, shape = RoundedCornerShape(13.dp), modifier = Modifier.size(46.dp)) {
                            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                Text("♫", color = Purple, fontSize = 23.sp)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(savedTake.value ?: "No recordings yet", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(if (savedTake.value == null) "Your saved takes will appear here" else "Saved locally · WAV audio", color = Muted, fontSize = 11.sp)
                        }
                        Text("▶", color = Purple, fontSize = 19.sp)
                    }
                }
            }

            item {
                Text("Explore your studio", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(9.dp))
                StudioFeature("Multitrack studio", "Arrange voice, music and sound clips", "Coming next")
                StudioFeature("Effects & mastering", "Shape your sound with audio processing", "Coming next")
                StudioFeature("Export", "Prepare WAV, MP3 and audio-only MP4", "Coming next")
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(22.dp)).padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    BottomItem("⌂", "Home", true)
                    BottomItem("≋", "Editor", false)
                    BottomItem("▱", "Studio", false)
                    BottomItem("▢", "Files", false)
                    BottomItem("○", "Profile", false)
                }
            }
        }
    }
}

@Composable
private fun ToolTile(icon: String, title: String, subtitle: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    val background = if (selected) Purple else Color.White
    val foreground = if (selected) Color.White else Ink
    Card(
        modifier = modifier.height(104.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = background),
        border = if (selected) null else androidx.compose.foundation.BorderStroke(1.dp, Line),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(icon, color = foreground, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text(title, color = foreground, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = foreground.copy(alpha = 0.82f), fontSize = 9.sp, maxLines = 1)
        }
    }
}

@Composable
private fun EmptyWaveform() {
    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxWidth().height(72.dp)) {
        val center = size.height / 2f
        val count = 56
        val gap = size.width / count
        repeat(count) { index ->
            val amp = if (index % 5 == 0) 13f else 5f + (index % 4) * 2f
            val x = gap * index + gap / 2f
            drawLine(Purple.copy(alpha = 0.48f), androidx.compose.ui.geometry.Offset(x, center - amp), androidx.compose.ui.geometry.Offset(x, center + amp), strokeWidth = 3f)
        }
    }
}

@Composable
private fun SmallAction(icon: String, label: String, enabled: Boolean, onClick: () -> Unit = {}) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            modifier = Modifier.size(45.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Line)
        ) { Text(icon, fontSize = 16.sp) }
        Text(label, color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun StudioFeature(title: String, description: String, badge: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = androidx.compose.foundation.BorderStroke(1.dp, Line)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(description, color = Muted, fontSize = 11.sp)
            }
            Text(badge, color = Purple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun BottomItem(icon: String, label: String, selected: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(icon, color = if (selected) Purple else Muted, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, color = if (selected) Purple else Muted, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}


private fun formatPlaybackTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

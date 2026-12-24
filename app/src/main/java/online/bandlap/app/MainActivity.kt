package online.bandlap.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
                    text = "Make something
sound different.",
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
                        Text("NEW PROJECT", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("Start with a blank session", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                        Text("Recording and multitrack editing are coming in the next development phase.", color = Color(0xFFB5B8AE), fontSize = 14.sp)
                        Button(onClick = { /* Session creation is implemented in a later phase. */ }) {
                            Text("Create project")
                        }
                    }
                }
            }
            item {
                Text("STUDIO", fontSize = 12.sp, color = Color(0xFF9DA294), fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                StudioFeature("Voice recording", "Microphone capture, monitoring and vocal takes")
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

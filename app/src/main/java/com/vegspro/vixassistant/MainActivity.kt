package com.vegspro.vixassistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night = Color(0xFF070B14)
private val Panel = Color(0xFF101A2B)
private val Blue = Color(0xFF398BFF)
private val Muted = Color(0xFF91A4C2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VixTheme { AssistantHome() } }
    }
}

@Composable
private fun VixTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue,
            background = Night,
            surface = Panel,
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = content
    )
}

@Composable
private fun AssistantHome() {
    Surface(modifier = Modifier.fillMaxSize(), color = Night) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0B1730), Night, Color(0xFF05080F))
                    )
                )
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("VIX", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("PERSONAL AI", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                }
                Surface(shape = CircleShape, color = Panel) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = Muted,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .height(218.dp)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .height(184.dp)
                        .fillMaxWidth(0.72f)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0x55398BFF), Color(0x11398BFF), Color.Transparent)
                            ),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .height(126.dp)
                            .fillMaxWidth(0.68f)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF4BA2FF), Color(0xFF164B9A), Color(0xFF0B1C3B))
                                ),
                                CircleShape
                            )
                    )
                }
            }
            Text("Я готов", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("Голосовой ассистент VIX", color = Muted, fontSize = 14.sp)
            Spacer(Modifier.weight(1f))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = Panel.copy(alpha = 0.92f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 17.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Система готова к настройке", color = Color.White, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text("Подключи ИИ-модель на следующем этапе", color = Muted, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.Mic, contentDescription = "Voice", tint = Blue)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("VIX ASSISTANT  •  EARLY FOUNDATION", color = Muted, fontSize = 10.sp, letterSpacing = 1.2.sp)
        }
    }
}

package com.karyaku.kasir

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Status ekspresi & animasi maskot AsKos (Asisten ZoKas) — Upgrade 11
 */
enum class AskosState {
    IDLE,       // Tenang di tempat + kedip-kedip natural
    LISTENING,  // Gelombang suara berdenyut saat mendengarkan perintah kasir
    THINKING,   // 3 titik memantul di bawah saat mencocokkan produk/perintah
    SPEAKING,   // Paruh membuka-menutup (berbicara) + cincin emas
    HAPPY       // Ekspresi ceria saat pesanan masuk / aksi berhasil
}

@Composable
fun AskosMascotAvatar(
    state: AskosState = AskosState.IDLE,
    size: Dp = 96.dp,
    accentColor: Color = Color(0xFFD4AF37),
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "askos_anim")

    // 1. Animasi Kedip-kedip (Blink) otomatis setiap 2.2 - 4.5 detik
    var isBlinking by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state == AskosState.SPEAKING) {
            isBlinking = false
        } else {
            while (true) {
                delay(Random.nextLong(2200L, 4500L))
                isBlinking = true
                delay(140L)
                isBlinking = false
            }
        }
    }

    // 2. Animasi Paruh Berbicara (Lip-sync / Beak flap) saat SPEAKING
    var isMouthOpen by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state == AskosState.SPEAKING) {
            while (true) {
                isMouthOpen = true
                delay(130L)
                isMouthOpen = false
                delay(110L)
            }
        } else {
            isMouthOpen = false
        }
    }

    // 3. Gelombang cincin untuk mode LISTENING & SPEAKING (kepala tetap diam stabil, tidak goyang atas-bawah)
    val waveProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_progress"
    )

    val drawableRes = when {
        state == AskosState.SPEAKING && isMouthOpen -> R.drawable.ic_askos_talk
        isBlinking -> R.drawable.ic_askos_blink
        else -> R.drawable.ic_askos_mascot
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size * 1.28f)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        if (state == AskosState.LISTENING || state == AskosState.SPEAKING) {
            val ringColor = if (state == AskosState.LISTENING) Color(0xFF00BFA5) else accentColor
            Canvas(modifier = Modifier.fillMaxSize()) {
                val baseRadius = (this.size.minDimension / 2f) * 0.68f
                val maxRadius = this.size.minDimension / 2f

                val r1 = baseRadius + (maxRadius - baseRadius) * waveProgress
                drawCircle(
                    color = ringColor.copy(alpha = (1f - waveProgress) * 0.55f),
                    radius = r1,
                    style = Stroke(width = 3.5.dp.toPx())
                )

                val p2 = (waveProgress + 0.5f) % 1f
                val r2 = baseRadius + (maxRadius - baseRadius) * p2
                drawCircle(
                    color = ringColor.copy(alpha = (1f - p2) * 0.45f),
                    radius = r2,
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }
        }

        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = "AsKos - Asisten ZoKas",
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
        )

        if (state == AskosState.THINKING) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp)
            ) {
                repeat(3) { index ->
                    val dotScale by infiniteTransition.animateFloat(
                        initialValue = 0.5f,
                        targetValue = 1.2f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(450, delayMillis = index * 140),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "dot_$index"
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .scale(dotScale)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                }
            }
        }
    }
}

@Composable
fun AskosTopBarButton(
    state: AskosState = AskosState.IDLE,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable { onClick() }
    ) {
        Box(contentAlignment = Alignment.Center) {
            AskosMascotAvatar(
                state = state,
                size = 32.dp
            )
        }
    }
}

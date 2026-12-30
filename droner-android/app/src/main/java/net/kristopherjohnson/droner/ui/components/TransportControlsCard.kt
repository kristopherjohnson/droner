package net.kristopherjohnson.droner.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.kristopherjohnson.droner.audio.DronePlaybackState
import net.kristopherjohnson.droner.ui.theme.DronerColors
import kotlin.math.roundToInt

@Composable
fun TransportControlsCard(
    playbackState: DronePlaybackState,
    isPlayingTarget: Boolean,
    envelopeLevel: Double,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val animatedEnvelope by animateFloatAsState(
        targetValue = envelopeLevel.toFloat().coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 60),
        label = "envelopeProgress"
    )
    val stopDisabled = !isPlayingTarget && playbackState == DronePlaybackState.STOPPED

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = DronerColors.Surface,
        border = BorderStroke(1.dp, DronerColors.Border)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onStart()
                    },
                    enabled = !isPlayingTarget,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DronerColors.Accent.copy(alpha = 0.22f),
                        contentColor = DronerColors.AccentGlow,
                        disabledContainerColor = DronerColors.Accent,
                        disabledContentColor = Color.Black
                    ),
                    border = BorderStroke(
                        1.5.dp,
                        DronerColors.Accent.copy(alpha = if (isPlayingTarget) 0.9f else 0.45f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Start",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }

                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onStop()
                    },
                    enabled = !stopDisabled,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DronerColors.StopRed.copy(
                            alpha = if (isPlayingTarget) 0.28f else 0.16f
                        ),
                        contentColor = Color.White.copy(alpha = 0.92f),
                        disabledContainerColor = DronerColors.SurfaceElevated.copy(alpha = 0.6f),
                        disabledContentColor = Color.White.copy(alpha = 0.35f)
                    ),
                    border = BorderStroke(
                        1.5.dp,
                        if (stopDisabled) DronerColors.Border else DronerColors.StopRed.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Stop",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }

            // Smooth fade envelope progress bar
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                ) {
                    if (animatedEnvelope > 0.001f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedEnvelope)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            DronerColors.Accent.copy(alpha = 0.75f),
                                            DronerColors.AccentGlow
                                        )
                                    )
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (envelopeLevel > 0.01) DronerColors.AccentGlow
                                else Color.White.copy(alpha = 0.25f)
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = playbackState.statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = DronerColors.SecondaryText
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "${(envelopeLevel * 100.0).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = DronerColors.SecondaryText
                    )
                }
            }
        }
    }
}

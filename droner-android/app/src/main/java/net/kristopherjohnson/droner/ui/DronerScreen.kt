package net.kristopherjohnson.droner.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.kristopherjohnson.droner.audio.DroneUiState
import net.kristopherjohnson.droner.model.NoteName
import net.kristopherjohnson.droner.ui.components.ParameterSliderRow
import net.kristopherjohnson.droner.ui.components.PitchControlCard
import net.kristopherjohnson.droner.ui.components.TransportControlsCard
import net.kristopherjohnson.droner.ui.theme.DronerColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun DronerScreen(
    uiState: DroneUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onSelectNote: (NoteName) -> Unit,
    onSelectOctave: (Int) -> Unit,
    onVolumeChange: (Double) -> Unit,
    onLowPassChange: (Double) -> Unit,
    onReverbChange: (Double) -> Unit,
    onChorusLevelChange: (Double) -> Unit,
    onChorusSpeedChange: (Double) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DronerColors.Background)
    ) {
        // Subtle warm ambient glow behind the console proportional to drone level
        val glowAlpha = (0.20f * uiState.envelopeLevel.toFloat()).coerceIn(0f, 0.25f)
        if (glowAlpha > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                DronerColors.Accent.copy(alpha = glowAlpha),
                                Color.Transparent
                            ),
                            radius = 1200f
                        )
                    )
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            val isWideLayout = maxWidth >= 700.dp

            Column(
                modifier = Modifier
                    .widthIn(max = 980.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = if (isWideLayout) 32.dp else 18.dp,
                        vertical = 20.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                HeaderRow(uiState)

                uiState.audioErrorMessage?.let { message ->
                    ErrorBanner(message)
                }

                if (isWideLayout) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            TransportControlsCard(
                                playbackState = uiState.playbackState,
                                isPlayingTarget = uiState.isPlayingTarget,
                                envelopeLevel = uiState.envelopeLevel,
                                onStart = onStart,
                                onStop = onStop
                            )
                            PitchControlCard(
                                selectedNote = uiState.note,
                                selectedOctave = uiState.octave,
                                onSelectNote = onSelectNote,
                                onSelectOctave = onSelectOctave
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            ToneCard(
                                uiState = uiState,
                                onVolumeChange = onVolumeChange,
                                onLowPassChange = onLowPassChange
                            )
                            EffectsCard(
                                uiState = uiState,
                                onReverbChange = onReverbChange,
                                onChorusLevelChange = onChorusLevelChange,
                                onChorusSpeedChange = onChorusSpeedChange
                            )
                        }
                    }
                } else {
                    TransportControlsCard(
                        playbackState = uiState.playbackState,
                        isPlayingTarget = uiState.isPlayingTarget,
                        envelopeLevel = uiState.envelopeLevel,
                        onStart = onStart,
                        onStop = onStop
                    )
                    PitchControlCard(
                        selectedNote = uiState.note,
                        selectedOctave = uiState.octave,
                        onSelectNote = onSelectNote,
                        onSelectOctave = onSelectOctave
                    )
                    ToneCard(
                        uiState = uiState,
                        onVolumeChange = onVolumeChange,
                        onLowPassChange = onLowPassChange
                    )
                    EffectsCard(
                        uiState = uiState,
                        onReverbChange = onReverbChange,
                        onChorusLevelChange = onChorusLevelChange,
                        onChorusSpeedChange = onChorusSpeedChange
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderRow(uiState: DroneUiState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "DRONER",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp
                ),
                color = Color.White
            )
            Text(
                text = "Ambient Cello Drone",
                style = MaterialTheme.typography.labelMedium,
                color = DronerColors.SecondaryText
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        Surface(
            shape = CircleShape,
            color = DronerColors.Surface,
            border = BorderStroke(1.dp, DronerColors.Border)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = DronerColors.AccentGlow,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = uiState.pitch.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    ),
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ToneCard(
    uiState: DroneUiState,
    onVolumeChange: (Double) -> Unit,
    onLowPassChange: (Double) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = DronerColors.Surface,
        border = BorderStroke(1.dp, DronerColors.Border)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "OUTPUT & TONE",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp
                ),
                color = DronerColors.SecondaryText
            )

            ParameterSliderRow(
                title = "Volume",
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                valueText = formatPercent(uiState.volume),
                value = uiState.volume,
                onValueChange = onVolumeChange
            )

            HorizontalDivider(color = DronerColors.Border)

            ParameterSliderRow(
                title = "Low-Pass Filter",
                icon = Icons.Filled.Tune,
                valueText = formatFrequency(uiState.lowPassCutoffHz),
                value = uiState.lowPassNormalized,
                onValueChange = onLowPassChange
            )
        }
    }
}

@Composable
private fun EffectsCard(
    uiState: DroneUiState,
    onReverbChange: (Double) -> Unit,
    onChorusLevelChange: (Double) -> Unit,
    onChorusSpeedChange: (Double) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = DronerColors.Surface,
        border = BorderStroke(1.dp, DronerColors.Border)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "SPACE & MODULATION",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp
                ),
                color = DronerColors.SecondaryText
            )

            ParameterSliderRow(
                title = "Reverb Level",
                icon = Icons.Filled.SurroundSound,
                valueText = formatPercent(uiState.reverbLevel),
                value = uiState.reverbLevel,
                onValueChange = onReverbChange
            )

            HorizontalDivider(color = DronerColors.Border)

            ParameterSliderRow(
                title = "Chorus Level",
                icon = Icons.Filled.Waves,
                valueText = formatPercent(uiState.chorusLevel),
                value = uiState.chorusLevel,
                onValueChange = onChorusLevelChange
            )

            HorizontalDivider(color = DronerColors.Border)

            ParameterSliderRow(
                title = "Chorus Speed",
                icon = Icons.Filled.Speed,
                valueText = String.format(Locale.US, "%.2f Hz", uiState.chorusSpeedHz),
                value = uiState.chorusSpeedNormalized,
                onValueChange = onChorusSpeedChange
            )
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Color(0x24F2C94C),
        border = BorderStroke(1.dp, Color(0x59F2C94C))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = Color(0xFFF2C94C),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.92f)
            )
        }
    }
}

private fun formatPercent(value: Double): String = "${(value * 100.0).roundToInt()}%"

private fun formatFrequency(hz: Double): String =
    if (hz >= 1000.0) {
        String.format(Locale.US, "%.2f kHz", hz / 1000.0)
    } else {
        "${hz.roundToInt()} Hz"
    }

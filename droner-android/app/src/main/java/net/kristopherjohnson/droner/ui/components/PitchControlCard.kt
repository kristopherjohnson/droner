package net.kristopherjohnson.droner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.kristopherjohnson.droner.model.MusicalPitch
import net.kristopherjohnson.droner.model.NoteName
import net.kristopherjohnson.droner.ui.theme.DronerColors

@Composable
fun PitchControlCard(
    selectedNote: NoteName,
    selectedOctave: Int,
    onSelectNote: (NoteName) -> Unit,
    onSelectOctave: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val pitch = MusicalPitch(selectedNote, selectedOctave)
    val haptics = LocalHapticFeedback.current
    val noteRows = NoteName.entries.chunked(6)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = DronerColors.Surface,
        border = BorderStroke(1.dp, DronerColors.Border)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header & live pitch readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PITCH",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp
                    ),
                    color = DronerColors.SecondaryText
                )

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = pitch.displayName,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        ),
                        color = DronerColors.AccentGlow
                    )

                    Text(
                        text = "MIDI ${pitch.midiNote}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = DronerColors.SecondaryText,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.07f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )

                    Text(
                        text = pitch.formattedFrequency,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = DronerColors.SecondaryText
                    )
                }
            }

            // 12-note chromatic grid (2 rows of 6)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Note",
                    style = MaterialTheme.typography.labelMedium,
                    color = DronerColors.SecondaryText
                )

                noteRows.forEach { rowNotes ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowNotes.forEach { note ->
                            val isSelected = note == selectedNote
                            val background = when {
                                isSelected -> DronerColors.Accent
                                note.isAccidental -> DronerColors.AccidentalKey
                                else -> DronerColors.SurfaceElevated
                            }
                            val contentColor = when {
                                isSelected -> Color.Black
                                note.isAccidental -> Color.White.copy(alpha = 0.78f)
                                else -> Color.White.copy(alpha = 0.95f)
                            }
                            val borderColor = if (isSelected) DronerColors.AccentGlow else DronerColors.Border

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = background,
                                border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .semantics { selected = isSelected }
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectNote(note)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = note.symbol,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                                        ),
                                        color = contentColor
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // MIDI Octave selector (0..5)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MIDI Octave",
                        style = MaterialTheme.typography.labelMedium,
                        color = DronerColors.SecondaryText
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "Cello range: Oct 1–3",
                        style = MaterialTheme.typography.labelSmall,
                        color = DronerColors.SecondaryText.copy(alpha = 0.75f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MusicalPitch.VALID_OCTAVES.forEach { octave ->
                        val isSelected = octave == selectedOctave
                        val background = if (isSelected) DronerColors.Accent else DronerColors.SurfaceElevated
                        val contentColor = if (isSelected) Color.Black else Color.White.copy(alpha = 0.9f)
                        val borderColor = if (isSelected) DronerColors.AccentGlow else DronerColors.Border

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = background,
                            border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .semantics { selected = isSelected }
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectOctave(octave)
                                }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "$octave",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = contentColor
                                )
                                Text(
                                    text = "C$octave",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = contentColor.copy(alpha = if (isSelected) 0.75f else 0.5f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

package fi.ncore.keyboardist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.pow

private val topRow = listOf('q','w','e','r','t','y','u')
private val midRow = listOf('a','s','d','f','g','h','j')
private val botRow = listOf('z','x','c','v','b','n','m')

private val keyToChar: Map<Key, Char> = mapOf(
    Key.Q to 'q', Key.W to 'w', Key.E to 'e', Key.R to 'r', Key.T to 't', Key.Y to 'y', Key.U to 'u',
    Key.A to 'a', Key.S to 's', Key.D to 'd', Key.F to 'f', Key.G to 'g', Key.H to 'h', Key.J to 'j',
    Key.Z to 'z', Key.X to 'x', Key.C to 'c', Key.V to 'v', Key.B to 'b', Key.N to 'n', Key.M to 'm'
)

private val instruments = listOf(
    "Piano" to 0,
    "Electric Piano" to 4,
    "Harpsichord" to 6,
    "Violin" to 40,
    "Viola" to 41,
    "Cello" to 42,
    "Strings" to 48,
    "Trumpet" to 56,
    "Trombone" to 57,
    "French Horn" to 60,
    "Oboe" to 68,
    "Clarinet" to 71,
    "Flute" to 73,
    "Choir" to 52,
    "Synth Pad" to 88,
)

private val MAJOR_STEPS = listOf(0, 2, 4, 5, 7, 9, 11)
private fun hzFor(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)
private fun buildRow(octaveC: Int): List<Double> {
    val cMidi = 12 * octaveC
    return MAJOR_STEPS.map { step -> hzFor(cMidi + step) }
}

private fun freqWithSemitones(baseHz: Double, semitones: Int): Double =
    baseHz * 2.0.pow(semitones / 12.0)

@Composable
private fun Pill(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun KeyButton(
    label: String,
    pressed: Boolean,
    onDown: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (pressed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (pressed) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier
            .height(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(interactionSource = interaction, indication = null) { /* consume click */ }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var downSent = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val anyDown = ev.buttons.isPrimaryPressed ||
                                ev.buttons.isSecondaryPressed ||
                                ev.buttons.isTertiaryPressed
                        if (anyDown && !downSent) {
                            onDown(); downSent = true
                        } else if (!anyDown && downSent) {
                            onUp(); downSent = false
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun KeysRow(
    keys: List<Char>,
    pressed: Set<Char>,
    accidentalByKey: MutableMap<Char, Int>,
    freqs: Map<Char, Double>,
    onNoteOn: (Char, Int) -> Unit,
    onNoteOff: (Char) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        keys.forEach { ch ->
            val isDown = pressed.contains(ch)
            KeyButton(
                label = ch.uppercaseChar().toString(),
                pressed = isDown,
                onDown = {
                    if (!pressed.contains(ch) && freqs.containsKey(ch)) {
                        val accidental = 0 // mouse: natural
                        accidentalByKey[ch] = accidental
                        onNoteOn(ch, accidental)
                    }
                },
                onUp = {
                    if (pressed.contains(ch) && freqs.containsKey(ch)) {
                        onNoteOff(ch)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun App() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        var pressed by remember { mutableStateOf(setOf<Char>()) }

        var spaceHeld by remember { mutableStateOf(false) }
        var ctrlHeld  by remember { mutableStateOf(false) }

        var bottomOctave by remember { mutableStateOf(3) } // default: C3..B5

        fun buildKeyToFreq(): Map<Char, Double> {
            val bot = buildRow(bottomOctave.coerceIn(1, 9))
            val mid = buildRow((bottomOctave + 1).coerceIn(1, 9))
            val top = buildRow((bottomOctave + 2).coerceIn(1, 9))
            return (botRow zip bot).toMap() + (midRow zip mid).toMap() + (topRow zip top).toMap()
        }
        var keyToFreq by remember { mutableStateOf(buildKeyToFreq()) }
        LaunchedEffect(bottomOctave) { keyToFreq = buildKeyToFreq() }

        val accidentalByKey = remember { mutableStateMapOf<Char, Int>() }

        fun noteOnChar(ch: Char, accidental: Int) {
            val base = keyToFreq[ch] ?: return
            val freq = freqWithSemitones(base, accidental)
            Audio.noteOn(ch, freq)
        }
        fun noteOffChar(ch: Char) {
            val base = keyToFreq[ch] ?: return
            val accidental = accidentalByKey.remove(ch) ?: 0
            val freq = freqWithSemitones(base, accidental)
            Audio.noteOffFreq(ch, freq)
        }

        val keyHandler: (KeyEvent) -> Boolean = { ev ->
            var handled = false

            if (ev.key == Key.Spacebar) {
                if (ev.type == KeyEventType.KeyDown) spaceHeld = true
                if (ev.type == KeyEventType.KeyUp)   spaceHeld = false
                handled = true
            } else if (ev.key == Key.CtrlLeft || ev.key == Key.CtrlRight) {
                if (ev.type == KeyEventType.KeyDown) ctrlHeld = true
                if (ev.type == KeyEventType.KeyUp)   ctrlHeld = false
                handled = true
            }

            val digitToOctave = when (ev.key) {
                Key.One   -> 1
                Key.Two   -> 2
                Key.Three -> 3
                Key.Four  -> 4
                Key.Five  -> 5
                Key.Six   -> 6
                Key.Seven -> 7
                Key.Eight -> 8
                Key.Nine  -> 9
                else -> null
            }
            if (digitToOctave != null) {
                if (ev.type == KeyEventType.KeyDown) {
                    bottomOctave = digitToOctave.coerceAtMost(7)
                }
                handled = true
            }

            val ch = keyToChar[ev.key]
            if (ch != null && keyToFreq.containsKey(ch)) {
                when (ev.type) {
                    KeyEventType.KeyDown -> {
                        if (!pressed.contains(ch)) {
                            val accidental = (if (spaceHeld) 1 else 0) + (if (ctrlHeld) -1 else 0)
                            accidentalByKey[ch] = accidental
                            pressed = pressed + ch
                            noteOnChar(ch, accidental)
                        }
                        handled = true
                    }
                    KeyEventType.KeyUp -> {
                        if (pressed.contains(ch)) {
                            pressed = pressed - ch
                            noteOffChar(ch)
                        }
                        handled = true
                    }
                    else -> {}
                }
            }

            handled
        }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent(keyHandler),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Keyboardist", fontWeight = FontWeight.SemiBold)
                Text("Q–U / A–J / Z–M.  Hold Space = ♯, Ctrl = ♭.  1–9 = set octave")

                var expanded by remember { mutableStateOf(false) }
                var selected by remember { mutableStateOf(instruments.first()) }

                LaunchedEffect(selected.second) {
                    Audio.setInstrument(selected.second)
                }

                Box {
                    Text(
                        text = "Instrument: ${selected.first}",
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .clickable { expanded = true }
                    )

                    androidx.compose.material3.DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        instruments.forEach { item ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(item.first) },
                                onClick = {
                                    selected = item
                                    expanded = false
                                }
                            )
                        }
                    }
                }


                KeysRow(
                    keys = topRow,
                    pressed = pressed,
                    accidentalByKey = accidentalByKey,
                    freqs = keyToFreq,
                    onNoteOn = { ch, acc -> pressed = pressed + ch; noteOnChar(ch, acc) },
                    onNoteOff = { ch -> noteOffChar(ch) }
                )
                KeysRow(
                    keys = midRow,
                    pressed = pressed,
                    accidentalByKey = accidentalByKey,
                    freqs = keyToFreq,
                    onNoteOn = { ch, acc -> pressed = pressed + ch; noteOnChar(ch, acc) },
                    onNoteOff = { ch -> noteOffChar(ch) }
                )
                KeysRow(
                    keys = botRow,
                    pressed = pressed,
                    accidentalByKey = accidentalByKey,
                    freqs = keyToFreq,
                    onNoteOn = { ch, acc -> pressed = pressed + ch; noteOnChar(ch, acc) },
                    onNoteOff = { ch -> noteOffChar(ch) }
                )

                val lo = bottomOctave.coerceIn(1, 9)
                val hi = (bottomOctave + 2).coerceIn(1, 9)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Octaves: C$lo…B$hi")
                }
            }
        }
    }
}

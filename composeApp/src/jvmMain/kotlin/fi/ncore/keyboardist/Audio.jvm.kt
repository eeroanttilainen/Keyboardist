package fi.ncore.keyboardist

import javax.sound.midi.*
import kotlin.math.ln
import kotlin.math.roundToInt
import java.io.InputStream

private const val REVERB_SEND = 92     // CC91 – more room (0..127)
private const val CHORUS_SEND = 22     // CC93 – subtle width (0..127)
private const val BRIGHTNESS  = 84     // CC74 – filter cutoff (0..127)
private const val RESONANCE   = 18     // CC71 – filter resonance (0..127)
private const val ATTACK_TIME = 10     // CC73 – attack time    (0..127)
private const val RELEASE_TIME= 110    // CC72 – release time   (0..127)

private const val MASTER_VOL  = 110    // CC7 – channel volume  (0..127)

private fun velocityForKey(ch: Char): Int = when (ch.lowercaseChar()) {
    in listOf('q','w','e','r','t','y','u') -> 96   // top row (higher notes) slightly softer
    in listOf('a','s','d','f','g','h','j') -> 108  // middle row
    in listOf('z','x','c','v','b','n','m') -> 120  // bottom row (lower notes) a bit stronger
    else -> 110
}

private fun freqToMidi(freq: Double): Int {
    val n = 69.0 + 12.0 * ln(freq / 440.0) / ln(2.0)
    return n.roundToInt().coerceIn(21, 108) // A0..C8 safe range
}

private object MidiPiano {
    private val synth: Synthesizer = MidiSystem.getSynthesizer()
    private val channel: MidiChannel
    @Volatile private var pedalDown = false

    init {
        synth.open()
        channel = synth.channels[0]

        val sf2 = loadSoundFont("piano.sf2")
        if (sf2 != null) {
            synth.loadAllInstruments(sf2)

            val piano = sf2.instruments.firstOrNull {
                it.name.contains("piano", true) && it.patch.bank != 128
            } ?: sf2.instruments.firstOrNull {
                (it.name.contains("Grand", true) ||
                        it.name.contains("Concert", true) ||
                        it.name.contains("Bright", true) ||
                        it.name.contains("Mellow", true)) && it.patch.bank != 128
            }

            if (piano != null) {
                val bank = piano.patch.bank
                val msb  = bank / 128
                val lsb  = bank % 128

                channel.controlChange(0, msb)
                channel.controlChange(32, lsb)
                channel.programChange(piano.patch.program)
                println("Using SF2 instrument: ${piano.name} bank=$bank program=${piano.patch.program}")
            } else {
                // Fallback: GM Acoustic Grand
                channel.controlChange(0, 0)
                channel.controlChange(32, 0)
                channel.programChange(0)
                println("SF2 loaded but no piano found; fallback to GM Acoustic Grand")
            }
        } else {
            // No bundled SF2 – use default GM bank
            synth.loadAllInstruments(synth.defaultSoundbank)
            channel.controlChange(0, 0)
            channel.controlChange(32, 0)
            channel.programChange(0)
            println("No piano.sf2 found; using default GM Acoustic Grand")
        }

        // Initial controller setup (support varies by synth/bank, but Gervill honors many)
        safeCC(7,  MASTER_VOL)     // volume
        safeCC(10, 64)             // pan center
        safeCC(91, REVERB_SEND)    // reverb send
        safeCC(93, CHORUS_SEND)    // chorus send
        safeCC(74, BRIGHTNESS)     // brightness (VCF cutoff)
        safeCC(71, RESONANCE)      // resonance (VCF Q)
        safeCC(73, ATTACK_TIME)    // attack time
        safeCC(72, RELEASE_TIME)   // release time
    }

    private fun loadSoundFont(name: String): Soundbank? {
        return try {
            val stream: InputStream? = javaClass.classLoader.getResourceAsStream(name)
            stream?.use { MidiSystem.getSoundbank(it) }
        } catch (_: Throwable) { null }
    }

    private fun safeCC(cc: Int, value: Int) = runCatching {
        channel.controlChange(cc, value.coerceIn(0, 127))
    }

    fun noteOn(key: Char, freqHz: Double) {
        val note = freqToMidi(freqHz)
        val vel = velocityForKey(key).coerceIn(1, 127)
        channel.noteOn(note, vel)
    }

    fun noteOff(key: Char, freqHz: Double) {
        if (pedalDown) return // sustain keeps ringing; release on pedal up
        val note = freqToMidi(freqHz)
        channel.noteOff(note)
    }

    fun allOff() {
        channel.allNotesOff()
        channel.allSoundOff()
        if (pedalDown) {
            channel.controlChange(64, 0)
            pedalDown = false
        }
    }

    fun sustainDown() {
        pedalDown = true
        channel.controlChange(64, 127) // damper pedal on
    }

    fun sustainUp() {
        pedalDown = false
        channel.controlChange(64, 0)   // damper pedal off
    }
    fun setInstrument(program: Int) {
        channel.programChange(program.coerceIn(0, 127))
    }
}

actual object Audio {
    actual fun noteOn(key: Char, freqHz: Double) = MidiPiano.noteOn(key, freqHz)
    actual fun noteOffFreq(key: Char, freqHz: Double) = MidiPiano.noteOff(key, freqHz)
    actual fun noteOff(key: Char) { /* no-op; use noteOffFreq */ }
    actual fun allOff() = MidiPiano.allOff()
    actual fun sustainDown() = MidiPiano.sustainDown()
    actual fun sustainUp() = MidiPiano.sustainUp()
    actual fun setInstrument(program: Int) {
        MidiPiano.setInstrument(program)
    }
}

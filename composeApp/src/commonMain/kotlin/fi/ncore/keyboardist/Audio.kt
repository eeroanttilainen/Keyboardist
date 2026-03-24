package fi.ncore.keyboardist

expect object Audio {
    fun noteOn(key: Char, freqHz: Double)

    fun noteOffFreq(key: Char, freqHz: Double)

    fun noteOff(key: Char)

    fun allOff()

    fun sustainDown()
    fun sustainUp()
    fun setInstrument(program: Int)
}

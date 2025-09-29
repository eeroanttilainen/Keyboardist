package fi.ncore.keyboardist

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
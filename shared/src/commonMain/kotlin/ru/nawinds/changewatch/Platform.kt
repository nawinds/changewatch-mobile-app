package ru.nawinds.changewatch

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform

plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 は Kotlin を内蔵しているため org.jetbrains.kotlin.android は不要
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
}

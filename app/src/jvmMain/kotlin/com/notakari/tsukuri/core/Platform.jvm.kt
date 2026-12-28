package com.notakari.tsukuri.core

import com.notakari.hashiri.jar.PictureTool
import com.notakari.tsukuri.core.auto.Shade
import java.io.File
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

actual object Platform {
    actual val phone: Boolean = false

    actual val mac: Boolean = System.getProperty("os.name").lowercase().contains("mac")

    actual val data: File by lazy {
        val os = System.getProperty("os.name").lowercase()
        val home = System.getProperty("user.home")
        val base = when {
            "win" in os -> System.getenv("APPDATA")?.let { File(it, "Tsukuri") } ?: File(home, "AppData/Roaming/Tsukuri")
            "mac" in os -> File(home, "Library/Application Support/Tsukuri")
            else -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "tsukuri")
        }
        base.apply { mkdirs() }
    }

    actual val workspace: File get() = File(System.getProperty("user.home"), "Tsukuri")

    actual val version: String get() = System.getProperty("tsukuri.version") ?: System.getProperty("jpackage.app-version") ?: "dev build"

    actual val system: String
        get() = "${System.getProperty("os.name")} ${System.getProperty("os.arch")}, Java ${System.getProperty("java.version")} ${System.getProperty("java.vendor").orEmpty()}"

    actual suspend fun allowHome() = Unit

    actual fun shade(bytes: ByteArray): Shade? = runCatching {
        Image.makeFromEncoded(bytes).use { image ->
            val info = ImageInfo(image.width, image.height, ColorType.GRAY_8, ColorAlphaType.OPAQUE)
            Bitmap().use { map ->
                map.allocPixels(info)
                if (image.readPixels(map)) map.readPixels(info, image.width, 0, 0)?.let { Shade(image.width, image.height, it) } else null
            }
        }
    }.getOrNull()

    actual fun asPng(bytes: ByteArray): ByteArray? = runCatching {
        Image.makeFromEncoded(bytes).use { image -> image.encodeToData(EncodedImageFormat.PNG)?.bytes }
    }.getOrNull()

    actual val showsEveryPicture: Boolean = false

    actual val pictures: PictureTool? = null
}

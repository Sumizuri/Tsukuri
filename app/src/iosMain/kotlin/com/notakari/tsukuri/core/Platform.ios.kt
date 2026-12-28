package com.notakari.tsukuri.core

import com.notakari.hashiri.browser.BrowserBroker
import com.notakari.hashiri.browser.WebKitPageFactory
import com.notakari.hashiri.files.*
import com.notakari.hashiri.jar.PictureTool
import com.notakari.hashiri.nowMillis
import com.notakari.tsukuri.core.auto.Shade
import com.notakari.tsukuri.core.blocks.PickWindow
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.Foundation.NSBundle
import platform.Foundation.NSHomeDirectory
import platform.UIKit.UIDevice

actual object Platform {
    actual val phone: Boolean = true

    actual val mac: Boolean = false

    actual val data: File get() = File("${NSHomeDirectory()}/Library/Application Support/Tsukuri").apply { mkdirs() }

    // The folder the Files app shows under Tsukuri.
    actual val workspace: File get() = File("${NSHomeDirectory()}/Documents")

    actual val version: String get() = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "dev build"

    actual val system: String get() = UIDevice.currentDevice.let { "${it.systemName} ${it.systemVersion}, ${it.model}" }

    // The system asks by itself the first time.
    actual suspend fun allowHome() = Unit

    actual fun shade(bytes: ByteArray): Shade? = runCatching {
        val image = Image.makeFromEncoded(bytes)
        val map = Bitmap()
        try {
            val info = ImageInfo(image.width, image.height, ColorType.GRAY_8, ColorAlphaType.OPAQUE)
            map.allocPixels(info)
            if (image.readPixels(map)) map.readPixels(info, image.width, 0, 0)?.let { Shade(image.width, image.height, it) } else null
        } finally {
            map.close()
            image.close()
        }
    }.getOrNull()

    actual fun asPng(bytes: ByteArray): ByteArray? = null

    actual val showsEveryPicture: Boolean = true

    actual val pictures: PictureTool? get() = SkiaPictures
}

// An app has no trash of the system, so Tsukuri keeps its own.
actual object Trash {
    actual val name: String = "trash of Tsukuri"

    private val folder: File get() = File(Platform.data, "trash").apply { mkdirs() }

    actual fun available(): Boolean = true

    actual fun move(file: File): Boolean = file.renameTo(File(folder, "${nowMillis()}-${file.name}"))
}

actual object BrowserSystem {
    actual val broker: BrowserBroker? by lazy { BrowserBroker(WebKitPageFactory(), SolveWindow) }

    actual val missing: String? = null

    actual val about: String? get() = "WebKit of ${UIDevice.currentDevice.systemName} ${UIDevice.currentDevice.systemVersion}"

    actual val hasWindow: Boolean = false

    actual fun window(): PickWindow? = null
}

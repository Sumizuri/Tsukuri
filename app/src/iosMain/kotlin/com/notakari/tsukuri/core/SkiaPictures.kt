package com.notakari.tsukuri.core

import com.notakari.hashiri.jar.OpenPicture
import com.notakari.hashiri.jar.PictureTool
import kotlin.math.ceil
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.TextLine

// Pictures for extensions, done by the drawing library the app already has.
internal object SkiaPictures : PictureTool {
    private const val White = 0xFFFFFFFF.toInt()

    private fun shape(width: Int, height: Int) = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)

    override fun open(bytes: ByteArray): OpenPicture? {
        val image = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return null
        return try {
            read(image)
        } finally {
            image.close()
        }
    }

    private fun read(image: Image): OpenPicture? {
        val bitmap = Bitmap()
        return try {
            bitmap.allocPixels(shape(image.width, image.height))
            if (image.readPixels(bitmap)) bitmap.readPixels()?.let { OpenPicture(image.width, image.height, it) } else null
        } finally {
            bitmap.close()
        }
    }

    override fun pack(picture: OpenPicture, kind: String, quality: Int): ByteArray {
        val format = when (kind) {
            "PNG" -> EncodedImageFormat.PNG
            "WEBP" -> EncodedImageFormat.WEBP
            else -> EncodedImageFormat.JPEG
        }
        val info = shape(picture.width, picture.height)
        val image = Image.makeRaster(info, picture.pixels, info.minRowBytes)
        return try {
            checkNotNull(image.encodeToData(format, quality)) { "the picture could not be packed" }.bytes
        } finally {
            image.close()
        }
    }

    private fun font(size: Float, bold: Boolean) = Font(FontMgr.default.matchFamilyStyle(null, if (bold) FontStyle.BOLD else FontStyle.NORMAL), size)

    override fun measure(text: String, size: Float, bold: Boolean): FloatArray {
        val font = font(size, bold)
        return floatArrayOf(TextLine.make(text, font).width, -font.metrics.ascent, font.metrics.descent)
    }

    override fun words(text: String, size: Float, bold: Boolean, stroke: Float): OpenPicture? {
        val (wide, up, down) = measure(text, size, bold)
        val bitmap = Bitmap()
        return try {
            bitmap.allocPixels(ImageInfo.makeN32Premul(ceil(wide + stroke).toInt() + 1, ceil(up + down + stroke).toInt() + 1))
            bitmap.erase(0)
            val pen = Paint().apply {
                color = White
                isAntiAlias = true
                if (stroke > 0) {
                    mode = PaintMode.STROKE_AND_FILL
                    strokeWidth = stroke
                    strokeJoin = PaintStrokeJoin.ROUND
                }
            }
            Canvas(bitmap).drawTextLine(TextLine.make(text, font(size, bold)), stroke / 2, up + stroke / 2, pen)
            val image = Image.makeFromBitmap(bitmap)
            try {
                read(image)
            } finally {
                image.close()
            }
        } finally {
            bitmap.close()
        }
    }
}

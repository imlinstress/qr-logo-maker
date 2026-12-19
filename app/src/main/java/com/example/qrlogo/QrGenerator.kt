package com.example.qrlogo

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min

object QrGenerator {
    private const val QR_SIZE = 1024
    private const val QUIET_ZONE = 2
    private const val MAX_LOGO_INPUT = 1200

    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
    private val CHANNEL_ID = Regex("^[A-Za-z0-9_-]{16,}$")
    private val INVISIBLE_CHARS = setOf(
        '\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D', '\u202E',
        '\u2066', '\u2067', '\u2068', '\u2069', '\u206A', '\u206B', '\u206C',
        '\u206D', '\uFEFF'
    )
    private val LINK_IN_TEXT = Regex(
        """(?:https?://|www\.|whatsapp\.com/|chat\.whatsapp\.com/|wa\.me/)[^\s<>"']+""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '}')

    fun cleanInput(input: String): String = input.filterNot { it in INVISIBLE_CHARS }.trim()

    fun normalizeUrl(input: String): String {
        val trimmed = cleanInput(input)
        require(trimmed.isNotEmpty()) { "Enter a link or WhatsApp channel" }

        val link = LINK_IN_TEXT.find(trimmed)?.value?.trimEnd(*TRAILING_PUNCTUATION) ?: trimmed

        if (link.startsWith("whatsapp://", ignoreCase = true) ||
            link.startsWith("wa://", ignoreCase = true)
        ) {
            return link
        }

        if (link.startsWith("channel/", ignoreCase = true)) {
            return "https://whatsapp.com/$link"
        }

        val candidate = if (SCHEME.containsMatchIn(link)) link else "https://$link"
        if (hostOf(candidate).isNotEmpty()) return candidate

        if (CHANNEL_ID.matches(link)) {
            return "https://whatsapp.com/channel/$link"
        }

        throw IllegalArgumentException("Enter a valid URL or WhatsApp channel link")
    }

    private fun hostOf(url: String): String {
        val authority = url.substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        val host = authority.substringAfterLast('@').substringBefore(':').lowercase()
        return if (host.contains('.') && !host.startsWith('.') && !host.endsWith('.')) host else ""
    }

    fun decodeLogo(context: Context, uri: Uri): Bitmap? {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_LOGO_INPUT) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null

        val exif = try {
            ExifInterface(ByteArrayInputStream(bytes))
        } catch (_: Exception) {
            null
        }
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> Unit
        }
        return if (matrix.isIdentity) {
            decoded
        } else {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        }
    }

    fun generate(url: String, logo: Bitmap?): Bitmap {
        val hints = HashMap<EncodeHintType, Any>().apply {
            put(EncodeHintType.CHARACTER_SET, "UTF-8")
            put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H)
            put(EncodeHintType.MARGIN, QUIET_ZONE)
        }
        val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE, hints)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        val qr = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        qr.setPixels(pixels, 0, width, 0, 0, width, height)
        return if (logo == null) qr else overlayLogo(qr, logo)
    }

    private fun overlayLogo(qr: Bitmap, logo: Bitmap): Bitmap {
        val result = qr.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val target = (result.width * 0.20f).toInt().coerceIn(96, (result.width * 0.24f).toInt())
        val scale = min(target.toFloat() / logo.width, target.toFloat() / logo.height)
        val w = max(1, (logo.width * scale).toInt())
        val h = max(1, (logo.height * scale).toInt())
        val left = (result.width - w) / 2f
        val top = (result.height - h) / 2f
        val pad = max(8f, min(w, h) * 0.12f)

        canvas.drawRoundRect(
            RectF(left - pad, top - pad, left + w + pad, top + h + pad),
            pad * 1.5f,
            pad * 1.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        )
        canvas.drawBitmap(
            logo,
            null,
            RectF(left, top, left + w, top + h),
            Paint(Paint.ANTI_ALIAS_FLAG)
        )
        return result
    }

    fun saveToGallery(context: Context, bitmap: Bitmap, fileName: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/QRLogo")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create gallery entry")
        var saved = false
        resolver.openOutputStream(uri)?.use { out ->
            saved = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (!saved) error("Could not save image")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    fun cacheShareUri(context: Context, bitmap: Bitmap): Uri {
        val file = File(context.cacheDir, "qr_logo_${System.currentTimeMillis()}.png")
        file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}

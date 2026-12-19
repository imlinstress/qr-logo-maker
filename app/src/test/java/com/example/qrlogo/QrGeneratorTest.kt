package com.example.qrlogo

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class QrGeneratorTest {
    private val sharedLink = "https://whatsapp.com/channel/0029Vb7JzkA1CYoWZr9pto1m"

    @Test
    fun extractsWhatsAppLinkFromSharedSentence() {
        val input = "Follow the المزرعة channel on WhatsApp: $sharedLink"
        assertEquals(sharedLink, QrGenerator.normalizeUrl(input))
    }

    @Test
    fun acceptsBareWhatsAppChannelId() {
        assertEquals(sharedLink, QrGenerator.normalizeUrl("0029Vb7JzkA1CYoWZr9pto1m"))
    }

    @Test
    fun acceptsWhatsAppDeepLink() {
        val link = "whatsapp://channel/0029Vb7JzkA1CYoWZr9pto1m"
        assertEquals(link, QrGenerator.normalizeUrl(link))
    }

    @Test
    fun stripsInvisibleCharacterFromPastedLogoUri() {
        val pasted = "content://com.android.externalstorage.documents/document/primary%3APictures%2FSignal%2FFarmLogo.jpg\u2069"
        assertEquals(
            "content://com.android.externalstorage.documents/document/primary%3APictures%2FSignal%2FFarmLogo.jpg",
            QrGenerator.cleanInput(pasted)
        )
    }

    @Test
    fun encodesNormalizedLink() {
        val url = QrGenerator.normalizeUrl("Follow the المزرعة channel on WhatsApp: $sharedLink")
        val hints = HashMap<EncodeHintType, Any>().apply {
            put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H)
        }
        val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 512, 512, hints)
        assertEquals(512, matrix.width)
        assertEquals(512, matrix.height)
    }
}

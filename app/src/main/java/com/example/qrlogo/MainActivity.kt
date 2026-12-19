package com.example.qrlogo

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.qrlogo.databinding.ActivityMainBinding
import java.io.File

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var logoBitmap: Bitmap? = null
    private var qrBitmap: Bitmap? = null

    private val pickLogo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadLogo(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.pickLogoButton.setOnClickListener { pickLogo.launch("image/*") }
        binding.useLogoUriButton.setOnClickListener { usePastedLogo() }
        binding.generateButton.setOnClickListener { generateQr() }
        binding.saveButton.setOnClickListener { saveQr() }
        binding.shareButton.setOnClickListener { shareQr() }
        updateActions()
    }

    private fun usePastedLogo() {
        val raw = QrGenerator.cleanInput(binding.logoUriInput.text?.toString().orEmpty())
        if (raw.isEmpty()) {
            showError("Paste an image URI or path")
            return
        }
        val uri = when {
            raw.startsWith("content://", ignoreCase = true) || raw.startsWith("file://", ignoreCase = true) ->
                Uri.parse(raw)
            raw.startsWith("/") -> Uri.fromFile(File(raw))
            else -> {
                showError("Use a content:// URI, file:// URI, or absolute path")
                return
            }
        }
        loadLogo(uri)
    }

    private fun loadLogo(uri: Uri) {
        setBusy(true)
        Thread {
            var error: String? = null
            val bitmap = try {
                QrGenerator.decodeLogo(this, uri)
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
                null
            }
            runOnUiThread {
                setBusy(false)
                if (bitmap == null) {
                    showError("Could not load logo: ${error ?: "unsupported image"}")
                } else {
                    logoBitmap = bitmap
                    binding.logoPreview.setImageBitmap(bitmap)
                    binding.logoName.setText(R.string.logo_selected)
                    binding.statusText.setText(R.string.logo_ready)
                }
            }
        }.start()
    }

    private fun generateQr() {
        val url = try {
            QrGenerator.normalizeUrl(binding.urlInput.text?.toString().orEmpty())
        } catch (e: IllegalArgumentException) {
            showError(e.message ?: "Enter a valid URL")
            return
        }

        qrBitmap = null
        binding.qrPreview.visibility = View.GONE
        binding.qrPlaceholder.visibility = View.VISIBLE
        updateActions()
        setBusy(true)

        Thread {
            try {
                val bitmap = QrGenerator.generate(url, logoBitmap)
                runOnUiThread {
                    setBusy(false)
                    qrBitmap = bitmap
                    binding.qrPreview.setImageBitmap(bitmap)
                    binding.qrPlaceholder.visibility = View.GONE
                    binding.qrPreview.visibility = View.VISIBLE
                    binding.statusText.setText(R.string.qr_ready)
                    updateActions()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setBusy(false)
                    showError("Could not generate QR: ${e.message}")
                }
            }
        }.start()
    }

    private fun saveQr() {
        val bitmap = qrBitmap ?: return
        setBusy(true)
        Thread {
            try {
                QrGenerator.saveToGallery(this, bitmap, "QRLogo_${System.currentTimeMillis()}.png")
                runOnUiThread {
                    setBusy(false)
                    toast(getString(R.string.saved))
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setBusy(false)
                    showError("Could not save: ${e.message}")
                }
            }
        }.start()
    }

    private fun shareQr() {
        val bitmap = qrBitmap ?: return
        try {
            val uri = QrGenerator.cacheShareUri(this, bitmap)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(contentResolver, "QR code", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, getString(R.string.share)))
        } catch (e: Exception) {
            showError("Could not share: ${e.message}")
        }
    }

    private fun setBusy(busy: Boolean) {
        binding.progressBar.visibility = if (busy) View.VISIBLE else View.GONE
        binding.generateButton.isEnabled = !busy
        binding.pickLogoButton.isEnabled = !busy
        binding.useLogoUriButton.isEnabled = !busy
        binding.urlInput.isEnabled = !busy
        binding.logoUriInput.isEnabled = !busy
        updateActions()
    }

    private fun updateActions() {
        val ready = qrBitmap != null && binding.progressBar.visibility != View.VISIBLE
        binding.saveButton.isEnabled = ready
        binding.shareButton.isEnabled = ready
    }

    private fun showError(message: String) {
        binding.statusText.text = message
        toast(message)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}

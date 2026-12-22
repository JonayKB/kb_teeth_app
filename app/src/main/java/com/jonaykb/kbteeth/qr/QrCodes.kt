package com.jonaykb.kbteeth.qr

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File

/**
 * Código QR del baño: un enlace `kbteeth://brush/<clave>`. Se genera con ZXing, se comparte como
 * imagen para imprimirlo y se lee con el escáner de Google Play Services (sin permiso de cámara).
 * Si la cámara del sistema abre el enlace, también llega a la app.
 */
object QrCodes {
    const val SCHEME = "kbteeth"
    const val HOST = "brush"
    private const val PREFIX = "$SCHEME://$HOST/"

    fun content(token: String) = PREFIX + token

    /** QR para añadir a alguien de amigo: `kbteeth://friend/<código>`. */
    const val FRIEND_HOST = "friend"
    private const val FRIEND_PREFIX = "$SCHEME://$FRIEND_HOST/"

    /** Web de invitación: abre la app si está instalada (App Links) y, si no, enseña cómo instalarla. */
    const val INVITE_HOST = "teeth.jonaykb.com"
    const val INVITE_PATH = "/amigo"

    /** Enlace para invitar a un amigo; es también lo que lleva el QR de amigo. */
    fun friendContent(code: String) = "https://$INVITE_HOST$INVITE_PATH/?c=$code"

    /**
     * Código de amigo de un texto leído (el enlace de invitación o el `kbteeth://friend/` de las
     * versiones anteriores), o null si no es de un amigo.
     */
    fun readFriendCode(text: String?): String? {
        val uri = runCatching { android.net.Uri.parse(text?.trim()) }.getOrNull() ?: return null
        val raw = when {
            uri.scheme == SCHEME && uri.host == FRIEND_HOST -> uri.path?.trim('/')
            uri.scheme == "https" && uri.host == INVITE_HOST && uri.path.orEmpty().startsWith(INVITE_PATH) ->
                uri.getQueryParameter("c")
            else -> null
        }
        return raw?.filter { it.isLetterOrDigit() }?.uppercase()?.takeIf { it.length == 8 }
    }

    /** Clave de un texto leído, o null si no es un QR de la app. */
    fun readToken(text: String?): String? =
        text?.trim()?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.takeIf { it.isNotBlank() }

    /** Módulos del QR, sin margen. */
    fun matrix(text: String): BitMatrix = QRCodeWriter().encode(
        text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
    )

    /** Imagen lista para imprimir: el QR con margen y un pie que explica para qué es. */
    fun printable(token: String): Bitmap {
        val m = matrix(content(token))
        val module = 36
        val quiet = 4 * module
        val side = m.width * module + quiet * 2
        val caption = 260
        val bmp = Bitmap.createBitmap(side, side + caption, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val ink = Paint().apply { color = Color.BLACK; isAntiAlias = false }
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (m[x, y]) {
                val l = (quiet + x * module).toFloat()
                val t = (quiet + y * module).toFloat()
                c.drawRect(l, t, l + module, t + module, ink)
            }
        }
        val text = Paint().apply {
            color = Color.BLACK
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 84f
        }
        c.drawText("KB Teeth", side / 2f, side + 70f, text)
        text.typeface = Typeface.DEFAULT
        text.textSize = 52f
        text.color = Color.DKGRAY
        c.drawText(str(R.string.qr_print_hint), side / 2f, side + 160f, text)
        return bmp
    }

    /** Abre el menú de compartir con el QR en PNG (para imprimirlo, guardarlo o enviarlo). */
    fun share(context: Context, token: String) {
        val dir = File(context.cacheDir, "qr").apply { mkdirs() }
        val file = File(dir, "kb-teeth-qr.png")
        file.outputStream().use { printable(token).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("", uri)
        context.startActivity(Intent.createChooser(send, str(R.string.qr_share_title)))
    }

    /** Descarga el escáner de Play Services por adelantado para que la primera lectura sea rápida. */
    fun prepareScanner(context: Context) {
        runCatching {
            val scanner = GmsBarcodeScanning.getClient(context)
            ModuleInstall.getClient(context).installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build())
        }
    }

    /**
     * Abre el escáner. [onResult] recibe el texto leído (null si no se leyó nada) y [onError] un
     * mensaje si el escáner no está disponible (móviles sin Google Play Services).
     */
    fun scan(activity: Activity, onResult: (String?) -> Unit, onError: (String) -> Unit) {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        GmsBarcodeScanning.getClient(activity, options).startScan()
            .addOnSuccessListener { onResult(it.rawValue) }
            .addOnCanceledListener { onResult(null) }
            .addOnFailureListener {
                onError(str(R.string.qr_scanner_missing))
            }
    }
}

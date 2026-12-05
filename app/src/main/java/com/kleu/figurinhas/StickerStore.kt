package com.kleu.figurinhas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min

/** Guarda o pacote de figurinhas em filesDir/pack e converte imagens para WebP 512x512. */
object StickerStore {

    const val PACK_ID = "minhas_figurinhas"
    const val PUBLISHER = "Kleu"
    const val TRAY_FILE = "tray.png"
    const val MIN = 3
    const val MAX = 30

    private const val SIZE = 512
    private const val MAX_BYTES = 100 * 1024

    data class Pack(val name: String, val version: Int, val stickers: List<String>)

    fun dir(ctx: Context): File = File(ctx.filesDir, "pack").apply { mkdirs() }

    fun load(ctx: Context): Pack {
        val f = File(dir(ctx), "pack.json")
        if (!f.exists()) return Pack("Minhas figurinhas", 1, emptyList())
        return try {
            val j = JSONObject(f.readText())
            val arr = j.getJSONArray("stickers")
            Pack(j.getString("name"), j.getInt("version"), List(arr.length()) { arr.getString(it) })
        } catch (e: Exception) {
            Pack("Minhas figurinhas", 1, emptyList())
        }
    }

    private fun save(ctx: Context, pack: Pack) {
        val arr = JSONArray()
        pack.stickers.forEach { arr.put(it) }
        val j = JSONObject()
        j.put("name", pack.name)
        j.put("version", pack.version)
        j.put("stickers", arr)
        File(dir(ctx), "pack.json").writeText(j.toString())
    }

    /** Converte a imagem e adiciona ao pacote. Chamar fora da thread principal. */
    fun addSticker(ctx: Context, uri: Uri): Boolean {
        return try {
            val pack = load(ctx)
            if (pack.stickers.size >= MAX) return false

            val src = loadBitmap(ctx, uri) ?: return false
            val square = toSquare(src)
            val bytes = encodeWebp(square)

            val fileName = "s_${System.currentTimeMillis()}.webp"
            File(dir(ctx), fileName).writeBytes(bytes)

            val updated = pack.copy(version = pack.version + 1, stickers = pack.stickers + fileName)
            save(ctx, updated)
            makeTray(ctx, updated)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun removeSticker(ctx: Context, fileName: String) {
        val pack = load(ctx)
        File(dir(ctx), fileName).delete()
        val updated = pack.copy(version = pack.version + 1, stickers = pack.stickers - fileName)
        save(ctx, updated)
        makeTray(ctx, updated)
    }

    fun rename(ctx: Context, newName: String) {
        val pack = load(ctx)
        if (pack.name == newName) return
        save(ctx, pack.copy(name = newName, version = pack.version + 1))
    }

    // ---------- imagens ----------

    private fun loadBitmap(ctx: Context, uri: Uri): Bitmap? {
        val resolver = ctx.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= SIZE && bounds.outHeight / (sample * 2) >= SIZE) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null

        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bmp
        val m = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    /** Coloca a imagem inteira dentro de um quadrado 512x512 transparente. */
    private fun toSquare(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val scale = min(SIZE.toFloat() / src.width, SIZE.toFloat() / src.height)
        val w = src.width * scale
        val h = src.height * scale
        val left = (SIZE - w) / 2f
        val top = (SIZE - h) / 2f
        canvas.drawBitmap(src, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    @Suppress("DEPRECATION")
    private fun webpFormat(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
        else Bitmap.CompressFormat.WEBP

    /** WebP abaixo de 100 KB (limite do WhatsApp para figurinha estática). */
    private fun encodeWebp(bmp: Bitmap): ByteArray {
        var quality = 90
        while (true) {
            val bos = ByteArrayOutputStream()
            bmp.compress(webpFormat(), quality, bos)
            if (bos.size() <= MAX_BYTES || quality <= 20) return bos.toByteArray()
            quality -= 10
        }
    }

    /** Ícone do pacote: 96x96 PNG, feito da primeira figurinha. */
    private fun makeTray(ctx: Context, pack: Pack) {
        val first = pack.stickers.firstOrNull() ?: return
        val bmp = BitmapFactory.decodeFile(File(dir(ctx), first).absolutePath) ?: return
        val tray = Bitmap.createScaledBitmap(bmp, 96, 96, true)
        File(dir(ctx), TRAY_FILE).outputStream().use { tray.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

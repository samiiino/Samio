package com.samiiino.samio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import java.io.File

/** Per-app icon chosen by the user from an image. Stored as a small PNG in private storage. */
internal object CustomIcons {
    private const val EDGE = 192

    private fun file(context: Context, key: String): File {
        val dir = File(context.filesDir, "custom_icons").apply { mkdirs() }
        return File(dir, key.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".png")
    }

    fun has(context: Context, key: String): Boolean = file(context, key).isFile

    fun load(context: Context, key: String): Drawable? {
        val f = file(context, key)
        if (!f.isFile) return null
        val bitmap = runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() ?: return null
        return BitmapDrawable(context.resources, bitmap)
    }

    /** Centre-crops the picked image to a square and stores it. Returns false if it can't be read. */
    fun save(context: Context, key: String, source: Uri): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= EDGE && bounds.outHeight / (sample * 2) >= EDGE) sample *= 2
        val decoded = context.contentResolver.openInputStream(source)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return false
        val side = minOf(decoded.width, decoded.height)
        val square = Bitmap.createBitmap(
            decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side
        )
        val scaled = Bitmap.createScaledBitmap(square, EDGE, EDGE, true)
        file(context, key).outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (square !== decoded) decoded.recycle()
        if (scaled !== square) square.recycle()
        scaled.recycle()
        invalidateAppIconCaches(key)
        true
    }.getOrDefault(false)

    fun remove(context: Context, key: String) {
        runCatching { file(context, key).delete() }
        invalidateAppIconCaches(key)
    }
}

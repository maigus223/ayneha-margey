// SPDX-License-Identifier: GPL-3.0-or-later
// Margey - photos : réduites avant l'envoi pour partir vite, en gardant la meilleure netteté possible
// Concepteur et créateur : Mahamadou Issiaka MAIGA (MAIGUS)
package com.maigus.margey.features

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File

object Photos {
    /** Poids visé : au-delà d'environ 110 Ko, un envoi direct en Bluetooth est refusé. */
    const val MAX_BYTES = 90_000

    /** Essais, du plus net au plus léger : plus grand côté en pixels, qualité JPEG. */
    internal val STEPS = listOf(1280 to 80, 1280 to 70, 1280 to 60, 1080 to 68, 1080 to 58, 900 to 65, 900 to 55, 720 to 62, 720 to 50, 560 to 55, 480 to 45)

    /** Réduit la photo choisie et l'enregistre dans l'application ; null si elle est illisible. */
    fun compress(ctx: Context, uri: Uri, maxDim: Int = 1280, maxBytes: Int = MAX_BYTES): String? = try {
        val r = ctx.contentResolver
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        if (size.outWidth <= 0 || size.outHeight <= 0) null else {
            // Lecture déjà réduite : une photo de 50 mégapixels ne remplit pas la mémoire
            var sample = 1
            while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= maxDim) sample *= 2
            val raw = r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            val degrees = runCatching { r.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0 }.getOrDefault(0)
            if (raw == null) null else {
                val bmp = if (degrees == 0) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
                save(ctx, fit(bmp, maxDim, maxBytes))
            }
        }
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

    internal fun fit(bmp: Bitmap, maxDim: Int, maxBytes: Int): ByteArray {
        var out = ByteArray(0)
        var scaled = bmp; var dimNow = 0
        for ((d, q) in STEPS) {
            if (d > maxDim) continue
            if (d != dimNow) {
                val k = maxOf(bmp.width, bmp.height).toFloat() / d
                scaled = if (k > 1f) Bitmap.createScaledBitmap(bmp, (bmp.width / k).toInt().coerceAtLeast(1), (bmp.height / k).toInt().coerceAtLeast(1), true) else bmp
                dimNow = d
            }
            out = ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
            if (out.size <= maxBytes) break
        }
        return out
    }

    private fun save(ctx: Context, bytes: ByteArray): String {
        val dir = File(ctx.filesDir, "images/outgoing").apply { mkdirs() }
        return File(dir, "img_${System.currentTimeMillis()}.jpg").apply { writeBytes(bytes) }.absolutePath
    }
}

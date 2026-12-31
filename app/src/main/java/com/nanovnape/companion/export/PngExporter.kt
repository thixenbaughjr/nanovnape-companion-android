package com.nanovnape.companion.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports the current RGB565-decoded ARGB framebuffer as a timestamped PNG (FR-17).
 */
object PngExporter {

    fun buildFileName(now: Date = Date()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(now)
        return "nanovnape_$stamp.png"
    }

    fun createBitmapFromArgb(argb: IntArray, width: Int, height: Int): Bitmap {
        require(argb.size >= width * height) {
            "Framebuffer size (${argb.size}) smaller than ${width}x${height}"
        }
        return Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
    }

    fun saveToPictures(context: Context, argb: IntArray, width: Int, height: Int): Uri {
        val bitmap = createBitmapFromArgb(argb, width, height)
        val fileName = buildFileName()

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/NanoVNApe"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Failed to create MediaStore entry for $fileName")

                resolver.openOutputStream(uri)?.use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        throw IOException("PNG compression failed for $fileName")
                    }
                } ?: throw IOException("Unable to open output stream for $uri")

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "NanoVNApe"
                ).apply { mkdirs() }
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        throw IOException("PNG compression failed for $fileName")
                    }
                }
                Uri.fromFile(file)
            }
        } finally {
            bitmap.recycle()
        }
    }
}

package kz.autostock.ui

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter

/** Картинка штрихкода Code 128 для печати этикетки или показа на экране. */
fun code128Bitmap(text: String, width: Int = 600, height: Int = 160): Bitmap? = try {
    val matrix = MultiFormatWriter().encode(text, BarcodeFormat.CODE_128, width, height)
    val w = matrix.width
    val h = matrix.height
    val pixels = IntArray(w * h) { i -> if (matrix.get(i % w, i / w)) Color.BLACK else Color.WHITE }
    Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
} catch (e: Exception) {
    null
}

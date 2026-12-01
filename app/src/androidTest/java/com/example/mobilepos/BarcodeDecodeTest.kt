package com.example.mobilepos

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** The bundled (offline) ML Kit model the scanner uses can read a real EAN-13 label. */
@RunWith(AndroidJUnit4::class)
class BarcodeDecodeTest {
    @Test fun decodesEan13Offline() {
        val code = "8941234500015"
        val result = Tasks.await(BarcodeScanning.getClient().process(InputImage.fromBitmap(ean13(code), 0)), 10, TimeUnit.SECONDS)
        assertEquals(code, result.firstOrNull()?.rawValue)
    }

    private fun ean13(code: String): Bitmap {
        val l = listOf("0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011")
        val g = listOf("0100111", "0110011", "0011011", "0100001", "0011101", "0111001", "0000101", "0010001", "0001001", "0010111")
        val r = listOf("1110010", "1100110", "1101100", "1000010", "1011100", "1001110", "1010000", "1000100", "1001000", "1110100")
        val parity = listOf("LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL")
        val d = code.map { it.digitToInt() }
        val bits = buildString {
            append("101")
            d.subList(1, 7).forEachIndexed { i, x -> append(if (parity[d[0]][i] == 'L') l[x] else g[x]) }
            append("01010")
            d.subList(7, 13).forEach { append(r[it]) }
            append("101")
        }
        val mod = 6; val quiet = 15; val h = 200
        val bmp = Bitmap.createBitmap((bits.length + 2 * quiet) * mod, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        bits.forEachIndexed { i, b ->
            if (b == '1') for (x in 0 until mod) for (y in 20 until h - 20) bmp.setPixel((quiet + i) * mod + x, y, Color.BLACK)
        }
        return bmp
    }
}

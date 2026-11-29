package com.liquidcam

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.location.Location
import android.net.Uri
import android.provider.MediaStore
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicBlur
import android.renderscript.ScriptIntrinsicConvolve3x3
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max

/** Konfigurasi satu kali jepret */
class Cfg(
    val filter: Int, val inten: Int, val beauty: Boolean, val bStr: Int, val night: Boolean,
    val enhance: Boolean, val sharp: Int, val ratio: Float, val mark: Boolean
)

object Fx {
    val names = listOf("Normal", "Hitam Putih", "Warm", "Dingin", "Fade", "Kabut", "Cerah Kulit")

    private fun so(r: Float, g: Float, b: Float, ro: Float, go: Float, bo: Float) = ColorMatrix(
        floatArrayOf(r, 0f, 0f, 0f, ro, 0f, g, 0f, 0f, go, 0f, 0f, b, 0f, bo, 0f, 0f, 0f, 1f, 0f)
    )
    private fun sat(s: Float) = ColorMatrix().apply { setSaturation(s) }
    private fun chain(vararg m: ColorMatrix) = ColorMatrix().apply { m.forEach { postConcat(it) } }
    private fun lerp(m: ColorMatrix, t: Float): ColorMatrix {
        val a = m.array; val i = ColorMatrix().array
        return ColorMatrix(FloatArray(20) { i[it] + (a[it] - i[it]) * t })
    }

    private fun base(id: Int) = when (id) {
        1 -> sat(0f)
        2 -> so(1.1f, 1f, .85f, 10f, 0f, -10f)
        3 -> so(.9f, 1f, 1.15f, -8f, 0f, 12f)
        4 -> chain(so(.75f, .75f, .75f, 44f, 44f, 44f), sat(.8f))
        5 -> chain(so(.85f, .85f, .85f, 45f, 45f, 50f), sat(.85f))
        6 -> chain(so(1.06f, 1.03f, .98f, 14f, 10f, 4f), sat(1.12f))
        else -> ColorMatrix()
    }

    /** Matriks warna total (dipakai untuk preview real-time DAN hasil foto) */
    fun total(filter: Int, inten: Int, beauty: Boolean, bStr: Int, night: Boolean, extra: ColorMatrix? = null): ColorMatrix {
        val l = mutableListOf<ColorMatrix>()
        extra?.let { l += it }
        if (night) l += so(1.2f, 1.2f, 1.2f, 16f, 16f, 18f)
        l += lerp(base(filter), inten / 100f)
        if (beauty) l += lerp(chain(so(1.05f, 1.03f, 1f, 10f, 6f, 0f), sat(1.08f)), bStr / 10f)
        return chain(*l.toTypedArray())
    }

    /** Auto white balance (gray-world) + kontras + saturasi */
    private fun enhanceM(src: Bitmap): ColorMatrix {
        val t = Bitmap.createScaledBitmap(src, 24, 24, true)
        val px = IntArray(576); t.getPixels(px, 0, 24, 0, 0, 24, 24); t.recycle()
        var r = 0f; var g = 0f; var b = 0f
        for (c in px) { r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255 }
        val a = (r + g + b) / 3f
        fun k(x: Float) = (a / x.coerceAtLeast(1f)).coerceIn(.9f, 1.1f)
        return chain(
            so(k(r), k(g), k(b), 0f, 0f, 0f), so(1.08f, 1.08f, 1.08f, -10f, -10f, -10f),
            so(1f, 1f, 1f, 6f, 6f, 6f), sat(1.15f)
        )
    }

    /** Lapisan lembut: blur kecil lalu ditempel transparan (skin smoothing / kabut / denoise) */
    private fun soft(rs: RenderScript, b: Bitmap, al: Int, r: Float) {
        val s = Bitmap.createScaledBitmap(b, b.width / 4, b.height / 4, true)
        val a = Allocation.createFromBitmap(rs, s); val o = Allocation.createTyped(rs, a.type)
        ScriptIntrinsicBlur.create(rs, Element.U8_4(rs)).apply { setRadius(r); setInput(a); forEach(o) }
        o.copyTo(s)
        Canvas(b).drawBitmap(s, null, Rect(0, 0, b.width, b.height),
            Paint().apply { isFilterBitmap = true; alpha = al.coerceIn(0, 255) })
        s.recycle(); a.destroy(); o.destroy()
    }

    /** Unsharp/sharpen ringan (konvolusi 3x3) */
    private fun sharpen(rs: RenderScript, b: Bitmap, k: Float) {
        val a = Allocation.createFromBitmap(rs, b); val o = Allocation.createTyped(rs, a.type)
        ScriptIntrinsicConvolve3x3.create(rs, Element.U8_4(rs)).apply {
            setCoefficients(floatArrayOf(0f, -k, 0f, -k, 1 + 4 * k, -k, 0f, -k, 0f)); setInput(a); forEach(o)
        }
        o.copyTo(b); a.destroy(); o.destroy()
    }

    /** Pipeline: crop rasio -> upscale 4K + warna (1 pass) -> beauty/kabut/night -> sharpen -> watermark */
    fun process(ctx: Context, src: Bitmap, c: Cfg): Bitmap {
        val cw: Int; val ch: Int
        if (src.width.toFloat() / src.height > c.ratio) { ch = src.height; cw = (ch * c.ratio).toInt() }
        else { cw = src.width; ch = (cw / c.ratio).toInt() }
        val sc = if (c.enhance) 3840f / max(cw, ch) else 1f
        val ow = (cw * sc).toInt(); val oh = (ch * sc).toInt()
        val out = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        val p = Paint().apply {
            isFilterBitmap = true
            colorFilter = ColorMatrixColorFilter(
                total(c.filter, c.inten, c.beauty, c.bStr, c.night, if (c.enhance) enhanceM(src) else null)
            )
        }
        val x0 = (src.width - cw) / 2; val y0 = (src.height - ch) / 2
        cv.drawBitmap(src, Rect(x0, y0, x0 + cw, y0 + ch), Rect(0, 0, ow, oh), p)
        src.recycle()
        val rs = RenderScript.create(ctx)
        try {
            if (c.beauty) soft(rs, out, c.bStr * 14, 5f)
            if (c.filter == 5) { soft(rs, out, (c.inten * 1.2f).toInt(), 6f); cv.drawColor(Color.argb((c.inten * .12f).toInt(), 255, 255, 255)) }
            if (c.night) soft(rs, out, 40, 2f)
            val k = (if (c.enhance) .35f else 0f) + c.sharp / 100f * .65f
            if (k > .01f) sharpen(rs, out, k)
        } finally { rs.destroy() }
        if (c.mark) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = ow * .028f }
            cv.drawText("LiquidCam", ow - tp.measureText("LiquidCam") - ow * .03f, oh - ow * .03f, tp)
        }
        return out
    }

    /** Simpan JPEG kualitas 95 ke Pictures/LiquidCam (+ EXIF lokasi bila ada) */
    fun save(ctx: Context, b: Bitmap, loc: Location?): Uri? {
        val cr = ctx.contentResolver
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "LC_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LiquidCam")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val u = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return null
        cr.openOutputStream(u)?.use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        if (loc != null) try {
            cr.openFileDescriptor(u, "rw")?.use { f -> ExifInterface(f.fileDescriptor).apply { setGpsInfo(loc); saveAttributes() } }
        } catch (_: Exception) {}
        v.clear(); v.put(MediaStore.Images.Media.IS_PENDING, 0); cr.update(u, v, null, null)
        return u
    }
}

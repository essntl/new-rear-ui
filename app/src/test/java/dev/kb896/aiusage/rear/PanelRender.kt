package dev.kb896.aiusage.rear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import dev.kb896.aiusage.Panel
import dev.kb896.aiusage.data.RingLayout
import java.io.File

/**
 * A surface drawn at the rear panel's real size (Panel.WIDTH x HEIGHT), with what the eye
 * sees on the phone laid over it — the two lenses in the cutout, the display's rounded
 * corners — so a render can be judged as the back of the phone, not as a rectangle.
 *
 * Written out as a PNG only when REAR_RENDERS_DIR names a directory: the renders are for
 * looking at while designing, and a test run elsewhere should not litter the disk.
 */
object PanelRender {

    /** The display's corner radius, panel units (LiquidCellPainter.FALLBACK_CORNER's neighbourhood). */
    private const val CORNER = 58f

    fun render(name: String, draw: (Canvas) -> Unit): Bitmap {
        val bmp = Bitmap.createBitmap(Panel.WIDTH, Panel.HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF000000.toInt())
        draw(c)
        overlay(c)
        save(name, bmp)
        return bmp
    }

    private fun overlay(c: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val ring = RingLayout()
        // The lenses: dark glass with a lighter rim, where the cameras sit over the panel.
        for (cy in listOf(ring.cyFirst, ring.cySecond)) {
            p.color = 0xFF2A2A2E.toInt()
            c.drawCircle(ring.cx.toFloat(), cy.toFloat(), ring.radius * 0.92f, p)
            p.color = 0xFF050507.toInt()
            c.drawCircle(ring.cx.toFloat(), cy.toFloat(), ring.radius * 0.80f, p)
            p.color = 0xFF16202E.toInt()
            c.drawCircle(ring.cx.toFloat(), cy.toFloat(), ring.radius * 0.38f, p)
        }
        // The rounded display: everything outside the corners is the phone's frame.
        val outside = Path().apply {
            fillType = Path.FillType.INVERSE_WINDING
            addRoundRect(RectF(0f, 0f, Panel.WIDTH.toFloat(), Panel.HEIGHT.toFloat()), CORNER, CORNER, Path.Direction.CW)
        }
        p.color = 0xFF3A3A3C.toInt()
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        c.drawPath(outside, p)
    }

    fun save(name: String, bmp: Bitmap) {
        val dir = System.getenv("REAR_RENDERS_DIR")?.let(::File) ?: return
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** How many pixels differ from pure black: "drew something". */
    fun lit(bmp: Bitmap, area: RectF): Int {
        var n = 0
        for (y in area.top.toInt() until area.bottom.toInt() step 4) for (x in area.left.toInt() until area.right.toInt() step 4) {
            if (bmp.getPixel(x, y) and 0xFFFFFF != 0) n++
        }
        return n
    }
}

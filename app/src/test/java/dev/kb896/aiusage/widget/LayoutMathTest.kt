package dev.kb896.aiusage.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutMathTest {

    /** The 17 Pro's usable area: 904 - 296 across, 572 down. */
    private val area = LayoutMath.Area(608f, 572f)
    private val box = NormRect(0.1f, 0.1f, 0.4f, 0.4f)
    private val eps = 1e-4f

    @Test fun `a widget dragged near the centre line catches on it, and says so`() {
        // Its centre is 0.25; moved by 0.245 it is a hair off 0.5.
        val p = LayoutMath.move(box, 0.245f, 0f, emptyList(), area)
        assertEquals(0.5f, p.rect.cx, eps)
        assertTrue(p.guides.contains(LayoutMath.Guide(vertical = true, at = 0.5f)))
        assertTrue(p.snapped)
    }

    @Test fun `it catches the area's edges with its own edges`() {
        val p = LayoutMath.move(box, -0.09f, 0f, emptyList(), area)
        assertEquals(0f, p.rect.l, eps)
        assertTrue(p.guides.contains(LayoutMath.Guide(true, 0f)))
    }

    @Test fun `away from every line it rests on the grid, with no guide`() {
        val p = LayoutMath.move(box, 0.13f, 0.17f, emptyList(), area)
        assertFalse(p.snapped)
        val gridX = 8f / 608f
        val k = p.rect.l / gridX
        assertEquals(Math.round(k).toFloat(), k, 1e-3f)
    }

    @Test fun `it lines up with another widget's edge`() {
        val other = NormRect(0.6f, 0.5f, 0.9f, 0.8f)
        val p = LayoutMath.move(box, 0f, 0.395f, listOf(other), area)
        // Its top caught the other's top.
        assertEquals(0.5f, p.rect.t, eps)
        assertTrue(p.guides.contains(LayoutMath.Guide(false, 0.5f)))
    }

    @Test fun `a move never leaves the area, and keeps its size`() {
        val p = LayoutMath.move(box, 5f, -5f, emptyList(), area)
        assertEquals(1f, p.rect.r, eps)
        assertEquals(0f, p.rect.t, eps)
        assertEquals(box.width, p.rect.width, eps)
    }

    @Test fun `a resize stops at the smallest size, from either side`() {
        val p = LayoutMath.resize(box, LayoutMath.Handle.BOTTOM_RIGHT, -1f, -1f, 0.1f, 0.12f, null, emptyList(), area)
        assertEquals(0.1f, p.rect.width, eps)
        assertEquals(0.12f, p.rect.height, eps)
        val q = LayoutMath.resize(box, LayoutMath.Handle.TOP_LEFT, 1f, 1f, 0.1f, 0.12f, null, emptyList(), area)
        assertEquals(box.r, q.rect.r, eps)
        assertEquals(0.1f, q.rect.width, eps)
    }

    @Test fun `a resized edge snaps onto the centre line`() {
        val p = LayoutMath.resize(box, LayoutMath.Handle.BOTTOM_RIGHT, 0.095f, 0f, 0.1f, 0.1f, null, emptyList(), area)
        assertEquals(0.5f, p.rect.r, eps)
        assertTrue(p.guides.contains(LayoutMath.Guide(true, 0.5f)))
    }

    @Test fun `keeping its shape, a round dial stays round in panel units however the finger moves`() {
        val square = NormRect(0.2f, 0.2f, 0.2f + 200f / 608f, 0.2f + 200f / 572f)
        val p = LayoutMath.resize(square, LayoutMath.Handle.BOTTOM_RIGHT, 0.2f, 0.01f, 0.05f, 0.05f, 1f, emptyList(), area)
        assertEquals(p.rect.width * 608f, p.rect.height * 572f, 0.5f)
        assertTrue(p.rect.width > square.width)
        // Anchored at the opposite corner.
        assertEquals(square.l, p.rect.l, eps)
        assertEquals(square.t, p.rect.t, eps)
    }

    @Test fun `keeping its shape it stops at the area's edge rather than squashing`() {
        val square = NormRect(0.5f, 0.5f, 0.5f + 100f / 608f, 0.5f + 100f / 572f)
        val p = LayoutMath.resize(square, LayoutMath.Handle.BOTTOM_RIGHT, 2f, 2f, 0.05f, 0.05f, 1f, emptyList(), area)
        assertTrue(p.rect.b <= 1f + eps && p.rect.r <= 1f + eps)
        assertEquals(p.rect.width * 608f, p.rect.height * 572f, 0.5f)
    }

    @Test fun `a pinch scales about the centre, within the area, never too small`() {
        val p = LayoutMath.pinch(box, 1.5f, 0.05f, 0.05f)
        assertEquals(box.cx, p.cx, eps)
        assertEquals(box.width * 1.5f, p.width, eps)
        val big = LayoutMath.pinch(box, 10f, 0.05f, 0.05f)
        assertTrue(big.width <= 1f + eps && big.l >= -eps && big.r <= 1f + eps)
        val small = LayoutMath.pinch(box, 0.01f, 0.2f, 0.2f)
        assertEquals(0.2f, small.width, eps)
    }

    @Test fun `undo walks back through what was committed, and nothing past the start`() {
        val h = LayoutHistory("a")
        h.commit("b"); h.commit("b"); h.commit("c")
        assertTrue(h.canUndo)
        assertEquals("b", h.undo())
        assertEquals("a", h.undo())
        assertNull(h.undo())
        assertEquals("a", h.current)
    }

    @Test fun `history is bounded`() {
        val h = LayoutHistory(0, limit = 3)
        for (i in 1..10) h.commit(i)
        var steps = 0
        while (h.undo() != null) steps++
        assertEquals(3, steps)
    }
}

package dev.kb896.aiusage.widget

import android.graphics.Canvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRegistryTest {

    private class Fake(
        override val id: String,
        override val options: List<WidgetOption> = emptyList(),
        override val sizes: List<WidgetSize> = listOf(WidgetSize(0.5f, 0.5f)),
    ) : RearWidget() {
        override val displayName = id
        override fun draw(canvas: Canvas, frame: WidgetFrame) = Unit
    }

    @Test fun `the shipped registry is sound, and every widget can be made by its id`() {
        val specs = WidgetRegistry.specs
        assertTrue(specs.isNotEmpty())
        for (w in specs) {
            val made = WidgetRegistry.create(w.id)
            assertNotNull(w.id, made)
            assertEquals(w.id, made!!.id)
        }
        assertNull(WidgetRegistry.create("no.such.widget"))
    }

    @Test fun `the built-ins are in it, drawn by the panel, and not offered to add`() {
        for (id in listOf(LegacyWidgets.CLOCK, LegacyWidgets.WEATHER, LegacyWidgets.MEDIA)) {
            assertTrue(id, WidgetRegistry.spec(id)!!.hostDrawn)
        }
        for (page in WidgetPage.entries) assertTrue(WidgetRegistry.addable(page).none { it.hostDrawn })
    }

    @Test fun `each widget gets its own object`() {
        assertTrue(WidgetRegistry.create(LegacyWidgets.CLOCK) !== WidgetRegistry.create(LegacyWidgets.CLOCK))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `two widgets may not share an id`() {
        WidgetRegistry.build(listOf({ Fake("a.b") }, { Fake("a.b") }))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `an id is lower-case and dotted`() {
        WidgetRegistry.build(listOf({ Fake("My Widget") }))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `two options of one widget may not share a key`() {
        WidgetRegistry.build(listOf({ Fake("a", listOf(WidgetOption.Toggle("k", "K", false), WidgetOption.Toggle("k", "K2", true))) }))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `an option can only depend on a switch`() {
        WidgetRegistry.build(listOf({ Fake("a", listOf(WidgetOption.Colour("c", "C", 0), WidgetOption.Toggle("t", "T", false, dependsOn = "c"))) }))
    }

    @Test fun `settings for an unknown type read as empty rather than failing`() {
        assertTrue(WidgetRegistry.settings("no.such.widget", mapOf("x" to "1")).schema.isEmpty())
    }
}

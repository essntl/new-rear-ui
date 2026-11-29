package dev.kb896.aiusage.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaStyleTest {

    @Test fun `a config from before the choice opens on the native player, its classic settings intact`() {
        val c = PanelConfig.decode("""{"showMedia":true,"mediaArt":"VINYL","showLyrics":true,"mediaTitleColor":-65536}""")
        assertTrue(c.nativeMedia)
        assertEquals(MediaArt.VINYL, c.mediaArt)
        assertTrue(c.showLyrics)
        assertEquals(-65536, c.mediaTitleTint)
        assertTrue(c.mediaProgressLine)
    }

    @Test fun `classic is kept once chosen, and an unknown style reads as native`() {
        val classic = PanelConfig(mediaStyle = PanelConfig.MEDIA_CLASSIC)
        assertFalse(PanelConfig.decode(PanelConfig.encode(classic)).nativeMedia)
        assertTrue(PanelConfig(mediaStyle = "something-later").nativeMedia)
    }
}

package com.ninatube.app

import com.ninatube.app.data.Release
import com.ninatube.app.data.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class UpdaterTest {
    @Test
    fun `les versions se comparent nombre par nombre`() {
        assertTrue(Updater.isNewer("0.10.0", "0.9.3"))
        assertTrue(Updater.isNewer("1.0", "0.9.3"))
        assertFalse(Updater.isNewer("0.3.0", "0.3.0"))
        assertFalse(Updater.isNewer("0.3", "0.3.0"))
        assertFalse(Updater.isNewer("0.2.9", "0.3.0"))
    }

    @Test
    fun `la reponse de GitHub donne l'adresse de l'APK`() {
        val json = """{"tag_name":"v0.4.0","assets":[{"name":"notes.txt","browser_download_url":"https://n"},
            {"name":"NinaTube-0.4.0.apk","browser_download_url":"https://a","size":42}]}"""
        assertEquals(Release("0.4.0", "https://a", 42), Updater.parse(json))
        assertNull(Updater.parse("""{"tag_name":"v0.4.0","assets":[]}"""))
    }
}

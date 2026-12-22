package de.breadcrumbz.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseInfoTest {

    private fun asset(name: String, state: String = "uploaded", host: String = "github.com") = """
        {"name":"$name","state":"$state","size":123,"digest":"sha256:ABCD",
         "browser_download_url":
         "https://$host/mumblemood/breadcrumbz/releases/download/latest/$name"}
    """

    private fun release(vararg assets: String, body: String = "\"Neu\"") =
        """{"body":$body,"assets":[${assets.joinToString(",")}]}"""

    @Test
    fun versionenWerdenAlsZahlenVerglichen() {
        assertTrue(compareVersions("0.46", "0.45") > 0)
        assertTrue(compareVersions("0.9", "0.10") < 0)
        assertTrue(compareVersions("1.0", "0.99") > 0)
        assertEquals(0, compareVersions("0.45", "0.45.0"))
    }

    @Test
    fun liestApkAusDemRelease() {
        val info = parseRelease(release(asset("Breadcrumbz_v0.46.apk")))!!
        assertEquals("0.46", info.version)
        assertEquals(123L, info.sizeBytes)
        assertEquals("abcd", info.sha256)
        assertEquals("Neu", info.notes)
    }

    @Test
    fun nimmtDieNeuesteVersion() {
        val json = release(asset("Breadcrumbz_v0.9.apk"), asset("Breadcrumbz_v0.10.apk"))
        assertEquals("0.10", parseRelease(json)?.version)
    }

    @Test
    fun ohneFertigeApkGibtEsKeinUpdate() {
        assertNull(parseRelease(release()))
        assertNull(parseRelease(release(asset("Breadcrumbz_v0.46.apk", state = "starter"))))
        assertNull(parseRelease(release(asset("anderes.apk"))))
    }

    @Test
    fun fremdeAdressenWerdenIgnoriert() {
        assertNull(parseRelease(release(asset("Breadcrumbz_v0.46.apk", host = "example.com"))))
    }

    @Test
    fun fehlenderTextIstLeer() {
        val json = release(asset("Breadcrumbz_v0.46.apk"), body = "null")
        assertEquals("", parseRelease(json)?.notes)
    }
}

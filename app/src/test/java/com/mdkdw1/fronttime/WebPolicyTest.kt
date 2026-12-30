package com.mdkdw1.fronttime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.01: 웹뷰 이동 규칙·버전 비교 테스트. */
class WebPolicyTest {

    @Test
    fun homeSiteAndSubdomainStayInWebView() {
        assertEquals(WebPolicy.OPEN_WEB, WebPolicy.routeOf("https://fronttime.kkhkkh-20.workers.dev/"))
        assertEquals(WebPolicy.OPEN_WEB, WebPolicy.routeOf("https://fronttime.kkhkkh-20.workers.dev/game?date=12-30"))
        assertEquals(WebPolicy.OPEN_WEB, WebPolicy.routeOf("https://FRONTTIME.kkhkkh-20.workers.dev/"))
        assertEquals(WebPolicy.OPEN_WEB, WebPolicy.routeOf("https://m.fronttime.kkhkkh-20.workers.dev/"))
    }

    @Test
    fun otherSitesOpenInBrowser() {
        assertEquals(WebPolicy.OPEN_EXTERNAL, WebPolicy.routeOf("https://www.koreabaseball.com/"))
        assertEquals(WebPolicy.OPEN_EXTERNAL, WebPolicy.routeOf("http://example.com/x"))
        // 비슷한 이름의 다른 호스트는 같은 사이트로 보지 않는다
        assertEquals(WebPolicy.OPEN_EXTERNAL, WebPolicy.routeOf("https://fronttime.kkhkkh-20.workers.dev.evil.com/"))
        assertEquals(WebPolicy.OPEN_EXTERNAL, WebPolicy.routeOf("https://evilfronttime.kkhkkh-20.workers.dev/"))
        // 평문 http 로 같은 사이트는 앱 안에서 열지 않는다 (usesCleartextTraffic=false)
        assertEquals(WebPolicy.OPEN_EXTERNAL, WebPolicy.routeOf("http://fronttime.kkhkkh-20.workers.dev/"))
    }

    @Test
    fun appSchemesGoToExternalApps() {
        assertEquals(WebPolicy.OPEN_EXTERNAL, WebPolicy.routeOf("mailto:help@example.com"))
        assertEquals(WebPolicy.OPEN_EXTERNAL, WebPolicy.routeOf("tel:01012345678"))
        assertEquals(WebPolicy.OPEN_EXTERNAL, WebPolicy.routeOf("intent://scan/#Intent;end"))
    }

    @Test
    fun dangerousOrUnknownSchemesAreBlocked() {
        assertEquals(WebPolicy.OPEN_BLOCK, WebPolicy.routeOf("javascript:alert(1)"))
        assertEquals(WebPolicy.OPEN_BLOCK, WebPolicy.routeOf("file:///etc/hosts"))
        assertEquals(WebPolicy.OPEN_BLOCK, WebPolicy.routeOf("content://com.example/doc"))
        assertEquals(WebPolicy.OPEN_BLOCK, WebPolicy.routeOf("data:text/html,<h1>x</h1>"))
        assertEquals(WebPolicy.OPEN_BLOCK, WebPolicy.routeOf(""))
        assertEquals(WebPolicy.OPEN_BLOCK, WebPolicy.routeOf("   "))
        assertEquals(WebPolicy.OPEN_BLOCK, WebPolicy.routeOf(null))
        assertEquals(WebPolicy.OPEN_BLOCK, WebPolicy.routeOf("https://broken host/"))
    }

    @Test
    fun versionComparisonHandlesDifferentDigitCounts() {
        assertEquals(0, WebPolicy.compareVersion("1.01", "1.1"))
        assertTrue(WebPolicy.compareVersion("1.02", "1.01") > 0)
        assertTrue(WebPolicy.compareVersion("1.10", "1.9") > 0)
        assertTrue(WebPolicy.compareVersion("2", "1.99") > 0)
        assertTrue(WebPolicy.compareVersion("1.01", "1.01.0") == 0)
        assertTrue(WebPolicy.compareVersion("1.01a", "1.01") == 0)
    }

    @Test
    fun isNewerIgnoresTagsThatAreNotNewer() {
        assertTrue(WebPolicy.isNewer("v1.02", "1.01"))
        assertTrue(WebPolicy.isNewer("1.02", "1.01"))
        assertFalse(WebPolicy.isNewer("v1.01", "1.01"))
        assertFalse(WebPolicy.isNewer("v1.00", "1.01"))
        assertFalse(WebPolicy.isNewer("", "1.01"))
        assertFalse(WebPolicy.isNewer(null, "1.01"))
        assertFalse(WebPolicy.isNewer("vnext", "1.01"))
        assertFalse(WebPolicy.isNewer("v1.02", null))
    }

    @Test
    fun apkAssetPrefersFronttimeNamedAsset() {
        val list = listOf(
            "notes.txt" to "https://x/notes.txt",
            "other.apk" to "https://x/other.apk",
            "fronttime-app-1.02.apk" to "https://x/fronttime-app-1.02.apk"
        )
        assertEquals("https://x/fronttime-app-1.02.apk", WebPolicy.apkAssetUrl(list))
        assertEquals("https://x/other.apk", WebPolicy.apkAssetUrl(list.take(2)))
        assertNull(WebPolicy.apkAssetUrl(listOf("notes.txt" to "https://x/n")))
        assertNull(WebPolicy.apkAssetUrl(listOf("empty.apk" to "")))
    }
}

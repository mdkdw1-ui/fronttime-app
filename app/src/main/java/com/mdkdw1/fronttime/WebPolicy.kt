package com.mdkdw1.fronttime

/**
 * v1.01: 웹뷰 이동 규칙·버전 비교 순수 로직(Android 클래스 의존 없음 → JVM 단위 테스트).
 */
object WebPolicy {

    /** 프런트야구 사이트 호스트. 이 호스트(와 하위 도메인)만 앱 안에서 연다. */
    const val HOME_HOST = "fronttime.kkhkkh-20.workers.dev"

    /** 링크를 어디서 열지: "web" = 앱 웹뷰, "external" = 브라우저 등 외부 앱, "block" = 차단. */
    const val OPEN_WEB = "web"
    const val OPEN_EXTERNAL = "external"
    const val OPEN_BLOCK = "block"

    private fun hostOf(url: String): String? {
        val u = url.trim()
        if (u.isEmpty()) return null
        return try {
            val parsed = java.net.URI(u)
            parsed.host?.lowercase()
        } catch (_: Exception) {
            null
        }
    }

    private fun schemeOf(url: String): String {
        val i = url.indexOf(':')
        return if (i > 0) url.substring(0, i).lowercase() else ""
    }

    /**
     * 링크 처리 방식.
     * - https 이고 호스트가 프런트야구(또는 그 하위 도메인)이면 앱 안에서 연다
     * - http/https 의 다른 사이트는 외부 브라우저로 보낸다
     * - mailto/tel/intent/market 같은 앱 스킴은 외부 앱으로 넘긴다
     * - javascript:, file:, content:, data:, about: 등은 외부로 넘기지 않고 막는다
     */
    fun routeOf(url: String?, homeHost: String = HOME_HOST): String {
        val u = url?.trim().orEmpty()
        if (u.isEmpty()) return OPEN_BLOCK
        val scheme = schemeOf(u)
        return when (scheme) {
            "https" -> {
                val host = hostOf(u) ?: return OPEN_BLOCK
                val base = homeHost.lowercase()
                if (host == base || host.endsWith(".$base")) OPEN_WEB else OPEN_EXTERNAL
            }
            "http" -> if (hostOf(u) == null) OPEN_BLOCK else OPEN_EXTERNAL
            "mailto", "tel", "sms", "intent", "market" -> OPEN_EXTERNAL
            else -> OPEN_BLOCK
        }
    }

    /**
     * 버전 문자열 비교: a > b 이면 양수, 같으면 0, 작으면 음수.
     * "1.01" 과 "1.1" 처럼 자릿수가 달라도 숫자로 비교한다. 숫자가 아닌 조각은 0으로 본다.
     */
    fun compareVersion(a: String?, b: String?): Int {
        val pa = parse(a)
        val pb = parse(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    /** 원격 태그가 현재 설치본보다 새 버전인지. 빈 태그·형식 오류는 false. */
    fun isNewer(remoteTag: String?, currentVersion: String?): Boolean {
        val r = remoteTag?.trim()?.removePrefix("v")?.removePrefix("V") ?: return false
        if (r.isEmpty() || parse(r).isEmpty()) return false
        if (currentVersion.isNullOrBlank()) return false
        return compareVersion(r, currentVersion) > 0
    }

    private fun parse(v: String?): List<Int> {
        if (v.isNullOrBlank()) return emptyList()
        val out = mutableListOf<Int>()
        for (part in v.trim().split('.')) {
            var digits = 0
            while (digits < part.length && part[digits].isDigit()) digits++
            out.add(if (digits == 0) 0 else part.substring(0, digits).toIntOrNull() ?: 0)
        }
        return out
    }

    /** 릴리스 JSON 에서 .apk 자산 주소를 고른다(없으면 null). */
    fun apkAssetUrl(assetNamesAndUrls: List<Pair<String, String>>): String? {
        var fallback: String? = null
        for ((name, url) in assetNamesAndUrls) {
            if (url.isBlank()) continue
            val lower = name.lowercase()
            if (lower.endsWith(".apk")) {
                if (lower.startsWith("fronttime")) return url
                if (fallback == null) fallback = url
            }
        }
        return fallback
    }
}

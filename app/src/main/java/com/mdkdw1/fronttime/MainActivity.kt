package com.mdkdw1.fronttime

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var errorView: LinearLayout
    private lateinit var errorDetail: TextView

    private val updateExecutor = Executors.newSingleThreadExecutor()

    /** 설치 권한 설정으로 다녀오면 이어서 받을 업데이트(url, version). */
    private var pendingUpdate: Pair<String, String>? = null

    /** 다운로드 도중 취소되면 true. */
    @Volatile
    private var downloadCanceled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = buildUi()
        setContentView(root)

        // Android 15(타깃 35)부터는 화면이 시스템 바 뒤까지 그려진다 — 상태바·내비게이션 바·키보드 높이만큼 안쪽으로 민다.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, root).isAppearanceLightStatusBars = true
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            allowFileAccess = false
            allowContentAccess = false
            setSafeBrowsingEnabled(true)
            userAgentString = userAgentString + " FronttimeApp/" + currentVersion()
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }

            // target="_blank" · window.open 링크: 새 창의 요청 URL을 받아 같은 규칙(앱 안/외부)으로 연다.
            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
                val popup = WebView(this@MainActivity)
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                        val url = request?.url?.toString()
                        if (!url.isNullOrBlank() && url != "about:blank") handleNavigation(url)
                        v?.destroy()
                        return true
                    }

                    override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                        // window.open('about:blank') 후 문서를 채워 넣는 방식은 onPageFinished 뒤에만 내용이 있다.
                        if (!url.isNullOrBlank() && url != "about:blank") {
                            handleNavigation(url)
                            v?.destroy()
                        }
                    }
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                if (request == null) return false
                if (!request.isForMainFrame) return false
                val url = request.url.toString()
                return when (WebPolicy.routeOf(url)) {
                    WebPolicy.OPEN_WEB -> false
                    WebPolicy.OPEN_EXTERNAL -> {
                        openExternally(url)
                        true
                    }
                    else -> true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                errorView.visibility = View.GONE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                swipe.isRefreshing = false
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    showError("오류 코드 ${error?.errorCode ?: "?"}")
                }
            }

            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 200) >= 400) {
                    showError("HTTP ${errorResponse?.statusCode}")
                }
            }
        }
        // 파일 링크(.pdf·.zip 등)는 브라우저로 넘긴다.
        webView.setDownloadListener(DownloadListener { url, _, _, _, _ ->
            openExternally(url)
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        if (savedInstanceState == null) {
            webView.loadUrl(HOME_URL)
        } else {
            webView.restoreState(savedInstanceState)
        }
        checkUpdate()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun buildUi(): FrameLayout {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }

        webView = WebView(this)
        swipe = SwipeRefreshLayout(this).apply {
            addView(webView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setOnRefreshListener {
                errorView.visibility = View.GONE
                webView.reload()
            }
        }
        root.addView(swipe, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(Color.parseColor("#C62828"))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)).apply {
                gravity = android.view.Gravity.TOP
            }
            visibility = View.GONE
        }
        root.addView(progress)

        errorView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            setBackgroundColor(Color.WHITE)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        errorView.addView(TextView(this).apply {
            text = "페이지를 불러오지 못했어요"
            textSize = 18f
            setTextColor(Color.parseColor("#1B1B1B"))
            gravity = android.view.Gravity.CENTER
        })
        errorView.addView(TextView(this).apply {
            text = "인터넷 연결을 확인한 뒤 다시 시도해 주세요."
            textSize = 14f
            setTextColor(Color.parseColor("#666666"))
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })
        errorDetail = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#999999"))
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(4), 0, dp(16))
        }
        errorView.addView(errorDetail)
        errorView.addView(Button(this).apply {
            text = "다시 시도"
            setOnClickListener {
                errorView.visibility = View.GONE
                webView.reload()
            }
        })
        root.addView(errorView)
        return root
    }

    private fun showError(detail: String) {
        progress.visibility = View.GONE
        swipe.isRefreshing = false
        errorDetail.text = detail
        errorView.visibility = View.VISIBLE
    }

    private fun handleNavigation(url: String) {
        when (WebPolicy.routeOf(url)) {
            WebPolicy.OPEN_WEB -> webView.loadUrl(url)
            WebPolicy.OPEN_EXTERNAL -> openExternally(url)
        }
    }

    private fun openExternally(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "열 수 없는 링크입니다", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onResume() {
        super.onResume()
        // '출처를 알 수 없는 앱' 허용 설정에서 돌아오면 받던 업데이트를 이어서 받는다.
        val p = pendingUpdate
        if (p != null && canInstallPackages()) {
            pendingUpdate = null
            downloadApk(p.first, p.second)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        updateExecutor.shutdownNow()
    }

    private fun currentVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.01"
    } catch (_: Exception) {
        "1.01"
    }

    private fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()

    private fun checkUpdate() {
        updateExecutor.execute {
            try {
                val conn = URL(RELEASE_API).openConnection() as HttpURLConnection
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                if (conn.responseCode != 200) return@execute
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name").removePrefix("v").removePrefix("V")
                if (!WebPolicy.isNewer(tag, currentVersion())) return@execute
                val assets = json.optJSONArray("assets") ?: return@execute
                val pairs = mutableListOf<Pair<String, String>>()
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    pairs.add(a.optString("name") to a.optString("browser_download_url"))
                }
                val url = WebPolicy.apkAssetUrl(pairs) ?: return@execute
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    AlertDialog.Builder(this)
                        .setTitle("새 버전 $tag")
                        .setMessage("업데이트를 다운로드해 설치할까요?\n(설치된 버전 ${currentVersion()})")
                        .setPositiveButton("다운로드") { _, _ -> startUpdate(url, tag) }
                        .setNegativeButton("나중에", null)
                        .show()
                }
            } catch (_: Exception) {
                // 업데이트 확인 실패는 조용히 넘어간다(앱 사용에는 영향 없음).
            }
        }
    }

    private fun startUpdate(url: String, version: String) {
        if (!canInstallPackages()) {
            pendingUpdate = url to version
            AlertDialog.Builder(this)
                .setTitle("설치 권한이 필요해요")
                .setMessage("다음 화면에서 '이 앱의 출처를 신뢰' 또는 '출처를 알 수 없는 앱 허용'을 켜 주세요.\n돌아오면 다운로드를 이어서 진행합니다.")
                .setPositiveButton("설정 열기") { _, _ ->
                    try {
                        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                    } catch (_: Exception) {
                        pendingUpdate = null
                        Toast.makeText(this, "설정 화면을 열지 못했습니다", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("취소") { _, _ -> pendingUpdate = null }
                .show()
            return
        }
        downloadApk(url, version)
    }

    private fun mb(bytes: Long): String = String.format(java.util.Locale.US, "%.1f", bytes / (1024.0 * 1024.0))

    private fun downloadApk(url: String, version: String) {
        downloadCanceled = false
        val dir = File(cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "fronttime-app-$version.apk")

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(8))
        }
        val label = TextView(this).apply { text = "다운로드 준비 중…"; textSize = 14f }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
        }
        box.addView(label)
        box.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12)
        })
        val dialog = AlertDialog.Builder(this)
            .setTitle("업데이트 다운로드")
            .setView(box)
            .setNegativeButton("취소", null)
            .setCancelable(false)
            .create()
        dialog.setOnDismissListener { downloadCanceled = true }
        dialog.show()

        Thread {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 20000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/octet-stream")
                }
                val code = conn.responseCode
                if (code != 200) throw IllegalStateException("HTTP $code")
                val total = conn.contentLengthLong
                var read = 0L
                conn.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (downloadCanceled) throw IllegalStateException("취소됨")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            read += n
                            val pct = if (total > 0) ((read * 100) / total).toInt().coerceIn(0, 100) else -1
                            runOnUiThread {
                                if (downloadCanceled) return@runOnUiThread
                                if (pct >= 0) {
                                    bar.isIndeterminate = false
                                    bar.progress = pct
                                    label.text = "다운로드 중… $pct% (${mb(read)} / ${mb(total)} MB)"
                                } else {
                                    label.text = "다운로드 중… ${mb(read)} MB"
                                }
                            }
                        }
                    }
                }
                if (downloadCanceled) throw IllegalStateException("취소됨")
                if (file.length() <= 0L) throw IllegalStateException("빈 파일")
                runOnUiThread {
                    try { dialog.dismiss() } catch (_: Exception) {}
                    installApk(file)
                }
            } catch (e: Exception) {
                file.delete()
                runOnUiThread {
                    try { dialog.dismiss() } catch (_: Exception) {}
                    if (!downloadCanceled) {
                        Toast.makeText(this, "다운로드 실패: ${e.message ?: "알 수 없는 오류"}", Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                conn?.disconnect()
            }
        }.start()
    }

    private fun installApk(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
            Toast.makeText(this, "설치 화면을 열지 못했습니다", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private const val HOME_URL = "https://fronttime.kkhkkh-20.workers.dev/"
        private const val RELEASE_API = "https://api.github.com/repos/mdkdw1-ui/fronttime-app/releases/latest"
    }
}

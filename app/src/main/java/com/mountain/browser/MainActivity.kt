package com.mountain.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import java.net.URLEncoder
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private data class Tab(
        val id: Int,
        var title: String,
        var url: String,
        val webView: WebView
    )

    private val tabs = mutableListOf<Tab>()
    private var nextTabId = 1
    private var currentTabId = -1
    private var isDark = false

    private lateinit var root: LinearLayout
    private lateinit var toolbar: LinearLayout
    private lateinit var addressBar: EditText
    private lateinit var progress: ProgressBar
    private lateinit var content: FrameLayout
    private lateinit var tabStrip: HorizontalScrollView
    private lateinit var tabRow: LinearLayout
    private lateinit var bottomBar: LinearLayout

    private val prefs by lazy {
        getSharedPreferences("mountain_prefs", MODE_PRIVATE)
    }

    private val history by lazy {
        getSharedPreferences("mountain_history", MODE_PRIVATE)
    }

    private val bookmarks by lazy {
        getSharedPreferences("mountain_bookmarks", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        isDark = prefs.getBoolean("dark", false)
        AppCompatDelegate.setDefaultNightMode(
            if (isDark) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
        )

        buildUi()
        createTab("https://www.google.com", switchTo = true)
    }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun textView(text: String, size: Float = 14f): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(if (isDark) Color.WHITE else Color.rgb(18, 58, 102))
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun buildUi() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = if (isDark) Color.rgb(15, 20, 28) else Color.WHITE

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg())
            fitsSystemWindows = true
        }
        setContentView(root)

        toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(4))
            setBackgroundColor(surface())
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))

        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
        }

        val logo = ImageButton(this).apply {
            setImageResource(com.mountain.browser.R.drawable.ic_mountain)
            background = null
            contentDescription = "Mountain Browser"
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        top.addView(logo, LinearLayout.LayoutParams(dp(44), dp(44)))

        addressBar = EditText(this).apply {
            hint = "Search or enter website"
            textSize = 15f
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_GO
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_URI
            setPadding(dp(16), 0, dp(12), 0)
            setTextColor(if (isDark) Color.WHITE else Color.rgb(25, 35, 45))
            setHintTextColor(if (isDark) Color.LTGRAY else Color.GRAY)
            background = rounded(if (isDark) Color.rgb(35, 43, 54) else Color.rgb(239, 245, 251), dp(24))
        }
        top.addView(addressBar, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
            setMargins(dp(4), 0, dp(4), 0)
        })

        val menu = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_more)
            background = null
            contentDescription = "Menu"
            setColorFilter(if (isDark) Color.WHITE else Color.rgb(18, 58, 102))
        }
        menu.setOnClickListener { showMenu() }
        top.addView(menu, LinearLayout.LayoutParams(dp(46), dp(46)))

        toolbar.addView(top)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        toolbar.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))

        tabStrip = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(3), 0, 0)
        }
        tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        tabStrip.addView(tabRow)
        toolbar.addView(tabStrip, LinearLayout.LayoutParams(-1, dp(45)))

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        bottomBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setBackgroundColor(surface())
            setPadding(0, dp(3), 0, dp(3))
        }
        root.addView(bottomBar, LinearLayout.LayoutParams(-1, dp(58)))
        makeBottomButton("‹", "Back") { goBack() }
        makeBottomButton("›", "Forward") { goForward() }
        makeBottomButton("+", "New tab") { createTab("about:home", true) }
        makeBottomButton("↻", "Reload") { currentWebView()?.reload() }
        makeBottomButton("□", "Tabs") { showTabsDialog() }

        addressBar.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                event?.keyCode == KeyEvent.KEYCODE_ENTER) {
                openAddress(addressBar.text.toString())
                true
            } else false
        }
    }

    private fun makeBottomButton(symbol: String, description: String, action: () -> Unit) {
        val b = Button(this).apply {
            text = symbol
            textSize = 22f
            contentDescription = description
            background = null
            setTextColor(if (isDark) Color.WHITE else Color.rgb(18, 58, 102))
            setOnClickListener { action() }
        }
        bottomBar.addView(b, LinearLayout.LayoutParams(0, -1, 1f))
    }

    private fun rounded(color: Int, radius: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
            setStroke(dp(1), if (isDark) Color.rgb(70, 80, 95) else Color.rgb(215, 226, 238))
        }

    private fun bg() = if (isDark) Color.rgb(12, 16, 22) else Color.rgb(247, 249, 252)
    private fun surface() = if (isDark) Color.rgb(20, 26, 34) else Color.WHITE

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTab(url: String, switchTo: Boolean) {
        val web = WebView(this)
        web.layoutParams = FrameLayout.LayoutParams(-1, -1)
        configureWebView(web)

        val tab = Tab(nextTabId++, "New tab", url, web)
        tabs.add(tab)
        content.addView(web)

        if (switchTo) switchTab(tab.id)
        if (url == "about:home") showHome(web) else web.loadUrl(url)
        refreshTabs()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(web: WebView) {
        web.setBackgroundColor(bg())
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            builtInZoomControls = false
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mediaPlaybackRequiresUserGesture = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return false
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                updateCurrentUrl(url)
                progress.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String) {
                updateCurrentUrl(url)
                progress.visibility = View.GONE
                val t = tabFor(view)
                t?.title = view.title?.takeIf { it.isNotBlank() } ?: "New tab"
                t?.url = url
                if (url.isNotBlank() && url != "about:blank" && url != "about:home") {
                    history.edit().putString(System.currentTimeMillis().toString(),
                        "${view.title ?: url}\t$url").apply()
                }
                refreshTabs()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    progress.visibility = View.GONE
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message
            ): Boolean {
                createTab("about:blank", true)
                val transport = resultMsg.obj as WebView.WebViewTransport
                transport.webView = currentWebView()
                resultMsg.sendToTarget()
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                request.deny()
            }

            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ -> result.confirm() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }
        }

        web.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val request = DownloadManager.Request(Uri.parse(url))
                .setMimeType(mimeType)
                .setTitle(URLUtil.guessFileName(url, contentDisposition, mimeType))
                .setDescription("Downloading with Mountain Browser")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .addRequestHeader("User-Agent", userAgent)
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    URLUtil.guessFileName(url, contentDisposition, mimeType)
                )
            (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            Toast.makeText(this, "Download started", Toast.LENGTH_SHORT).show()
        })
    }

    private fun showHome(web: WebView) {
        val html = """
            <!doctype html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width,initial-scale=1">
              <style>
                body{font-family:sans-serif;margin:0;padding:28px;background:${if (isDark) "#0c1016" else "#f7f9fc"};color:${if (isDark) "#fff" else "#123a66"}}
                .wrap{max-width:760px;margin:auto;text-align:center}
                .logo{font-size:58px;margin-top:30px}
                h1{margin:8px 0 2px;font-size:30px}
                p{color:${if (isDark) "#b9c4d2" else "#60758c"}}
                .search{margin:28px 0;padding:17px;border-radius:28px;background:${if (isDark) "#232b36" else "#fff"};box-shadow:0 3px 16px rgba(0,0,0,.08)}
                .chips{display:flex;flex-wrap:wrap;justify-content:center;gap:10px}
                button{padding:12px 17px;border:0;border-radius:22px;background:${if (isDark) "#263f5b" else "#eaf4ff"};color:${if (isDark) "#fff" else "#123a66"}}
              </style>
            </head>
            <body><div class="wrap">
              <div class="logo">🏔️</div>
              <h1>Mountain Browser</h1>
              <p>Fast, simple and focused browsing.</p>
              <div class="search">Use the address bar above to search the web</div>
              <div class="chips">
                <button onclick="location.href='https://www.google.com'">Google</button>
                <button onclick="location.href='https://www.youtube.com'">YouTube</button>
                <button onclick="location.href='https://www.wikipedia.org'">Wikipedia</button>
              </div>
            </div></body></html>
        """.trimIndent()
        web.loadDataWithBaseURL("https://mountain.browser/", html, "text/html", "UTF-8", null)
    }

    private fun currentWebView(): WebView? =
        tabs.firstOrNull { it.id == currentTabId }?.webView

    private fun tabFor(view: WebView): Tab? = tabs.firstOrNull { it.webView == view }

    private fun updateCurrentUrl(url: String) {
        if (tabs.none { it.id == currentTabId }) return
        tabs.first { it.id == currentTabId }.url = url
        addressBar.setText(if (url == "about:home") "" else url)
        addressBar.setSelection(addressBar.text.length)
    }

    private fun switchTab(id: Int) {
        val target = tabs.firstOrNull { it.id == id } ?: return
        currentTabId = id
        tabs.forEach { it.webView.visibility = if (it.id == id) View.VISIBLE else View.GONE }
        addressBar.setText(if (target.url == "about:home") "" else target.url)
        refreshTabs()
    }

    private fun refreshTabs() {
        tabRow.removeAllViews()
        tabs.forEach { t ->
            val b = TextView(this).apply {
                text = "  ${(t.title.ifBlank { "New tab" }).take(18)}  ×  "
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (t.id == currentTabId) Color.WHITE else if (isDark) Color.LTGRAY else Color.DKGRAY)
                background = rounded(
                    if (t.id == currentTabId) Color.rgb(46, 115, 184)
                    else if (isDark) Color.rgb(35, 43, 54) else Color.rgb(239, 245, 251),
                    dp(18)
                )
                setPadding(dp(8), 0, dp(8), 0)
                setOnClickListener { switchTab(t.id) }
                setOnLongClickListener {
                    closeTab(t.id)
                    true
                }
            }
            tabRow.addView(b, LinearLayout.LayoutParams(dp(180), dp(38)).apply {
                setMargins(dp(4), 0, dp(4), 0)
            })
        }
        val add = TextView(this).apply {
            text = "+"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(if (isDark) Color.WHITE else Color.rgb(18, 58, 102))
            setOnClickListener { createTab("about:home", true) }
        }
        tabRow.addView(add, LinearLayout.LayoutParams(dp(48), dp(38)))
    }

    private fun closeTab(id: Int) {
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0) return
        val wasCurrent = tabs[index].id == currentTabId
        val w = tabs[index].webView
        content.removeView(w)
        w.destroy()
        tabs.removeAt(index)

        if (tabs.isEmpty()) {
            createTab("about:home", true)
        } else if (wasCurrent) {
            switchTab(tabs[minOf(index, tabs.lastIndex)].id)
        }
        refreshTabs()
    }

    private fun goBack() {
        currentWebView()?.let {
            if (it.canGoBack()) it.goBack() else Toast.makeText(this, "No previous page", Toast.LENGTH_SHORT).show()
        }
    }

    private fun goForward() {
        currentWebView()?.let {
            if (it.canGoForward()) it.goForward() else Toast.makeText(this, "No next page", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAddress(input: String) {
        val q = input.trim()
        if (q.isEmpty()) return
        val url = when {
            q.startsWith("http://") || q.startsWith("https://") -> q
            q.contains(".") && !q.contains(" ") -> "https://$q"
            else -> "https://www.google.com/search?q=${URLEncoder.encode(q, "UTF-8")}"
        }
        currentWebView()?.loadUrl(url)
    }

    private fun showMenu() {
        val items = arrayOf(
            "New tab",
            "Bookmarks",
            "History",
            "Find in page",
            "Share page",
            "Copy URL",
            "Desktop site",
            "Add bookmark",
            "Settings"
        )

        android.app.AlertDialog.Builder(this)
            .setTitle("Mountain Browser")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> createTab("about:home", true)
                    1 -> showBookmarks()
                    2 -> showHistory()
                    3 -> findInPage()
                    4 -> sharePage()
                    5 -> copyUrl()
                    6 -> toggleDesktop()
                    7 -> addBookmark()
                    8 -> showSettings()
                }
            }.show()
    }

    private fun addBookmark() {
        val w = currentWebView() ?: return
        val url = w.url ?: return
        bookmarks.edit().putString(url, w.title ?: url).apply()
        Toast.makeText(this, "Bookmark saved", Toast.LENGTH_SHORT).show()
    }

    private fun showBookmarks() {
        val entries = bookmarks.all.entries.toList()
        if (entries.isEmpty()) {
            Toast.makeText(this, "No bookmarks yet", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = entries.map { "${it.value}\n${it.key}" }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Bookmarks")
            .setItems(labels) { _, which -> currentWebView()?.loadUrl(entries[which].key) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showHistory() {
        val entries = history.all.entries.sortedByDescending { it.key.toLongOrNull() ?: 0L }.take(100)
        if (entries.isEmpty()) {
            Toast.makeText(this, "No history yet", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = entries.map {
            val parts = it.value.toString().split("\t", limit = 2)
            parts.firstOrNull().orEmpty().take(55)
        }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("History")
            .setItems(labels) { _, which ->
                val parts = entries[which].value.toString().split("\t", limit = 2)
                if (parts.size == 2) currentWebView()?.loadUrl(parts[1])
            }
            .setNeutralButton("Clear") { _, _ ->
                history.edit().clear().apply()
                Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun findInPage() {
        val input = EditText(this).apply { hint = "Find text" }
        android.app.AlertDialog.Builder(this)
            .setTitle("Find in page")
            .setView(input)
            .setPositiveButton("Find") { _, _ ->
                currentWebView()?.findAllAsync(input.text.toString())
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun sharePage() {
        val w = currentWebView() ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, w.title ?: "Mountain Browser")
            putExtra(Intent.EXTRA_TEXT, w.url ?: "")
        }
        startActivity(Intent.createChooser(intent, "Share page"))
    }

    private fun copyUrl() {
        val url = currentWebView()?.url ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("URL", url))
        Toast.makeText(this, "URL copied", Toast.LENGTH_SHORT).show()
    }

    private fun toggleDesktop() {
        val w = currentWebView() ?: return
        val desktop = !prefs.getBoolean("desktop", false)
        prefs.edit().putBoolean("desktop", desktop).apply()
        w.settings.userAgentString = if (desktop) {
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131 Safari/537.36"
        } else {
            null
        }
        w.reload()
        Toast.makeText(this, if (desktop) "Desktop site enabled" else "Desktop site disabled", Toast.LENGTH_SHORT).show()
    }

    private fun showSettings() {
        val options = arrayOf(
            "Dark mode",
            "Clear browsing history",
            "Clear bookmarks",
            "Use desktop site by default"
        )
        val checked = booleanArrayOf(
            isDark,
            false,
            false,
            prefs.getBoolean("desktop", false)
        )

        android.app.AlertDialog.Builder(this)
            .setTitle("Settings")
            .setMultiChoiceItems(options, checked) { _, which, value ->
                when (which) {
                    0 -> {
                        isDark = value
                        prefs.edit().putBoolean("dark", isDark).apply()
                        recreate()
                    }
                    1 -> if (value) history.edit().clear().apply()
                    2 -> if (value) bookmarks.edit().clear().apply()
                    3 -> prefs.edit().putBoolean("desktop", value).apply()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showTabsDialog() {
        val labels = tabs.mapIndexed { index, t ->
            "${index + 1}. ${t.title.ifBlank { "New tab" }.take(40)}"
        }.toTypedArray()

        android.app.AlertDialog.Builder(this)
            .setTitle("${tabs.size} tab${if (tabs.size == 1) "" else "s"}")
            .setItems(labels) { _, which -> switchTab(tabs[which].id) }
            .setPositiveButton("New tab") { _, _ -> createTab("about:home", true) }
            .setNegativeButton("Close", null)
            .show()
    }

    override fun onDestroy() {
        tabs.forEach { it.webView.destroy() }
        tabs.clear()
        super.onDestroy()
    }
}

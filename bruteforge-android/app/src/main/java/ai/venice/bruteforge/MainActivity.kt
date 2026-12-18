package ai.venice.bruteforge

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var prefs: Prefs
    private lateinit var bridge: Bridge
    private lateinit var storage: Storage

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val copied = storage.importWordlist(uri) ?: throw IllegalStateException("ফাইল ইমপোর্ট করা যায়নি")
            bridge.emit("detect", mapOf("picked" to copied.absolutePath, "name" to copied.name, "lines" to copied.lineCount()))
        } catch (e: Exception) {
            bridge.emit("toast", mapOf("msg" to (e.message ?: "ফাইল পড়া যায়নি"), "bad" to true))
        }
    }

    private val saveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val pending = storage.pendingExport
        storage.pendingExport = null
        if (uri == null) return@registerForActivityResult
        try {
            storage.exportTo(uri, pending)
            bridge.emit("toast", mapOf("msg" to "ফাইল সফলভাবে সেভ হয়েছে"))
        } catch (e: Exception) {
            bridge.emit("toast", mapOf("msg" to (e.message ?: "ফাইল সেভ করা যায়নি"), "bad" to true))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        storage = Storage(this)

        WindowCompat.setDecorFitsSystemWindows(window, true)
        web = WebView(this)
        setContentView(web)
        bridge = Bridge(this, web, prefs, storage)

        WebView.setWebContentsDebuggingEnabled(false)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        web.addJavascriptInterface(bridge, "BF")
        var startupBootstrapStarted = false
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                if (!startupBootstrapStarted && url.startsWith("file:///android_asset/ui/")) {
                    startupBootstrapStarted = true
                    bridge.ensureRuntimeOnStartup()
                }
            }
        }
        web.loadUrl("file:///android_asset/ui/index.html")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
        }
        if (prefs.keepAwake) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun openPicker() = pickFile.launch(arrayOf("text/plain", "text/*", "application/octet-stream"))

    fun openSaveDialog(suggested: String) {
        saveFile.launch(suggested)
    }

    fun webView(): WebView = web

    fun applyKeepAwake(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}

package ai.venice.bruteforge

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.WebView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var prefs: Prefs
    private lateinit var bridge: Bridge
    private lateinit var storage: Storage

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val copied = storage.importWordlist(uri)
        if (copied != null) {
            bridge.emit("detect", mapOf("picked" to copied.name, "lines" to copied.lineCount()))
        } else {
            bridge.emit("toast", mapOf("msg" to "ফাইল পড়া যায়নি", "bad" to true))
        }
    }

    private val saveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        uri?.let { storage.exportTo(it, bridge.pendingExport) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        storage = Storage(this)
        bridge = Bridge(this, web(), prefs, storage)

        WindowCompat.setDecorFitsSystemWindows(window, true)
        web = WebView(this).also { setContentView(it) }
        WebView.setWebContentsDebuggingEnabled(true)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        web.addJavascriptInterface(bridge, "BF")
        web.loadUrl("file:///android_asset/ui/index.html")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
        }
        if (prefs.keepAwake) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun web(): WebView {
        if (!::web.isInitialized) {
            web = WebView(this)
        }
        return web
    }

    fun openPicker() = pickFile.launch(arrayOf("*/*"))

    fun openSaveDialog(suggested: String) {
        saveFile.launch(suggested)
    }

    fun webView(): WebView = web

    fun applyKeepAwake(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}

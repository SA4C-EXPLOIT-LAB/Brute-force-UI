package ai.venice.bruteforge

import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Bridge(
    private val activity: MainActivity,
    private val web: WebView,
    private val prefs: Prefs,
    private val storage: Storage
) {
    private val tools = ToolManager(activity, storage, ::emit)
    private val runtime = RuntimeManager(storage, ::emit)
    private val notifier = Notifier(activity, prefs)
    private val diagnostics = Diagnostics(activity)
    private val runner = Runner(activity, storage, prefs, tools, runtime, ::emit, notifier, diagnostics)
    private val reports = ReportEngine(activity, storage)
    private var lastJob: Job? = null

    init { storage.seedBundledLists() }

    fun ensureRuntimeOnStartup() { runtime.install() }

    fun emit(type: String, payload: Map<String, Any?>) {
        if (type == "toast" && payload["bad"] == true) {
            diagnostics.record("app_error", mapOf("message" to (payload["msg"]?.toString()?.take(160) ?: "unknown")))
        }
        val json = JSONObject(payload).toString()
        val safeType = JSONObject.quote(type)
        activity.runOnUiThread {
            web.evaluateJavascript("window.BFUI&&window.BFUI.event($safeType,$json)", null)
        }
    }

    // WebView's Java bridge handles fixed String parameters more reliably than Kotlin varargs.
    @JavascriptInterface
    fun call(method: String, arg0: String?, arg1: String?, arg2: String?): String {
        val args = arrayOf(arg0.orEmpty(), arg1.orEmpty(), arg2.orEmpty())
        return try {
            when (method) {
                "tools" -> JSONObject()
                    .put("tools", JSONArray(tools.catalog.map {
                        JSONObject().put("id", it.getString("id"))
                            .put("name", it.getString("name"))
                            .put("desc", it.optString("desc"))
                            .put("mode", it.optString("mode"))
                    }))
                    .put("installed", JSONObject(tools.catalog.associate {
                        it.getString("id") to tools.installed(it.getString("id"))
                    })).toString()

                "download" -> { diagnostics.record("tool_download_requested", mapOf("tool" to args[0])); tools.download(args[0]); ok() }
                "installRuntime" -> { runtime.install(); ok() }
                "pickWordlist" -> {
                    activity.runOnUiThread {
                        try { activity.openPicker() }
                        catch (e: Exception) {
                            emit("toast", mapOf("msg" to (e.message ?: "ফাইল পিকার খোলা যায়নি"), "bad" to true))
                        }
                    }
                    ok()
                }

                "logs" -> JSONObject().put("logs", JSONArray(diagnostics.read())).toString()
                "clearLogs" -> { diagnostics.clear(); diagnostics.record("logs_cleared"); ok() }
                "logEvent" -> { diagnostics.record(args[0].take(80)); ok() }

                "wordlists" -> JSONObject().put("wordlists",
                    JSONArray(storage.lists.listFiles()?.filter { it.isFile }?.map {
                        JSONObject().put("name", it.name).put("path", it.absolutePath)
                    } ?: emptyList<JSONObject>())).toString()

                "saveWordlist" -> { storage.saveWordlist(args[0], args[1]); ok() }

                "detect" -> {
                    val d = Detector.detect(args[0], prefs.defaultWordlist)
                    JSONObject().put("protocol", d.protocol).put("host", d.host)
                        .put("port", d.port).put("path", d.path).put("tools", JSONArray(d.tools))
                        .put("wordlist", d.wordlist).put("kind", d.kind).toString()
                }

                "start" -> {
                    val id = Randomizer.jobId()
                    val job = Job.from(args[0], id)
                    lastJob = job
                    diagnostics.record("job_requested", mapOf("jobId" to id, "tools" to job.tools.joinToString(",")))
                    runner.start(job)
                    JSONObject().put("jobId", id).toString()
                }

                "stop" -> { runner.stop(args[0]); ok() }

                "report" -> {
                    val job = lastJob ?: throw IllegalStateException("রিপোর্ট তৈরির জন্য কোনো রান নেই")
                    val file = reports.generate(job, runner.results(job.id), args[1], args[2])
                    JSONObject().put("path", file.absolutePath).toString()
                }

                "share" -> { reports.share(File(args[0])); ok() }
                "saveAs" -> {
                    val f = File(args[0])
                    require(f.isFile) { "রিপোর্ট ফাইল পাওয়া যায়নি" }
                    storage.pendingExport = f
                    activity.runOnUiThread {
                        try { activity.openSaveDialog(f.name) }
                        catch (e: Exception) {
                            storage.pendingExport = null
                            emit("toast", mapOf("msg" to (e.message ?: "সেভ ডায়ালগ খোলা যায়নি"), "bad" to true))
                        }
                    }
                    ok()
                }

                "prefs" -> JSONObject(prefs.snapshot()).toString()
                "setPref" -> {
                    when (args[0]) {
                        "keepAwake" -> {
                            prefs.keepAwake = args[1].toBoolean()
                            activity.runOnUiThread { activity.applyKeepAwake(prefs.keepAwake) }
                        }
                        "autoStart" -> prefs.autoStart = args[1].toBoolean()
                        "notify" -> prefs.notify = args[1].toBoolean()
                        "maxResults" -> prefs.maxResults = args[1].toIntOrNull()?.coerceIn(1, 10000) ?: 2000
                        "maxTime" -> prefs.maxTime = args[1].toIntOrNull()?.coerceIn(1, 240) ?: 30
                        "defaultWordlist" -> prefs.defaultWordlist = args[1]
                        else -> throw IllegalArgumentException("অজানা সেটিংস")
                    }
                    ok()
                }
                else -> JSONObject().put("error", "অজানা অপারেশন: $method").toString()
            }
        } catch (e: Throwable) {
            JSONObject().put("error", e.message ?: e.javaClass.simpleName).toString()
        }
    }

    private fun ok() = JSONObject().put("ok", true).toString()
}

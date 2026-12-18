package ai.venice.bruteforge

import android.webkit.JavascriptInterface
import android.webkit.WebView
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
    private val runner = Runner(activity, storage, prefs, tools, runtime, ::emit, notifier)
    private val reports = ReportEngine(activity, storage)
    private var lastJob: Job? = null

    init {
        storage.seedBundledLists()
    }

    fun emit(type: String, payload: Map<String, Any?>) {
        val json = JSONObject(payload as Map<*, *>).toString()
        activity.runOnUiThread {
            web.evaluateJavascript("window.BFUI&&window.BFUI.event('$type',$json)", null)
        }
    }

    @JavascriptInterface
    fun call(method: String, vararg args: String): String = try {
        when (method) {
            "tools" -> JSONObject()
                .put("tools", tools.catalog.map {
                    JSONObject()
                        .put("id", it.getString("id"))
                        .put("name", it.getString("name"))
                        .put("desc", it.optString("desc"))
                        .put("mode", it.optString("mode"))
                })
                .put("installed", JSONObject(tools.catalog.associate { it.getString("id") to tools.installed(it.getString("id")) }))
                .toString()

            "download" -> { tools.download(args[0]); ok() }

            "installRuntime" -> { runtime.install(); ok() }

            "pickWordlist" -> { activity.openPicker(); ok() }

            "wordlists" -> JSONObject().put("wordlists", storage.lists.listFiles()?.filter { it.isFile }?.map {
                JSONObject().put("name", it.name).put("path", it.absolutePath)
            } ?: emptyList<JSONObject>()).toString()

            "saveWordlist" -> {
                storage.saveWordlist(args[0], args[1]); ok()
            }

            "detect" -> {
                val d = Detector.detect(args[0], prefs.defaultWordlist)
                JSONObject()
                    .put("protocol", d.protocol).put("host", d.host).put("port", d.port)
                    .put("path", d.path).put("tools", d.tools).put("wordlist", d.wordlist)
                    .put("kind", d.kind).toString()
            }

            "start" -> {
                val id = Randomizer.jobId()
                val job = Job.from(args[0], id)
                lastJob = job
                runner.start(job)
                JSONObject().put("jobId", id).toString()
            }

            "stop" -> { runner.stop(args[0]); ok() }

            "report" -> {
                val job = lastJob ?: throw IllegalStateException("রান নেই")
                val file = reports.generate(job, runner.results(job.id), args[1], args.getOrElse(2) { "" })
                JSONObject().put("path", file.absolutePath).toString()
            }

            "share" -> { reports.share(File(args[0])); ok() }

            "saveAs" -> {
                val f = File(args[0])
                storage.pendingExport = f
                activity.openSaveDialog(f.name)
                ok()
            }

            "prefs" -> JSONObject(prefs.snapshot() as Map<*, *>).toString()

            "setPref" -> {
                when (args[0]) {
                    "keepAwake" -> { prefs.keepAwake = args[1].toBoolean(); activity.applyKeepAwake(prefs.keepAwake) }
                    "autoStart" -> prefs.autoStart = args[1].toBoolean()
                    "notify" -> prefs.notify = args[1].toBoolean()
                    "maxResults" -> prefs.maxResults = args[1].toIntOrNull() ?: 2000
                    "maxTime" -> prefs.maxTime = args[1].toIntOrNull() ?: 30
                    "defaultWordlist" -> prefs.defaultWordlist = args[1]
                }
                ok()
            }

            else -> ok()
        }
    } catch (e: Exception) {
        JSONObject().put("error", e.message ?: "ত্রুটি").toString()
    }

    private fun ok() = JSONObject().put("ok", true).toString()
}

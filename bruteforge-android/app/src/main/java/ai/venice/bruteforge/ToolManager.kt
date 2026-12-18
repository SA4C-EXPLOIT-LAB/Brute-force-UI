package ai.venice.bruteforge

import android.content.Context
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

class ToolManager(
    private val ctx: Context,
    private val storage: Storage,
    private val emit: (String, Map<String, Any?>) -> Unit
) {
    val catalog: List<JSONObject> = loadCatalog()

    private fun loadCatalog(): List<JSONObject> {
        val text = ctx.assets.open("tools.json").bufferedReader().use { it.readText() }
        val arr = JSONObject(text).getJSONArray("tools")
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }

    fun installed(id: String): Boolean {
        val entry = catalog.firstOrNull { it.getString("id") == id } ?: return false
        if (entry.optString("mode") == "runtime") {
            return File(storage.rootfs, "usr/bin/" + entry.getString("binary")).exists()
        }
        return File(storage.bin, entry.getString("binary")).canExecute()
    }

    fun download(id: String) {
        val entry = catalog.firstOrNull { it.getString("id") == id }
            ?: throw IllegalArgumentException("অজানা টুল: $id")
        Thread {
            try {
                if (entry.optString("mode") == "runtime") {
                    RuntimeManager(storage, emit).ensurePackage(entry.getString("runtimePkg"))
                    emit("toast", mapOf("msg" to "${entry.getString("name")} ইনস্টলড"))
                    emit("tools", mapOf("reload" to true))
                    return@Thread
                }
                val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull { entry.getJSONObject("urls").has(it) }
                    ?: throw IllegalStateException("এই CPU-র জন্য বিল্ড নেই")
                val url = entry.getJSONObject("urls").getString(abi)
                val archive = File(ctx.cacheDir, "dl-" + entry.getString("id"))
                fetch(url, archive)

                when (entry.optString("archive")) {
                    "zip" -> unzip(archive, storage.bin)
                    else -> untar(archive, storage.bin)
                }
                val binary = File(storage.bin, entry.getString("binary"))
                if (!binary.exists()) {
                    val found = storage.bin.walk().firstOrNull { it.name == entry.getString("binary") }
                        ?: throw IllegalStateException("বাইনারি পাওয়া যায়নি")
                    if (found.parentFile != storage.bin) found.copyTo(binary, overwrite = true)
                }
                binary.setExecutable(true)
                archive.delete()
                emit("toast", mapOf("msg" to "${entry.getString("name")} প্রস্তুত"))
                emit("tools", mapOf("reload" to true))
            } catch (e: Exception) {
                emit("toast", mapOf("msg" to "ডাউনলোড ব্যর্থ: ${e.message}", "bad" to true))
            }
        }.start()
    }

    private fun fetch(url: String, dest: File) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        conn.setRequestProperty("User-Agent", "BruteForge/1.0")
        conn.inputStream.use { input -> dest.outputStream().use { input.copyTo(it) } }
        conn.disconnect()
    }

    private fun untar(archive: File, dest: File) {
        TarArchiveInputStream(GzipCompressorInputStream(archive.inputStream())).use { tar ->
            var entry = tar.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = File(dest, File(entry.name).name)
                    out.outputStream().use { tar.copyTo(it) }
                    out.setExecutable(true)
                }
                entry = tar.nextEntry
            }
        }
    }

    private fun unzip(archive: File, dest: File) {
        ZipInputStream(archive.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = File(dest, File(entry.name).name)
                    out.outputStream().use { zip.copyTo(it) }
                    out.setExecutable(true)
                }
                entry = zip.nextEntry
            }
        }
    }
}

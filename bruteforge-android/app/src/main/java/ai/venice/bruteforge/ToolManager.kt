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
        val binary = entry.getString("binary")
        val runtimeMode = entry.optString("mode") == "runtime"
        val executable = if (runtimeMode) File(storage.rootfs, "usr/bin/$binary") else File(storage.bin, binary)
        if (!executable.isFile || !executable.canExecute()) return false

        val runtime = RuntimeManager(storage, emit)
        if (!runtime.ready) return false
        val probeArg = when (id) {
            "hydra", "medusa" -> "-h"
            "dirsearch" -> "--version"
            else -> "--help"
        }
        val probeLog = File(ctx.cacheDir, "probe-$id.log")
        return try {
            val commandPath = if (runtimeMode) binary else "/tools/$binary"
            val command = runtime.prefix(listOf(commandPath, probeArg))
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(probeLog)
                .apply {
                    environment()["PROOT_NO_SECCOMP"] = "1"
                    environment()["PROOT_LOADER"] = runtime.prootLoader.absolutePath
                }
                .start()
            val finished = process.waitFor(8, java.util.concurrent.TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                false
            } else {
                val output = if (probeLog.isFile) probeLog.readText() else ""
                process.exitValue() != 127 &&
                    output.isNotBlank() &&
                    !output.contains("not found", ignoreCase = true) &&
                    !output.contains("error while loading shared libraries", ignoreCase = true)
            }
        } catch (_: Exception) {
            false
        } finally {
            probeLog.delete()
        }
    }

    fun download(id: String) {
        val entry = catalog.firstOrNull { it.getString("id") == id }
            ?: throw IllegalArgumentException("অজানা টুল: $id")
        Thread {
            try {
                val runtime = RuntimeManager(storage, emit)
                emit("toolDownload", mapOf("id" to id, "status" to "starting", "message" to "ইনস্টল শুরু হয়েছে"))
                if (entry.optString("mode") == "runtime") {
                    emit("toolDownload", mapOf("id" to id, "status" to "installing", "message" to "রানটাইম প্যাকেজ ইনস্টল হচ্ছে"))
                    runtime.ensurePackage(entry.getString("runtimePkg"))
                    check(installed(id)) {
                        "${entry.getString("name")} প্যাকেজ ইনস্টল হয়েছে, কিন্তু executable চালিয়ে যাচাই করা যায়নি"
                    }
                    emit("toolDownload", mapOf("id" to id, "status" to "success", "message" to "ইনস্টল ও executable যাচাই সফল"))
                    emit("toast", mapOf("msg" to "${entry.getString("name")} ইনস্টলড ও যাচাইকৃত"))
                    emit("tools", mapOf("reload" to true))
                    return@Thread
                }

                // GitHub Linux release assets are Linux ELF files, not Android/Bionic executables.
                // Run them inside the app's Alpine userspace through PRoot instead of ProcessBuilder directly.
                runtime.ensureReady()
                val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull { entry.getJSONObject("urls").has(it) }
                    ?: throw IllegalStateException("এই CPU-র জন্য বিল্ড নেই")
                val url = entry.getJSONObject("urls").getString(abi)
                val archive = File(ctx.cacheDir, "dl-" + entry.getString("id"))
                emit("toolDownload", mapOf("id" to id, "status" to "downloading", "message" to "প্যাকেজ ডাউনলোড হচ্ছে ($abi)"))
                fetch(url, archive)

                emit("toolDownload", mapOf("id" to id, "status" to "extracting", "message" to "আর্কাইভ খোলা হচ্ছে"))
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
                check(binary.isFile) { "ডাউনলোড করা executable ফাইল পাওয়া যায়নি" }
                check(binary.setExecutable(true) || binary.canExecute()) { "ফাইলের executable permission সেট করা যায়নি" }
                emit("toolDownload", mapOf("id" to id, "status" to "verifying", "message" to "Linux Runtime-এ executable পরীক্ষা হচ্ছে"))
                check(installed(id)) { "${entry.getString("name")} ডাউনলোড হয়েছে, কিন্তু Linux Runtime-এ চালিয়ে যাচাই করা যায়নি" }
                archive.delete()
                emit("toolDownload", mapOf("id" to id, "status" to "success", "message" to "ডাউনলোড, ইনস্টল ও executable যাচাই সফল"))
                emit("toast", mapOf("msg" to "${entry.getString("name")} ইনস্টলড ও যাচাইকৃত"))
                emit("tools", mapOf("reload" to true))
            } catch (e: Exception) {
                val reason = e.message ?: e.javaClass.simpleName
                emit("toolDownload", mapOf("id" to id, "status" to "failed", "message" to reason))
                emit("toast", mapOf("msg" to "ডাউনলোড ব্যর্থ: $reason", "bad" to true))
            }
        }.start()
    }

    private fun fetch(url: String, dest: File) {
        val temp = File(dest.parentFile, dest.name + ".part")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 30000
            readTimeout = 120000
            setRequestProperty("User-Agent", "BruteForge/1.0")
        }
        try {
            val code = conn.responseCode
            check(code in 200..299) { "ডাউনলোড সার্ভার HTTP $code দিয়েছে" }
            conn.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
            check(temp.length() > 0L) { "ডাউনলোড করা ফাইল খালি" }
            if (dest.exists()) check(dest.delete()) { "পুরোনো আর্কাইভ সরানো যায়নি" }
            check(temp.renameTo(dest)) { "ডাউনলোড আর্কাইভ সংরক্ষণ করা যায়নি" }
        } finally {
            temp.delete()
            conn.disconnect()
        }
    }

    private fun untar(archive: File, dest: File) {
        TarArchiveInputStream(GzipCompressorInputStream(archive.inputStream())).use { tar ->
            var entry = tar.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = File(dest, File(entry.name).name)
                    out.outputStream().use { output -> copyCurrentEntry(tar, output) }
                    out.setExecutable(true)
                }
                entry = tar.nextEntry
            }
        }
    }

    private fun copyCurrentEntry(input: java.io.InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count > 0) output.write(buffer, 0, count)
        }
    }

    private fun unzip(archive: File, dest: File) {
        ZipInputStream(archive.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = File(dest, File(entry.name).name)
                    out.outputStream().use { output -> copyCurrentEntry(zip, output) }
                    out.setExecutable(true)
                }
                entry = zip.nextEntry
            }
        }
    }
}

package ai.venice.bruteforge

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class Storage(private val ctx: Context) {

    val root: File = File(ctx.filesDir, "bf").apply { mkdirs() }
    val bin: File = File(ctx.filesDir, "bin").apply { mkdirs() }
    val lists: File = File(root, "lists").apply { mkdirs() }
    val runs: File = File(root, "runs").apply { mkdirs() }
    val reports: File = File(ctx.filesDir, "reports").apply { mkdirs() }
    val rootfs: File = File(ctx.filesDir, "rootfs")

    var pendingExport: File? = null

    fun seedBundledLists() {
        val dirs = listOf(
            "dirs-small.txt" to "admin\nlogin\napi\nbackup\n.git/config\nrobots.txt\nwp-admin\nconfig.php\nuploads\n",
            "users-small.txt" to "admin\nroot\nuser\ntest\nguest\\ubuntu\n",
            "pass-small.txt" to "123456\npassword\nadmin\nroot\nletmein\nqwerty\n"
        )
        for ((name, body) in dirs) {
            val f = File(lists, name)
            if (!f.exists()) f.writeText(body)
        }
    }

    fun importWordlist(uri: Uri): File? {
        val name = "imported-" + System.currentTimeMillis() + "-" + System.nanoTime() + ".txt"
        val dest = File(lists, name)
        val temp = File(lists, ".$name.tmp")
        return try {
            val input = ctx.contentResolver.openInputStream(uri)
                ?: throw IOException("নির্বাচিত ফাইলটি পড়া যাচ্ছে না")
            input.use { source ->
                temp.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_IMPORT_BYTES) throw IOException("ফাইলটি ৬৪ MB সীমা অতিক্রম করেছে")
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (temp.length() == 0L) throw IOException("খালি ফাইল ইমপোর্ট করা যাবে না")
            moveReplace(temp, dest)
            dest
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }

    fun saveWordlist(name: String, body: String): File {
        val candidate = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "custom.txt" }
        val safe = if (candidate == "." || candidate == "..") "custom.txt" else candidate
        val dest = File(lists, safe)
        val temp = File(lists, ".$safe-${System.nanoTime()}.tmp")
        try {
            temp.writeText(body)
            moveReplace(temp, dest)
            return dest
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }

    private fun moveReplace(source: File, destination: File) {
        try {
            Files.move(source.toPath(), destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    fun exportTo(uri: Uri, file: File?) {
        val src = file ?: throw IOException("এক্সপোর্ট করার ফাইল পাওয়া যায়নি")
        if (!src.isFile || !src.canRead()) throw IOException("এক্সপোর্ট ফাইল পড়া যাচ্ছে না")
        val output = ctx.contentResolver.openOutputStream(uri)
            ?: throw IOException("নির্বাচিত স্থানে ফাইল লেখা যাচ্ছে না")
        output.use { out -> src.inputStream().buffered().use { it.copyTo(out) } }
    }

    fun runDir(jobId: String): File = File(runs, jobId).apply { mkdirs() }

    companion object {
        private const val MAX_IMPORT_BYTES = 64L * 1024L * 1024L
    }
}

fun File.lineCount(): Int = try {
    bufferedReader().useLines { lines -> lines.count { it.isNotBlank() } }
} catch (e: Exception) {
    0
}

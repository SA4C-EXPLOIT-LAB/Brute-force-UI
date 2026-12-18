package ai.venice.bruteforge

import android.content.Context
import android.net.Uri
import java.io.File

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

    fun importWordlist(uri: Uri): File? = try {
        val name = "imported-" + System.currentTimeMillis() + ".txt"
        val dest = File(lists, name)
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        }
        if (dest.exists() && dest.length() > 0) dest else null
    } catch (e: Exception) {
        null
    }

    fun saveWordlist(name: String, body: String): File {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "custom.txt" }
        val f = File(lists, safe)
        f.writeText(body)
        return f
    }

    fun exportTo(uri: Uri, file: File?) {
        val src = file ?: return
        ctx.contentResolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
    }

    fun runDir(jobId: String): File = File(runs, jobId).apply { mkdirs() }
}

fun File.lineCount(): Int = try {
    bufferedReader().useLines { lines -> lines.count { it.isNotBlank() } }
} catch (e: Exception) {
    0
}

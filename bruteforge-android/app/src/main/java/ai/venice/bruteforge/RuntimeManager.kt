package ai.venice.bruteforge

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class RuntimeManager(
    private val storage: Storage,
    private val emit: (String, Map<String, Any?>) -> Unit
) {
    companion object {
        const val PROOT_URL = "https://github.com/termux/proot/releases/download/v5.1.107-64/proot-arm64-static"
        const val ROOTFS_URL = "https://dl-cdn.alpinelinux.org/alpine/v3.20/releases/aarch64/alpine-minirootfs-3.20.3-aarch64.tar.gz"
    }

    val proot: File get() = File(storage.bin, "proot")
    val ready: Boolean get() = proot.exists() && File(storage.rootfs, "bin/sh").exists()

    fun install() {
        Thread {
            try {
                if (!proot.exists()) {
                    emit("runtime", mapOf("line" to "proot ডাউনলোড হচ্ছে…"))
                    fetch(PROOT_URL, proot)
                    proot.setExecutable(true)
                }
                if (!File(storage.rootfs, "bin/sh").exists()) {
                    emit("runtime", mapOf("line" to "Alpine রুটফস ডাউনলোড হচ্ছে…"))
                    val tar = File(storage.bin, "rootfs.tar.gz")
                    fetch(ROOTFS_URL, tar)
                    storage.rootfs.mkdirs()
                    extract(tar, storage.rootfs)
                    tar.delete()
                }
                emit("runtime", mapOf("line" to "apk আপডেট…"))
                val p = shell(listOf("apk", "update"))
                p.waitFor()
                emit("runtime", mapOf("line" to "রানটাইম প্রস্তুত"))
                emit("toast", mapOf("msg" to "রানটাইম ইনস্টলড"))
            } catch (e: Exception) {
                emit("runtime", mapOf("line" to "ব্যর্থ: ${e.message}"))
                emit("toast", mapOf("msg" to "রানটাইম ব্যর্থ: ${e.message}", "bad" to true))
            }
        }.start()
    }

    fun ensurePackage(pkg: String) {
        if (!ready) install()
        while (!ready) Thread.sleep(1500)
        val p = shell(listOf("apk", "add", "--no-cache", pkg))
        p.inputStream.bufferedReader().forEachLine { emit("runtime", mapOf("line" to it)) }
        p.waitFor()
    }

    fun prefix(cmd: List<String>): List<String> {
        val base = mutableListOf(
            proot.absolutePath,
            "-r", storage.rootfs.absolutePath,
            "-0", "-w", "/root",
            "-b", "/dev", "-b", "/proc", "-b", "/sys",
            "-b", "/system/etc/resolv.conf:/etc/resolv.conf",
            "-b", storage.lists.absolutePath + ":/lists"
        )
        base.addAll(cmd)
        return base
    }

    private fun shell(cmd: List<String>): Process =
        ProcessBuilder(prefix(cmd))
            .redirectErrorStream(true)
            .apply { environment()["PROOT_NO_SECCOMP"] = "1" }
            .start()

    private fun fetch(url: String, dest: File) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20000
        conn.readTimeout = 120000
        conn.setRequestProperty("User-Agent", "BruteForge/1.0")
        conn.inputStream.use { input -> dest.outputStream().use { input.copyTo(it) } }
        conn.disconnect()
    }

    private fun extract(archive: File, dest: File) {
        TarArchiveInputStream(GzipCompressorInputStream(archive.inputStream())).use { tar ->
            var entry = tar.nextEntry
            while (entry != null) {
                val out = File(dest, entry.name)
                if (entry.isDirectory) out.mkdirs()
                else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { tar.copyTo(it) }
                    if (entry.mode and 0b001_001_001 != 0) out.setExecutable(true)
                }
                entry = tar.nextEntry
            }
        }
    }
}

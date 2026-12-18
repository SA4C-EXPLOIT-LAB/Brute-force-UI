package ai.venice.bruteforge

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class RuntimeManager(
    private val storage: Storage,
    private val emit: (String, Map<String, Any?>) -> Unit
) {
    companion object {
        const val PROOT_URL = "https://github.com/ahmed-alnassif/proot/releases/download/v26.10.08-a179d3e/proot-aarch64.zip"
        const val PROOT_SHA256 = "d621d71fb68bf07accbada37ffc4208cf4a963eed70916ee68f848cbd9555cc3"
        const val ALPINE_VERSION = "3.25.1"
        const val ROOTFS_URL = "https://dl-cdn.alpinelinux.org/alpine/v3.25/releases/aarch64/alpine-minirootfs-3.25.1-aarch64.tar.gz"
        // Shared across manager instances to prevent concurrent package/rootfs operations.
        private val INSTALL_LOCK = Any()
    }

    @Volatile private var runtimeReady = false
    @Volatile private var runtimeFailure: String? = null

    private val prootDir: File get() = File(storage.bin, "proot-runtime")
    val proot: File get() = File(prootDir, "proot")
    private val prootLoader: File get() = File(prootDir, "loader")
    val ready: Boolean
        get() {
            if (runtimeReady) return true
            val marker = File(storage.root, ".runtime-ready-$ALPINE_VERSION")
            val markerValid = try { marker.isFile && marker.readText().trim() == ALPINE_VERSION }
                catch (_: Exception) { false }
            return markerValid && proot.canExecute() && prootLoader.canRead() && File(storage.rootfs, "bin/sh").isFile
        }

    fun install() {
        Thread {
            try {
                ensureRuntimeReady()
                emit("runtime", mapOf("line" to "রানটাইম প্রস্তুত"))
                emit("toast", mapOf("msg" to "রানটাইম ইনস্টলড"))
                emit("tools", mapOf("reload" to true))
            } catch (e: Exception) {
                runtimeFailure = e.message ?: e.javaClass.simpleName
                emit("runtime", mapOf("line" to "ব্যর্থ: $runtimeFailure"))
                emit("toast", mapOf("msg" to "রানটাইম ব্যর্থ: $runtimeFailure", "bad" to true))
            }
        }.start()
    }

    /**
     * Serializes bootstrap and package-manager operations. Previously install() ran apk update
     * asynchronously while ensurePackage() could start apk add as soon as /bin/sh appeared.
     * That raced Alpine's package database lock and produced intermittent install failures.
     */
    fun ensurePackage(pkg: String) {
        require(pkg.matches(Regex("[A-Za-z0-9+_.-]+"))) { "অবৈধ প্যাকেজ নাম" }
        synchronized(INSTALL_LOCK) {
            ensureRuntimeReadyLocked()
            emit("runtime", mapOf("line" to "$pkg ইনস্টল হচ্ছে…"))
            runChecked(listOf("apk", "add", "--no-cache", pkg), "প্যাকেজ ইনস্টল ব্যর্থ")
            emit("runtime", mapOf("line" to "$pkg ইনস্টল সম্পন্ন"))
        }
    }

    private fun ensureRuntimeReady() {
        synchronized(INSTALL_LOCK) { ensureRuntimeReadyLocked() }
    }

    private fun ensureRuntimeReadyLocked() {
        check(android.os.Build.SUPPORTED_ABIS.contains("arm64-v8a")) {
            "Linux Runtime বর্তমানে শুধু ARM64 Android ডিভাইসে সমর্থিত; এই ডিভাইসের ABI: ${android.os.Build.SUPPORTED_ABIS.joinToString()}"
        }
        val shell = File(storage.rootfs, "bin/sh")
        val marker = File(storage.root, ".runtime-ready-$ALPINE_VERSION")
        if (runtimeReady && proot.canExecute() && prootLoader.canRead() && shell.exists()) return
        val markerValid = try { marker.isFile && marker.readText().trim() == ALPINE_VERSION }
            catch (_: Exception) { false }
        if (markerValid && proot.canExecute() && prootLoader.canRead() && shell.isFile) {
            runtimeReady = true
            return
        }
        if (!proot.canExecute() || !prootLoader.canRead()) {
            emit("runtime", mapOf("line" to "Android-compatible PRoot ডাউনলোড হচ্ছে…"))
            val archive = File(storage.bin, "proot-aarch64.zip")
            val staging = File(storage.bin, "proot-runtime.installing")
            staging.deleteRecursively()
            try {
                fetch(PROOT_URL, archive)
                check(sha256(archive) == PROOT_SHA256) { "PRoot checksum মেলেনি; ডাউনলোড বাতিল" }
                check(staging.mkdirs() || staging.isDirectory) { "PRoot staging directory তৈরি করা যায়নি" }
                extractProotZip(archive, staging)
                val binary = staging.walkTopDown().firstOrNull { it.isFile && it.name == "proot" }
                    ?: throw IllegalStateException("PRoot archive-এ executable পাওয়া যায়নি")
                val loader = staging.walkTopDown().firstOrNull { it.isFile && it.name == "loader" }
                    ?: throw IllegalStateException("PRoot archive-এ loader পাওয়া যায়নি")
                val finalBinary = File(staging, "proot")
                val finalLoader = File(staging, "loader")
                if (binary.canonicalFile != finalBinary.canonicalFile) {
                    check(binary.copyTo(finalBinary, overwrite = true).length() > 0L) { "PRoot binary কপি করা যায়নি" }
                }
                if (loader.canonicalFile != finalLoader.canonicalFile) {
                    check(loader.copyTo(finalLoader, overwrite = true).length() > 0L) { "PRoot loader কপি করা যায়নি" }
                }
                check(finalBinary.setExecutable(true) || finalBinary.canExecute()) { "PRoot executable করা যায়নি" }
                check(finalLoader.setExecutable(true) || finalLoader.canExecute()) { "PRoot loader executable করা যায়নি" }
                if (prootDir.exists()) check(prootDir.deleteRecursively()) { "পুরোনো PRoot সরানো যায়নি" }
                check(staging.renameTo(prootDir)) { "PRoot runtime সক্রিয় করা যায়নি" }
            } finally {
                archive.delete()
                staging.deleteRecursively()
            }
        }

        if (!markerValid || !shell.isFile) {
            emit("runtime", mapOf("line" to "Alpine Linux rootfs ডাউনলোড হচ্ছে…"))
            val archive = File(storage.bin, "rootfs.tar.gz")
            val staging = File(storage.rootfs.parentFile, "rootfs.installing")
            staging.deleteRecursively()
            try {
                fetch(ROOTFS_URL, archive)
                check(staging.mkdirs() || staging.isDirectory) { "Rootfs staging directory তৈরি করা যায়নি" }
                extract(archive, staging)
                check(File(staging, "bin/sh").isFile) { "ডাউনলোড করা rootfs অসম্পূর্ণ" }
                if (storage.rootfs.exists()) {
                    check(storage.rootfs.deleteRecursively()) { "পুরোনো অসম্পূর্ণ rootfs সরানো যায়নি" }
                }
                check(staging.renameTo(storage.rootfs)) { "নতুন rootfs সক্রিয় করা যায়নি" }
            } finally {
                archive.delete()
                staging.deleteRecursively()
            }
        }
        check(shell.isFile) { "Alpine rootfs-এ /bin/sh পাওয়া যায়নি" }
        check(proot.canExecute() && prootLoader.canRead()) { "PRoot অথবা loader executable নয়" }

        configureRepositories()
        emit("runtime", mapOf("line" to "Alpine $ALPINE_VERSION package index আপডেট হচ্ছে…"))
        runChecked(listOf("apk", "update"), "apk update ব্যর্থ")
        // Alpine requires --available when migrating between stable branches.
        runChecked(listOf("apk", "upgrade", "--available", "--no-cache"), "Alpine package migration ব্যর্থ")
        val markerTemp = File(storage.root, marker.name + ".tmp")
        markerTemp.writeText(ALPINE_VERSION)
        if (marker.exists()) check(marker.delete()) { "পুরোনো runtime marker সরানো যায়নি" }
        check(markerTemp.renameTo(marker)) { "Runtime readiness marker সংরক্ষণ করা যায়নি" }
        runtimeReady = true
        runtimeFailure = null
    }

    private fun configureRepositories() {
        val repoFile = File(storage.rootfs, "etc/apk/repositories")
        repoFile.parentFile?.mkdirs()
        repoFile.writeText(
            "https://dl-cdn.alpinelinux.org/alpine/v3.25/main\n" +
                "https://dl-cdn.alpinelinux.org/alpine/v3.25/community\n"
        )
    }

    fun prefix(cmd: List<String>): List<String> {
        check(ready) { "আগে Linux Runtime ইনস্টল করুন" }
        return commandPrefix(cmd)
    }

    private fun commandPrefix(cmd: List<String>): List<String> {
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
        ProcessBuilder(commandPrefix(cmd))
            .redirectErrorStream(true)
            .apply { environment()["PROOT_NO_SECCOMP"] = "1"
                environment()["PROOT_LOADER"] = prootLoader.absolutePath }
            .start()

    private fun runChecked(cmd: List<String>, error: String) {
        val process = shell(cmd)
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val exit = process.waitFor()
        output.lineSequence().filter { it.isNotBlank() }
            .forEach { emit("runtime", mapOf("line" to it)) }
        check(exit == 0) { "$error (exit=$exit)" }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun extractProotZip(archive: File, dest: File) {
        val root = dest.canonicalFile
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val out = File(root, entry.name).canonicalFile
                check(out.toPath().startsWith(root.toPath())) { "PRoot archive-এ অবৈধ path" }
                if (entry.isDirectory) {
                    check(out.mkdirs() || out.isDirectory) { "PRoot directory তৈরি করা যায়নি" }
                } else {
                    out.parentFile?.let { check(it.mkdirs() || it.isDirectory) { "PRoot directory তৈরি করা যায়নি" } }
                    out.outputStream().buffered().use { output -> zip.copyTo(output) }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    }

    private fun fetch(url: String, dest: File) {
        val temp = File(dest.parentFile, dest.name + ".part")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 30000
            readTimeout = 180000
            setRequestProperty("User-Agent", "BruteForge/1.0")
        }
        try {
            val code = conn.responseCode
            check(code in 200..299) { "ডাউনলোড সার্ভার HTTP $code দিয়েছে" }
            conn.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
            check(temp.length() > 0L) { "ডাউনলোড করা ফাইল খালি" }
            if (dest.exists()) check(dest.delete()) { "পুরোনো ফাইল সরানো যায়নি" }
            check(temp.renameTo(dest)) { "ডাউনলোড ফাইল সংরক্ষণ করা যায়নি" }
        } finally {
            temp.delete()
            conn.disconnect()
        }
    }

    /**
     * TarArchiveInputStream is entry-bounded. Stop at the current entry EOF;
     * InputStream.copyTo() can otherwise drain later entries and corrupt rootfs.
     */
    private fun copyCurrentEntry(input: java.io.InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count > 0) output.write(buffer, 0, count)
        }
    }

    private fun extract(archive: File, dest: File) {
        val root = dest.canonicalFile
        TarArchiveInputStream(GzipCompressorInputStream(archive.inputStream())).use { tar ->
            var entry: TarArchiveEntry? = tar.nextEntry
            while (entry != null) {
                val out = File(root, entry.name).canonicalFile
                check(out.toPath().startsWith(root.toPath())) { "Rootfs archive-এ অবৈধ path" }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    when {
                        entry.isSymbolicLink -> {
                            val link = File(entry.linkName)
                            val target = if (link.isAbsolute) File(root, entry.linkName.removePrefix("/")).canonicalFile else File(out.parentFile, entry.linkName).canonicalFile
                            check(target.toPath().startsWith(root.toPath())) { "Rootfs archive-এ root-এর বাইরের symlink" }
                            if (out.exists() || Files.isSymbolicLink(out.toPath())) out.delete()
                            Files.createSymbolicLink(out.toPath(), out.parentFile.toPath().relativize(target.toPath()))
                        }
                        entry.isLink -> {
                            val target = File(root, entry.linkName).canonicalFile
                            check(target.toPath().startsWith(root.toPath()) && target.isFile) { "Rootfs archive-এ অবৈধ hard link" }
                            if (out.exists()) out.delete()
                            Files.createLink(out.toPath(), target.toPath())
                        }
                        else -> {
                            out.outputStream().use { output -> copyCurrentEntry(tar, output) }
                            val mode = entry.mode
                            if (mode and 0b001_001_001 != 0) out.setExecutable(true, false)
                            if (mode and 0b000_100_100 != 0) out.setReadable(true, false)
                            if (mode and 0b000_010_010 != 0) out.setWritable(true, false)
                        }
                    }
                }
                entry = tar.nextEntry
            }
        }
    }
}

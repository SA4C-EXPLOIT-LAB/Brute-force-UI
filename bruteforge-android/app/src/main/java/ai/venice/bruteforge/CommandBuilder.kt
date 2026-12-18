package ai.venice.bruteforge

import java.io.File
import java.util.UUID

class CommandBuilder(
    private val storage: Storage,
    private val runtime: RuntimeManager
) {
    fun build(tool: String, job: Job, wordlist: File): List<String> {
        val scheme = if (job.protocol.startsWith("https")) "https" else "http"
        val hostPort = if (job.port > 0) "${job.host}:${job.port}" else job.host
        val url = if (job.protocol in setOf("http", "https", "http-post-form"))
            "$scheme://$hostPort${job.path.ifBlank { "/FUZZ" }}" else hostPort

        val ua = if (job.evasion.ua) Randomizer.ua() else "BruteForge/1.0"
        val xff = if (job.evasion.xff) Randomizer.ip() else null
        val threads = job.evasion.conc.coerceIn(1, 60)
        val proxy = if (job.evasion.proxy && job.evasion.proxies.isNotEmpty())
            job.evasion.proxies.random() else null

        val outFile = File(storage.runDir(job.id), "raw-$tool.txt")

        val cmd = when (tool) {
            "ffuf" -> mutableListOf(
                "ffuf", "-u", url, "-w", wordlist.absolutePath,
                "-t", threads.toString(), "-timeout", job.evasion.timeout.toString(),
                "-rate", job.evasion.rps.coerceAtLeast(1).toString(),
                "-p", "${job.evasion.delay / 1000.0}-${(job.evasion.delay + job.evasion.jitter) / 1000.0}",
                "-H", "User-Agent: $ua", "-of", "json", "-o", outFile.absolutePath,
                "-noninteractive", "-s"
            ).also { if (xff != null) it += listOf("-H", "X-Forwarded-For: $xff") }
             .also { if (proxy != null) it += listOf("-x", proxy) }
             .also { if (job.protocol == "https") it += "-k" }

            "gobuster" -> mutableListOf(
                "gobuster", "dir", "-u", url, "-w", wordlist.absolutePath,
                "-t", threads.toString(), "--delay", "${job.evasion.delay}ms",
                "-a", ua, "-k", "-q", "-o", outFile.absolutePath
            ).also { if (proxy != null) it += listOf("--proxy", proxy) }

            "feroxbuster" -> mutableListOf(
                "feroxbuster", "-u", url, "-w", wordlist.absolutePath,
                "-t", threads.toString(), "--rate-limit", job.evasion.rps.coerceAtLeast(1).toString(),
                "-A", ua, "-k", "-q", "--json"
            ).also { if (proxy != null) it += listOf("--proxy", proxy) }

            "dirsearch" -> mutableListOf(
                "dirsearch", "-u", url, "-w", wordlist.absolutePath,
                "-t", threads.toString(), "--delay", (job.evasion.delay / 1000.0).toString(),
                "--timeout", job.evasion.timeout.toString(), "-q",
                "--json-report", outFile.absolutePath
            ).also { if (proxy != null) it += listOf("--proxy", proxy) }

            "wfuzz" -> mutableListOf(
                "wfuzz", "-w", "${wordlist.absolutePath}:FUZZ", "-u", url,
                "-t", threads.toString(), "-H", "User-Agent: $ua",
                "--hc", "404", "-f", "${outFile.absolutePath},csv"
            ).also { if (xff != null) it += listOf("-H", "X-Forwarded-For: $xff") }
             .also { if (proxy != null) it += listOf("-p", proxy) }

            "hydra" -> mutableListOf(
                "hydra", "-I", "-t", threads.coerceAtMost(16).toString(),
                "-W", (job.evasion.delay / 1000).coerceAtLeast(1).toString(),
                "-w", job.evasion.timeout.toString(),
                "-l", job.login.ifBlank { "admin" },
                "-P", "/lists/" + wordlist.name,
                "-o", outFile.absolutePath,
                moduleFor(job.protocol),
                hostPort + if (job.path.isNotBlank()) "/" + job.path.trimStart('/') else ""
            )

            "medusa" -> mutableListOf(
                "medusa", "-h", job.host, "-M", moduleFor(job.protocol),
                "-u", job.login.ifBlank { "admin" },
                "-P", "/lists/" + wordlist.name,
                "-t", threads.coerceAtMost(8).toString(),
                "-O", outFile.absolutePath
            ).also { if (job.port > 0) it += listOf("-n", job.port.toString()) }

            else -> throw IllegalArgumentException("অসমর্থিত টুল: $tool")
        }

        if (tool in setOf("hydra", "medusa", "dirsearch", "wfuzz")) {
            return runtime.prefix(cmd)
        }
        return cmd
    }

    private fun moduleFor(protocol: String): String = when (protocol) {
        "http-post-form" -> "http-post-form"
        "https" -> "https-get"
        "http" -> "http-get"
        else -> protocol
    }
}

object Randomizer {
    private val agents = listOf(
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/123.0 Safari/537.36",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 Version/17.4 Safari/605.1.15",
        "Mozilla/5.0 (X11; Linux x86_64; rv:125.0) Gecko/20100101 Firefox/125.0"
    )
    fun ua(): String = agents.random()
    fun ip(): String = listOf(10, 172, 192, 203, 198, 45, 77, 88, 104).random()
        .let { "$it.${(1..254).random()}.${(1..254).random()}.${(1..254).random()}" }
    fun jobId(): String = "job-" + UUID.randomUUID().toString().take(8)
}

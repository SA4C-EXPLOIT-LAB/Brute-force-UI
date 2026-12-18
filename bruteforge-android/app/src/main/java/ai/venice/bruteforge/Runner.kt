package ai.venice.bruteforge

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class Runner(
    private val ctx: Context,
    private val storage: Storage,
    private val prefs: Prefs,
    private val tools: ToolManager,
    private val runtime: RuntimeManager,
    private val emit: (String, Map<String, Any?>) -> Unit,
    private val notifier: Notifier
) {
    private val running = ConcurrentHashMap<String, Process>()
    private val cancelled = ConcurrentHashMap<String, AtomicBoolean>()
    private val hits = ConcurrentHashMap<String, MutableList<Hit>>()

    val builder = CommandBuilder(storage, runtime)

    fun start(job: Job) {
        cancelled[job.id] = AtomicBoolean(false)
        hits[job.id] = mutableListOf()
        Thread { execute(job) }.start()
    }

    fun stop(jobId: String) {
        cancelled[jobId]?.set(true)
        running[jobId]?.destroy()
        emit("state", mapOf("running" to false))
    }

    fun results(jobId: String): List<Hit> = hits[jobId] ?: emptyList()

    private fun execute(job: Job) {
        emit("state", mapOf("running" to true))
        notifier.start(job.tools.joinToString("+"), job.host)

        val wordlist = File(job.wordlist).let { if (it.isAbsolute) it else File(storage.root, job.wordlist) }
        if (!wordlist.exists()) {
            emit("toast", mapOf("msg" to "ডিকশনারি পাওয়া যায়নি", "bad" to true))
            emit("state", mapOf("running" to false))
            return
        }
        val total = wordlist.lineCount().coerceAtLeast(1)
        val deadline = System.currentTimeMillis() + job.maxTimeMin * 60_000L

        for (tool in job.tools) {
            if (cancelled[job.id]?.get() == true) break
            if (!tools.installed(tool)) {
                emit("toast", mapOf("msg" to "$tool ইনস্টল নেই", "bad" to true))
                continue
            }

            val cmd = try {
                builder.build(tool, job, wordlist)
            } catch (e: Exception) {
                emit("toast", mapOf("msg" to (e.message ?: "কমান্ড ত্রুটি"), "bad" to true))
                continue
            }

            emit("line", mapOf("line" to "[$tool] " + cmd.joinToString(" ")))

            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["PATH"] = storage.bin.absolutePath + ":/system/bin:/system/xbin"
            pb.environment()["PROOT_NO_SECCOMP"] = "1"
            pb.environment()["HOME"] = storage.root.absolutePath

            val process = try { pb.start() } catch (e: Exception) {
                emit("toast", mapOf("msg" to "চালু করা যায়নি: ${e.message}", "bad" to true))
                continue
            }
            running[job.id] = process

            val counter = AtomicInteger(0)
            val started = System.currentTimeMillis()

            process.inputStream.bufferedReader().forEachLine { raw ->
                if (cancelled[job.id]?.get() == true) return@forEachLine
                val n = counter.incrementAndGet()
                val hit = Parser.line(tool, raw)
                val payload = mutableMapOf<String, Any?>("line" to raw)
                if (hit != null && hits[job.id]!!.size < job.maxResults) {
                    hits[job.id]!!.add(hit)
                    payload["result"] = mapOf(
                        "status" to hit.status, "url" to hit.url,
                        "size" to hit.size, "extra" to hit.extra
                    )
                }
                if (n % 5 == 0) {
                    val elapsed = ((System.currentTimeMillis() - started) / 1000.0).coerceAtLeast(0.1)
                    payload["done"] = n
                    payload["percent"] = (n * 100.0 / total.toDouble()).coerceAtMost(100.0)
                    payload["rps"] = n.toDouble() / elapsed
                }
                emit("line", payload)
                if (hits[job.id]!!.size >= job.maxResults) process.destroy()
            }

            process.waitFor()
            running.remove(job.id)

            emit("done", mapOf("tool" to tool, "found" to (hits[job.id]?.size ?: 0)))
            notifier.hit(tool, hits[job.id]?.size ?: 0)

            if (System.currentTimeMillis() > deadline) {
                emit("toast", mapOf("msg" to "সর্বোচ্চ সময় শেষ", "bad" to true))
                break
            }
        }

        emit("state", mapOf("running" to false))
        notifier.finish(hits[job.id]?.size ?: 0)
    }
}

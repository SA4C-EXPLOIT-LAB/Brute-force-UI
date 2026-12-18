package ai.venice.bruteforge

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReportEngine(private val ctx: Context, private val storage: Storage) {

    fun generate(job: Job, hits: List<Hit>, format: String, note: String): File {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(storage.reports, "report-${job.id}-$stamp.$format")
        val body = when (format) {
            "json" -> toJson(job, hits, note)
            "csv" -> toCsv(hits)
            "md" -> toMarkdown(job, hits, note)
            "txt" -> toText(job, hits, note)
            "pdf", "html" -> toHtml(job, hits, note)
            else -> toText(job, hits, note)
        }
        file.writeText(body)
        return file
    }

    fun share(file: File) {
        val uri: Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeOf(file.name)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(intent, "রিপোর্ট শেয়ার").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun mimeOf(name: String) = when {
        name.endsWith(".json") -> "application/json"
        name.endsWith(".csv") -> "text/csv"
        name.endsWith(".html") -> "text/html"
        name.endsWith(".pdf") -> "application/pdf"
        else -> "text/plain"
    }

    private fun header(job: Job, hits: List<Hit>, note: String) = """
        |টার্গেট   : ${job.target}
        |প্রোটোকল   : ${job.protocol}
        |টুল        : ${job.tools.joinToString(", ")}
        |ডিকশনারি   : ${job.wordlist}
        |হিট        : ${hits.size}
        |সময়        : ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}
        |নোট        : ${note.ifBlank { "-" }}
        |""".trimMargin()

    private fun toText(job: Job, hits: List<Hit>, note: String): String = buildString {
        appendLine("BruteForge রিপোর্ট")
        appendLine("=".repeat(40))
        appendLine(header(job, hits, note))
        appendLine("-".repeat(40))
        hits.forEach { appendLine("${it.status ?: "-"}  ${it.url}  ${it.size ?: "-"}  ${it.extra}") }
    }

    private fun toJson(job: Job, hits: List<Hit>, note: String): String {
        val arr = hits.joinToString(",") {
            """{"status":${it.status ?: 0},"url":${q(it.url)},"size":${it.size ?: 0},"extra":${q(it.extra)}}"""
        }
        return """{"target":${q(job.target)},"protocol":${q(job.protocol)},"tools":${q(job.tools.joinToString(","))},"note":${q(note)},"hits":[$arr]}"""
    }

    private fun toCsv(hits: List<Hit>): String = buildString {
        appendLine("status,url,size,extra")
        hits.forEach { appendLine("${it.status ?: ""},${q(it.url)},${it.size ?: ""},${q(it.extra)}") }
    }

    private fun toMarkdown(job: Job, hits: List<Hit>, note: String): String = buildString {
        appendLine("# BruteForge রিপোর্ট")
        appendLine()
        appendLine("```")
        appendLine(header(job, hits, note))
        appendLine("```")
        appendLine()
        appendLine("| স্ট্যাটাস | URL | সাইজ | এক্সট্রা |")
        appendLine("| --- | --- | --- | --- |")
        hits.forEach { appendLine("| ${it.status ?: "-"} | ${it.url} | ${it.size ?: "-"} | ${it.extra} |") }
    }

    private fun toHtml(job: Job, hits: List<Hit>, note: String): String = buildString {
        appendLine("<!doctype html><meta charset='utf-8'><title>BruteForge</title>")
        appendLine("<style>body{font:14px system-ui;background:#0b0f14;color:#dbe6f2;padding:22px}")
        appendLine("table{width:100%;border-collapse:collapse;font:12px monospace}")
        appendLine("td,th{border-bottom:1px solid #22303f;padding:6px;text-align:left}")
        appendLine("th{background:#16202d}.s2{color:#3ddc97}.s3{color:#3d8bfd}.s4{color:#ffb454}.s5{color:#ff5c7a}")
        appendLine("pre{background:#111823;padding:12px;border-radius:8px}</style>")
        appendLine("<h1>BruteForge রিপোর্ট</h1><pre>${esc(header(job, hits, note))}</pre>")
        appendLine("<table><tr><th>#</th><th>স্ট্যাটাস</th><th>URL</th><th>সাইজ</th><th>এক্সট্রা</th></tr>")
        hits.forEachIndexed { i, h ->
            appendLine("<tr><td>${i + 1}</td><td class='s${h.status.toString().firstOrNull() ?: ""}'>${h.status ?: "-"}</td><td>${esc(h.url)}</td><td>${h.size ?: "-"}</td><td>${esc(h.extra)}</td></tr>")
        }
        appendLine("</table>")
    }

    private fun q(s: String) = "\"" + s.replace("\"", "\\\"") + "\""
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

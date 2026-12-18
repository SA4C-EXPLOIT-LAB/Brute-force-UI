package ai.venice.bruteforge

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Bounded private diagnostics; never stores passwords or complete command lines. */
class Diagnostics(ctx: Context) {
    private val file = File(ctx.filesDir, "bf/diagnostics.jsonl").apply { parentFile?.mkdirs() }
    private val lock = Any()

    fun record(event: String, details: Map<String, Any?> = emptyMap()) {
        synchronized(lock) {
            try {
                val row = JSONObject()
                    .put("time", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date()))
                    .put("event", event.take(80))
                details.forEach { (key, value) ->
                    val safeValue = if (value is String) value.take(MAX_VALUE_CHARS) else value
                    row.put(key.take(80), safeValue)
                }
                file.appendText(row.toString() + "\n")
                if (file.length() > MAX_BYTES) {
                    val tail = file.readLines().takeLast(MAX_LINES)
                    file.writeText(tail.joinToString("\n", postfix = if (tail.isEmpty()) "" else "\n"))
                }
            } catch (_: Exception) { }
        }
    }

    fun read(limit: Int = 200): List<String> = synchronized(lock) {
        try {
            if (file.isFile) file.readLines().takeLast(limit.coerceIn(1, MAX_LINES))
            else emptyList()
        } catch (_: Exception) { emptyList() }
    }

    fun clear() = synchronized(lock) {
        try { if (file.exists()) file.delete() } catch (_: Exception) { }
    }

    private companion object {
        const val MAX_BYTES = 512 * 1024L
        const val MAX_LINES = 200
        const val MAX_VALUE_CHARS = 500
    }
}

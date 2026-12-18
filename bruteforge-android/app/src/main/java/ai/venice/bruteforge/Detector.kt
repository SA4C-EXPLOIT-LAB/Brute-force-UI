package ai.venice.bruteforge

object Detector {

    private val servicePorts = mapOf(
        21 to "ftp", 22 to "ssh", 23 to "telnet", 25 to "smtp",
        3306 to "mysql", 3389 to "rdp", 445 to "smb", 5900 to "vnc"
    )

    data class Result(
        val protocol: String,
        val host: String,
        val port: Int,
        val path: String,
        val tools: List<String>,
        val wordlist: String,
        val kind: String
    )

    fun detect(raw: String, defaultWordlist: String): Result {
        val text = raw.trim()
        require(text.isNotEmpty()) { "টার্গেট খালি" }

        var protocol = ""
        var rest = text

        val schemeMatch = Regex("^([a-zA-Z][a-zA-Z0-9+.\\-]*)://").find(text)
        if (schemeMatch != null) {
            protocol = schemeMatch.groupValues[1].lowercase()
            rest = text.substring(schemeMatch.range.last + 1)
        }

        var path = "/FUZZ"
        val slash = rest.indexOf('/')
        if (slash >= 0) {
            path = rest.substring(slash)
            rest = rest.substring(0, slash)
        }

        var host = rest
        var port = 0
        if (rest.contains(':') && !rest.startsWith("[")) {
            val parts = rest.split(':')
            host = parts[0]
            port = parts.getOrNull(1)?.toIntOrNull() ?: 0
        }

        host = host.substringAfter('@')
        require(host.isNotBlank()) { "হোস্ট পাওয়া যায়নি" }

        if (protocol.isEmpty()) {
            protocol = when {
                port in servicePorts -> servicePorts.getValue(port)
                else -> "https"
            }
        }

        val isNet = protocol in setOf("ssh", "ftp", "telnet", "smtp", "mysql", "rdp", "smb", "vnc", "http-post-form")
        if (!isNet && port == 0) port = if (protocol.startsWith("https")) 443 else 80
        if (path == "/FUZZ" && isNet) path = ""

        val tools = when (protocol) {
            "ssh" -> listOf("hydra", "medusa")
            "ftp", "smtp", "telnet", "mysql", "rdp", "smb", "vnc" -> listOf("hydra")
            "http-post-form" -> listOf("hydra")
            else -> listOf("ffuf", "feroxbuster")
        }

        val wordlist = when {
            isNet -> "lists/pass-small.txt"
            defaultWordlist.isNotBlank() -> defaultWordlist
            else -> "lists/dirs-small.txt"
        }

        return Result(protocol, host, port, path, tools, wordlist, if (isNet) "net" else "http")
    }
}

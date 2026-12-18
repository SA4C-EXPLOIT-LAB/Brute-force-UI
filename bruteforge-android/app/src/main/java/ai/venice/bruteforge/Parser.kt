package ai.venice.bruteforge

object Parser {
    private val ffuf = Regex("""^(\S.*?)\s+\[Status:\s*(\d+),\s*Size:\s*(\d+)""")
    private val hydra = Regex("""^\[(\d+)\]\[([\w\-]+)\]\s+host:\s+(\S+)\s+login:\s+(\S+)\s+password:\s*(.*)$""")
    private val gobuster = Regex("""^(/\S*|\S+)\s+\(Status:\s*(\d+)\)(?:\s+\[Size:\s*(\d+)\])?""")

    fun line(tool: String, raw: String): Hit? {
        val text = raw.trimEnd()
        when (tool) {
            "ffuf" -> ffuf.find(text)?.let {
                return Hit(it.groupValues[2].toIntOrNull(), it.groupValues[1], it.groupValues[3].toLongOrNull(), "")
            }
            "hydra", "medusa" -> hydra.find(text)?.let {
                return Hit(it.groupValues[1].toIntOrNull(), it.groupValues[3] + ":" + it.groupValues[2],
                    null, it.groupValues[4] + ":" + it.groupValues[5])
            }
            "gobuster", "feroxbuster", "dirsearch" -> gobuster.find(text)?.let {
                return Hit(it.groupValues[2].toIntOrNull(), it.groupValues[1],
                    it.groupValues[3].toLongOrNull(), "")
            }
            "wfuzz" -> {
                val parts = text.split(Regex("\\s+"))
                if (parts.size >= 4 && parts[2].toIntOrNull() != null && text.contains(" C=")) {
                    return Hit(parts[2].toIntOrNull(), parts[0], parts[3].toLongOrNull(), "")
                }
            }
        }
        return null
    }
}

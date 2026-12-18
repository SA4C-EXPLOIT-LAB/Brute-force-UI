package ai.venice.bruteforge

import org.json.JSONObject

data class Evasion(
    val delay: Int = 350,
    val jitter: Int = 250,
    val conc: Int = 8,
    val retries: Int = 3,
    val rps: Int = 10,
    val ua: Boolean = true,
    val xff: Boolean = true,
    val proxy: Boolean = true,
    val proxies: List<String> = emptyList(),
    val timeout: Int = 20
)

data class Job(
    val id: String,
    val target: String,
    val protocol: String,
    val host: String,
    val port: Int,
    val path: String,
    val login: String,
    val tools: List<String>,
    val wordlist: String,
    val evasion: Evasion,
    val maxResults: Int,
    val maxTimeMin: Int
) {
    companion object {
        fun from(json: String, id: String): Job {
            val o = JSONObject(json)
            val e = o.optJSONObject("evasion") ?: JSONObject()
            val proxies = mutableListOf<String>()
            e.optJSONArray("proxies")?.let { for (i in 0 until it.length()) proxies += it.getString(i) }
            return Job(
                id = id,
                target = o.optString("target"),
                protocol = o.optString("protocol", "https"),
                host = o.optString("host"),
                port = o.optInt("port", 0),
                path = o.optString("path", "/FUZZ"),
                login = o.optString("login"),
                tools = o.optJSONArray("tools")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                wordlist = o.optString("wordlist"),
                evasion = Evasion(
                    delay = e.optInt("delay", 350),
                    jitter = e.optInt("jitter", 250),
                    conc = e.optInt("conc", 8),
                    retries = e.optInt("retries", 3),
                    rps = e.optInt("rps", 10),
                    ua = e.optBoolean("ua", true),
                    xff = e.optBoolean("xff", true),
                    proxy = e.optBoolean("proxy", true),
                    proxies = proxies,
                    timeout = e.optInt("timeout", 20)
                ),
                maxResults = o.optJSONObject("options")?.optInt("max", 2000) ?: 2000,
                maxTimeMin = o.optJSONObject("options")?.optInt("maxtime", 30) ?: 30
            )
        }
    }
}

data class Hit(
    val status: Int?,
    val url: String,
    val size: Long?,
    val extra: String
)

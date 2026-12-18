package ai.venice.bruteforge

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("bf", Context.MODE_PRIVATE)

    var keepAwake: Boolean
        get() = sp.getBoolean("keepAwake", true)
        set(v) = sp.edit().putBoolean("keepAwake", v).apply()

    var autoStart: Boolean
        get() = sp.getBoolean("autoStart", true)
        set(v) = sp.edit().putBoolean("autoStart", v).apply()

    var notify: Boolean
        get() = sp.getBoolean("notify", true)
        set(v) = sp.edit().putBoolean("notify", v).apply()

    var maxResults: Int
        get() = sp.getInt("maxResults", 2000)
        set(v) = sp.edit().putInt("maxResults", v).apply()

    var maxTime: Int
        get() = sp.getInt("maxTime", 30)
        set(v) = sp.edit().putInt("maxTime", v).apply()

    var defaultWordlist: String
        get() = sp.getString("defaultWordlist", "") ?: ""
        set(v) = sp.edit().putString("defaultWordlist", v).apply()

    fun snapshot(): Map<String, Any> = mapOf(
        "keepAwake" to keepAwake,
        "autoStart" to autoStart,
        "notify" to notify,
        "maxResults" to maxResults,
        "maxTime" to maxTime,
        "defaultWordlist" to defaultWordlist
    )
}

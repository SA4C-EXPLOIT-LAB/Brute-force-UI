package ai.venice.bruteforge

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat

class Notifier(private val ctx: Context, private val prefs: Prefs) {
    private val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val channel = "runs"

    init {
        manager.createNotificationChannel(
            NotificationChannel(channel, ctx.getString(R.string.channel_runs), NotificationManager.IMPORTANCE_LOW)
        )
    }

    fun start(title: String, host: String) = push("চলছে: $title", host)
    fun hit(tool: String, count: Int) = push("$tool — $count হিট", "রিপোর্ট তৈরি করা যাবে")
    fun finish(total: Int) = push("শেষ — $total হিট", "রিপোর্ট ট্যাবে যান")

    private fun push(title: String, body: String) {
        if (!prefs.notify) return
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(false)
            .build()
        manager.notify(1, n)
    }
}

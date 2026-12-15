package com.showsniper

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.*
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

object Notif {
    fun ensure(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel("watch", "Tracking", NotificationManager.IMPORTANCE_LOW))
        m.createNotificationChannel(NotificationChannel("alerts", "Alerts", NotificationManager.IMPORTANCE_HIGH))
    }
    fun alert(c: Context, title: String, text: String, open: Intent?) {
        val pi = open?.let { PendingIntent.getActivity(c, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val n = NotificationCompat.Builder(c, "alerts").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(text).setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setAutoCancel(true)
            .apply { if (pi != null) { setContentIntent(pi); setFullScreenIntent(pi, true) } }.build()
        c.getSystemService(NotificationManager::class.java).notify(System.nanoTime().toInt(), n)
    }
    fun bmsIntent(c: Context, url: String?): Intent =
        (if (url != null) Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage("com.bt.bms")
         else c.packageManager.getLaunchIntentForPackage("com.bt.bms") ?: Intent())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

class WatchService : Service() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val fired = mutableSetOf<String>()
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        Notif.ensure(this)
        val n = NotificationCompat.Builder(this, "watch").setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("ShowSniper is tracking shows").setOngoing(true).build()
        ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        Bus.running = true; Bus.kill = false
        scope.launch { while (isActive) { runCatching { check() }; delay(20_000 + Random.nextLong(0, 8_000)) } }
        return START_STICKY
    }

    private fun check() {
        for (w in Store.load(this).filter { it.enabled && it.id !in fired }) {
            val html = fetch(w.url)
            if (html == null) { Bus.log("Fetch failed: ${w.movie}"); continue }
            val l = html.lowercase()
            val theatreHit = w.theatres.firstOrNull { l.contains(it.lowercase()) } ?: continue
            if (w.formats.isNotEmpty() && w.formats.none { l.contains(it.lowercase()) }) continue
            if (w.languages.isNotEmpty() && w.languages.none { l.contains(it.lowercase()) }) continue
            fired.add(w.id)
            Bus.log("OPEN: ${w.movie} @ $theatreHit")
            Bus.armed = w; Automator.reset()
            val open = Notif.bmsIntent(this, w.url)
            Notif.alert(this, "${w.movie} is open!", "Opening BookMyShow at $theatreHit", open)
            runCatching { startActivity(open) }
        }
    }

    private fun fetch(u: String): String? = runCatching {
        (URL(u).openConnection() as HttpURLConnection).run {
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Chrome/124 Mobile Safari/537.36")
            inputStream.bufferedReader().readText()
        }
    }.getOrNull()

    override fun onDestroy() { scope.cancel(); Bus.running = false }
}

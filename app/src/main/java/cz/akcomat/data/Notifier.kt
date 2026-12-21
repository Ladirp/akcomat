package cz.akcomat.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cz.akcomat.MainActivity
import cz.akcomat.R
import java.util.concurrent.TimeUnit

/** Upozornění, když je hlídaný výrobek v akci. */
object Notifier {
    private const val CHANNEL = "hlidani"

    fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun notifyDeals(ctx: Context, deals: List<Deal>) {
        if (deals.isEmpty() || !canNotify(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Hlídané akce", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val best = deals.groupBy { it.groupId }.map { (_, l) -> l.minBy { it.price } }.sortedByDescending { it.discountPct ?: 0 }
        val lines = best.take(6).map { "${it.name} – ${kc(it.price)} (${it.shop.removeSuffix(" Market")})" }
        val title = if (best.size == 1) "Hlídané v akci: ${best[0].name}" else "Hlídané v akci: ${best.size} výrobků"
        val style = NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(1001, n) }
    }

    /** Pravidelná kontrola akcí na pozadí (dvakrát denně, jen s internetem). */
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<RefreshWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = Repository(applicationContext)
        if (AppDb.get(applicationContext).watches().snapshot().isEmpty()) return Result.success()
        repo.refresh { _, _ -> }
        Notifier.notifyDeals(applicationContext, repo.newWatchedDeals())
        return Result.success()
    }
}

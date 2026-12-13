package pt.exemplo.lembretemeds

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifier {
    const val CHANNEL_DOSES = "doses"
    const val CHANNEL_STOCK = "stock"

    const val ACTION_ALARM = "pt.exemplo.lembretemeds.ALARM"
    const val ACTION_TAKEN = "pt.exemplo.lembretemeds.TAKEN"
    const val ACTION_SNOOZE = "pt.exemplo.lembretemeds.SNOOZE"

    const val EXTRA_MED = "med"
    const val EXTRA_AT = "at"
    const val EXTRA_TEST = "test"

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val doses = NotificationChannel(
            CHANNEL_DOSES, "Lembretes de medicação", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Avisos à hora de tomar cada medicamento"
            enableVibration(true)
        }
        val stock = NotificationChannel(
            CHANNEL_STOCK, "Stock a acabar", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Aviso quando restam poucos comprimidos"
            enableVibration(true)
        }
        nm.createNotificationChannels(listOf(doses, stock))
    }

    fun notifId(medId: Long, at: Long): Int = (medId * 1_000_003L + at / 60_000L).hashCode()
    private fun stockId(medId: Long): Int = 1_000_000_000 + (medId % 1_000_000L).toInt()

    private fun openAppIntent(ctx: Context): PendingIntent =
        PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun actionIntent(ctx: Context, action: String, key: String, medId: Long, at: Long): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 0,
            Intent(ctx, ActionReceiver::class.java)
                .setAction(action)
                .setData(Uri.parse("meds://action/$key/$medId/$at"))
                .putExtra(EXTRA_MED, medId)
                .putExtra(EXTRA_AT, at),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    @SuppressLint("MissingPermission")
    fun showDose(ctx: Context, med: Medication, at: Long) {
        ensureChannels(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val snooze = Prefs.snoozeMinutes(ctx)
        val body = listOf(med.generico, med.doseTexto(), med.notes)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        val n = NotificationCompat.Builder(ctx, CHANNEL_DOSES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Hora de tomar ${med.name}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(ctx))
            .addAction(0, "Tomado", actionIntent(ctx, ACTION_TAKEN, "taken", med.id, at))
            .addAction(0, "Soneca ($snooze min)", actionIntent(ctx, ACTION_SNOOZE, "snooze", med.id, at))
            .build()
        nm.notify(notifId(med.id, at), n)
    }

    @SuppressLint("MissingPermission")
    fun showLowStock(ctx: Context, med: Medication) {
        ensureChannels(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val title = if (med.stockEsgotado) "${med.name}: sem stock" else "${med.name} está a acabar"
        val body = if (med.stockEsgotado) {
            "Já não restam comprimidos. Reponha o medicamento."
        } else {
            "Restam ${Num.comprimidosTexto(med.stockComprimidos)}. Está na altura de repor."
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL_STOCK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(ctx))
            .build()
        nm.notify(stockId(med.id), n)
    }

    @SuppressLint("MissingPermission")
    fun showTest(ctx: Context) {
        ensureChannels(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val n = NotificationCompat.Builder(ctx, CHANNEL_DOSES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Teste de alerta")
            .setContentText("Se ouviu o som, os lembretes estão a funcionar.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(ctx))
            .build()
        nm.notify(7777, n)
    }

    fun cancelDose(ctx: Context, medId: Long, at: Long) {
        NotificationManagerCompat.from(ctx).cancel(notifId(medId, at))
    }

    fun cancelStock(ctx: Context, medId: Long) {
        NotificationManagerCompat.from(ctx).cancel(stockId(medId))
    }
}

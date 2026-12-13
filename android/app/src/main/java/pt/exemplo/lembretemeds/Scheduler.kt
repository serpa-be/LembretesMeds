package pt.exemplo.lembretemeds

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Agenda um alarme do sistema por cada toma futura (janela das próximas 60 tomas, até 30 dias).
 * Os alarmes sobrevivem a fechar a app; são reagendados no arranque do telemóvel,
 * ao atualizar a app e sempre que a app abre ou um alarme dispara.
 */
object Scheduler {
    private const val MAX_SCHEDULED = 60
    private const val PREFS = "scheduler"
    private const val KEY_SCHEDULED = "scheduled"
    private val mutex = Mutex()

    private fun alarmManager(ctx: Context): AlarmManager =
        ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun pending(ctx: Context, medId: Long, at: Long, snooze: Boolean): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .setAction(Notifier.ACTION_ALARM)
            .setData(Uri.parse("meds://${if (snooze) "snooze" else "dose"}/$medId/$at"))
            .putExtra(Notifier.EXTRA_MED, medId)
            .putExtra(Notifier.EXTRA_AT, at)
        return PendingIntent.getBroadcast(
            ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun canScheduleExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager(ctx).canScheduleExactAlarms()

    private fun setAlarm(am: AlarmManager, triggerAt: Long, pi: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    fun cancelDose(ctx: Context, medId: Long, at: Long) {
        val am = alarmManager(ctx)
        am.cancel(pending(ctx, medId, at, false))
        am.cancel(pending(ctx, medId, at, true))
    }

    fun scheduleSnooze(ctx: Context, medId: Long, at: Long, minutes: Int) {
        val trigger = System.currentTimeMillis() + minutes * 60_000L
        setAlarm(alarmManager(ctx), trigger, pending(ctx, medId, at, true))
    }

    fun scheduleTest(ctx: Context) {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .setAction(Notifier.ACTION_ALARM)
            .setData(Uri.parse("meds://test"))
            .putExtra(Notifier.EXTRA_TEST, true)
        val pi = PendingIntent.getBroadcast(
            ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        setAlarm(alarmManager(ctx), System.currentTimeMillis() + 5_000L, pi)
    }

    /** Reconstrói a janela de alarmes. Pode chamar-se sempre que se quiser. */
    suspend fun rescheduleAll(ctx: Context) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val app = ctx.applicationContext
                val db = AppDatabase.get(app)
                val now = System.currentTimeMillis()
                val horizon = now + 30L * 24 * 3_600_000L

                val meds = db.medicationDao().getAll().filter { it.isActive }
                val handled = db.doseLogDao().futureHandled(now)
                    .map { Pair(it.medicationId, it.scheduledAt) }
                    .toSet()

                val upcoming = meds
                    .flatMap { m ->
                        m.occurrences(now, horizon)
                            .filter { Pair(m.id, it) !in handled }
                            .map { Pair(m, it) }
                    }
                    .sortedBy { it.second }
                    .take(MAX_SCHEDULED)

                val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val am = alarmManager(app)

                // Cancela o que tinha sido agendado antes.
                prefs.getStringSet(KEY_SCHEDULED, emptySet())?.forEach { k ->
                    val p = k.split('|')
                    val id = p.getOrNull(0)?.toLongOrNull()
                    val at = p.getOrNull(1)?.toLongOrNull()
                    if (id != null && at != null) am.cancel(pending(app, id, at, false))
                }

                val keys = HashSet<String>()
                for ((m, at) in upcoming) {
                    setAlarm(am, at, pending(app, m.id, at, false))
                    keys.add("${m.id}|$at")
                }
                prefs.edit().putStringSet(KEY_SCHEDULED, keys).apply()
            }
        }
    }
}

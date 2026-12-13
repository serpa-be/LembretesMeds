package pt.exemplo.lembretemeds

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Fmt {
    private val pt = Locale.forLanguageTag("pt-PT")
    private val hm = DateTimeFormatter.ofPattern("HH:mm")
    private val dayFmt = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", pt)
    private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val dateTimeFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

    private fun zdt(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())

    fun time(ms: Long): String = zdt(ms).format(hm)
    fun minutes(m: Int): String = String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)
    fun dayHeader(ms: Long): String = zdt(ms).format(dayFmt).replaceFirstChar { it.uppercase() }
    fun date(ms: Long): String = zdt(ms).format(dateFmt)
    fun dateTime(ms: Long): String = zdt(ms).format(dateTimeFmt)

    fun truncMinute(ms: Long): Long = ms / 60_000L * 60_000L
    fun startOfDay(ms: Long): Long =
        zdt(ms).toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

object Prefs {
    private const val FILE = "settings"
    fun snoozeMinutes(ctx: android.content.Context): Int =
        ctx.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getInt("snooze", 10)

    fun setSnoozeMinutes(ctx: android.content.Context, v: Int) {
        ctx.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit().putInt("snooze", v).apply()
    }

    fun askedNotificationPermission(ctx: android.content.Context): Boolean =
        ctx.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getBoolean("asked_notif", false)

    fun setAskedNotificationPermission(ctx: android.content.Context) {
        ctx.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit().putBoolean("asked_notif", true).apply()
    }
}

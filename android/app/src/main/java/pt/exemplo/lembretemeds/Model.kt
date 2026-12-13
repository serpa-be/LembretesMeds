package pt.exemplo.lembretemeds

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object Kind {
    const val DAILY = "daily"
    const val WEEKDAYS = "weekdays"
    const val EVERY_HOURS = "everyXHours"
    const val EVERY_DAYS = "everyXDays"
    val all = listOf(DAILY, WEEKDAYS, EVERY_HOURS, EVERY_DAYS)

    fun title(k: String): String = when (k) {
        DAILY -> "Todos os dias"
        WEEKDAYS -> "Dias da semana"
        EVERY_HOURS -> "A cada X horas"
        EVERY_DAYS -> "A cada X dias"
        else -> k
    }
}

object Status {
    const val TAKEN = "taken"
    const val SNOOZED = "snoozed"
    const val SKIPPED = "skipped"
    const val MISSED = "missed"
}

/** Depois deste tempo sem confirmação, a toma passa a "atrasada/falhada". */
const val GRACE_MS = 30L * 60L * 1000L

@Entity(tableName = "medications")
data class Medication(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val generico: String = "",
    val notes: String = "",
    val comprimidosPorToma: Double = 1.0,
    val isActive: Boolean = true,
    val kind: String = Kind.DAILY,
    /** Minutos desde a meia-noite, separados por vírgula (480 = 08:00). */
    val timesOfDay: String = "480",
    /** 1 = segunda ... 7 = domingo, separados por vírgula. */
    val weekdays: String = "",
    val intervalHours: Int = 8,
    val intervalDays: Int = 2,
    /** Âncora do calendário em milissegundos: nunca há tomas antes. */
    val startAt: Long,
    /** Até onde as tomas passadas já foram verificadas. */
    val lastReconciledAt: Long,
    val controlarStock: Boolean = false,
    val stockComprimidos: Double = 0.0,
    val stockMinimoAlerta: Int = 20,
    val quantidadeReposicao: Int = 20,
    val createdAt: Long
)

@Entity(
    tableName = "dose_logs",
    indices = [Index(value = ["medicationId", "scheduledAt"], unique = true)]
)
data class DoseLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicationId: Long,
    /** Cópia: o histórico sobrevive se o medicamento for apagado. */
    val medicationName: String,
    val doseText: String,
    val scheduledAt: Long,
    val status: String,
    val actionAt: Long? = null,
    val snoozedUntil: Long? = null,
    val snoozeCount: Int = 0,
    val stockDeduzido: Double = 0.0
)

// ---------- Ajudantes (fora da classe, para o Room não os tratar como colunas) ----------

fun Medication.timesList(): List<Int> =
    timesOfDay.split(',').mapNotNull { it.trim().toIntOrNull() }.distinct().sorted()

fun Medication.weekdaysSet(): Set<Int> =
    weekdays.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()

fun Medication.doseTexto(): String = Num.comprimidosTexto(comprimidosPorToma)

val Medication.stockBaixo: Boolean
    get() = controlarStock && stockComprimidos <= stockMinimoAlerta.toDouble()

val Medication.stockEsgotado: Boolean
    get() = controlarStock && stockComprimidos <= 0.0

fun Medication.stockTexto(): String =
    if (stockEsgotado) "Sem stock" else "Stock baixo: ${Num.comprimidosTexto(stockComprimidos)}"

private fun Medication.runsOn(day: LocalDate, zone: ZoneId): Boolean = when (kind) {
    Kind.WEEKDAYS -> weekdaysSet().contains(day.dayOfWeek.value)
    Kind.EVERY_DAYS -> {
        val start = Instant.ofEpochMilli(startAt).atZone(zone).toLocalDate()
        val d = ChronoUnit.DAYS.between(start, day)
        d >= 0 && d % maxOf(intervalDays, 1).toLong() == 0L
    }
    else -> true
}

/** Todas as tomas previstas no intervalo [fromMs, toMs). */
fun Medication.occurrences(
    fromMs: Long,
    toMs: Long,
    zone: ZoneId = ZoneId.systemDefault()
): List<Long> {
    val result = ArrayList<Long>()

    if (kind == Kind.EVERY_HOURS) {
        val step = maxOf(intervalHours, 1) * 3_600_000L
        var t = startAt
        if (t < fromMs) {
            val skips = (fromMs - t) / step
            t += skips * step
            if (t < fromMs) t += step
        }
        while (t < toMs) {
            result.add(t)
            t += step
        }
        return result
    }

    val times = timesList()
    var day = Instant.ofEpochMilli(fromMs).atZone(zone).toLocalDate()
    val lastDay = Instant.ofEpochMilli(toMs).atZone(zone).toLocalDate()
    while (!day.isAfter(lastDay)) {
        if (runsOn(day, zone)) {
            for (m in times) {
                val ms = day.atTime(m / 60, m % 60).atZone(zone).toInstant().toEpochMilli()
                if (ms >= fromMs && ms < toMs && ms >= startAt) result.add(ms)
            }
        }
        day = day.plusDays(1)
    }
    return result.sorted()
}

private val weekdayShort = arrayOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")
val weekdayLong = arrayOf(
    "Segunda-feira", "Terça-feira", "Quarta-feira", "Quinta-feira",
    "Sexta-feira", "Sábado", "Domingo"
)

fun Medication.scheduleSummary(): String {
    val times = timesList().joinToString(", ") { Fmt.minutes(it) }
    return when (kind) {
        Kind.WEEKDAYS -> {
            val names = weekdaysSet().sorted().joinToString(", ") { weekdayShort[it - 1] }
            "$names · $times"
        }
        Kind.EVERY_HOURS -> "A cada $intervalHours h desde as ${Fmt.time(startAt)}"
        Kind.EVERY_DAYS -> "A cada $intervalDays dias · $times"
        else -> "Todos os dias · $times"
    }
}

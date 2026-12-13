package pt.exemplo.lembretemeds

import android.content.Context
import androidx.room.withTransaction

object DoseRecorder {

    private data class Outcome(val med: Medication, val lowStock: Boolean)

    /** Tomado, saltado ou adiado: um único ponto de entrada (usado pela UI e pelas notificações). */
    suspend fun apply(
        ctx: Context,
        medId: Long,
        at: Long,
        status: String,
        snoozeMinutes: Int = Prefs.snoozeMinutes(ctx)
    ) {
        val app = ctx.applicationContext
        val db = AppDatabase.get(app)
        val now = System.currentTimeMillis()

        val outcome: Outcome? = db.withTransaction {
            val mdao = db.medicationDao()
            val ldao = db.doseLogDao()
            val med = mdao.getById(medId) ?: return@withTransaction null
            val existing = ldao.find(medId, at)
            val wasTaken = existing?.status == Status.TAKEN

            var entry = existing ?: DoseLog(
                medicationId = medId,
                medicationName = med.name,
                doseText = med.doseTexto(),
                scheduledAt = at,
                status = status
            )
            var updatedMed = med
            var low = false

            if (status == Status.TAKEN && !wasTaken) {
                // Desconta os comprimidos da toma (nunca abaixo de 0).
                if (med.controlarStock) {
                    val before = med.stockComprimidos
                    val after = Num.arredondar(maxOf(before - maxOf(med.comprimidosPorToma, 0.0), 0.0))
                    entry = entry.copy(stockDeduzido = Num.arredondar(before - after))
                    updatedMed = med.copy(stockComprimidos = after)
                    val limit = med.stockMinimoAlerta.toDouble()
                    low = (before > limit && after <= limit) || (after <= 0.0 && before > 0.0)
                } else {
                    entry = entry.copy(stockDeduzido = 0.0)
                }
            } else if (status != Status.TAKEN && wasTaken) {
                // Deixou de estar "tomada": repõe exatamente o que foi descontado.
                if (med.controlarStock && entry.stockDeduzido > 0.0) {
                    updatedMed = med.copy(
                        stockComprimidos = Num.arredondar(med.stockComprimidos + entry.stockDeduzido)
                    )
                }
                entry = entry.copy(stockDeduzido = 0.0)
            }

            entry = when (status) {
                Status.TAKEN, Status.SKIPPED ->
                    entry.copy(status = status, actionAt = now, snoozedUntil = null)
                Status.SNOOZED ->
                    entry.copy(
                        status = status,
                        snoozeCount = entry.snoozeCount + 1,
                        snoozedUntil = now + snoozeMinutes * 60_000L
                    )
                else -> entry.copy(status = status)
            }

            if (updatedMed != med) mdao.update(updatedMed)
            if (existing == null) ldao.insert(entry) else ldao.update(entry)
            Outcome(updatedMed, low)
        }

        if (outcome == null) return

        Scheduler.cancelDose(app, medId, at)
        Notifier.cancelDose(app, medId, at)
        if (status == Status.SNOOZED) Scheduler.scheduleSnooze(app, medId, at, snoozeMinutes)
        if (outcome.lowStock) Notifier.showLowStock(app, outcome.med)
        if (!outcome.med.stockBaixo) Notifier.cancelStock(app, medId)
    }

    /** Desfaz o registo de uma toma (e devolve os comprimidos, se foi tomada). */
    suspend fun undo(ctx: Context, medId: Long, at: Long) {
        val app = ctx.applicationContext
        val db = AppDatabase.get(app)
        db.withTransaction {
            val entry = db.doseLogDao().find(medId, at) ?: return@withTransaction
            if (entry.status == Status.TAKEN && entry.stockDeduzido > 0.0) {
                val med = db.medicationDao().getById(medId)
                if (med != null && med.controlarStock) {
                    db.medicationDao().update(
                        med.copy(stockComprimidos = Num.arredondar(med.stockComprimidos + entry.stockDeduzido))
                    )
                }
            }
            db.doseLogDao().delete(entry)
        }
        val med = db.medicationDao().getById(medId)
        if (med != null && !med.stockBaixo) Notifier.cancelStock(app, medId)
        Scheduler.rescheduleAll(app)   // se a toma é futura, o alarme volta
    }

    /**
     * Grava como "Falhada" as tomas passadas (com mais de 30 minutos) sem qualquer registo.
     * Chamar ao abrir a app e antes de editar, desativar ou apagar um medicamento.
     */
    suspend fun reconcileMissed(ctx: Context, now: Long = System.currentTimeMillis()) {
        val db = AppDatabase.get(ctx.applicationContext)
        db.withTransaction {
            val cutoff = now - GRACE_MS
            val floorMs = now - 60L * 24 * 3_600_000L
            val mdao = db.medicationDao()
            val ldao = db.doseLogDao()

            for (med in mdao.getAll().filter { it.isActive }) {
                val from = maxOf(med.lastReconciledAt, floorMs)
                if (from >= cutoff) continue
                val known = ldao.forMedSince(med.id, from).map { it.scheduledAt }.toSet()
                val missed = med.occurrences(from, cutoff)
                    .filter { it !in known }
                    .map {
                        DoseLog(
                            medicationId = med.id,
                            medicationName = med.name,
                            doseText = med.doseTexto(),
                            scheduledAt = it,
                            status = Status.MISSED
                        )
                    }
                if (missed.isNotEmpty()) ldao.insertAll(missed)
                mdao.update(med.copy(lastReconciledAt = cutoff))
            }

            // Adiadas que ninguém confirmou depois da soneca também são falhadas.
            for (s in ldao.snoozed()) {
                if ((s.snoozedUntil ?: s.scheduledAt) <= cutoff) {
                    ldao.update(s.copy(status = Status.MISSED))
                }
            }
        }
    }
}

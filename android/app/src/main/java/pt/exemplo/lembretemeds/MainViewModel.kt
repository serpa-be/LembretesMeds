package pt.exemplo.lembretemeds

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application = app
    private val db = AppDatabase.get(app)
    private val since = System.currentTimeMillis() - 35L * 24 * 3_600_000L

    val meds: StateFlow<List<Medication>> =
        db.medicationDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val logs: StateFlow<List<DoseLog>> =
        db.doseLogDao().observeSince(since)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Chamar sempre que a app volta ao ecrã. */
    fun onResume() {
        viewModelScope.launch {
            DoseRecorder.reconcileMissed(ctx)
            Scheduler.rescheduleAll(ctx)
        }
    }

    fun refreshSchedule() {
        viewModelScope.launch { Scheduler.rescheduleAll(ctx) }
    }

    fun take(m: Medication, at: Long) {
        viewModelScope.launch { DoseRecorder.apply(ctx, m.id, at, Status.TAKEN) }
    }

    fun snooze(m: Medication, at: Long) {
        viewModelScope.launch { DoseRecorder.apply(ctx, m.id, at, Status.SNOOZED) }
    }

    fun skip(m: Medication, at: Long) {
        viewModelScope.launch { DoseRecorder.apply(ctx, m.id, at, Status.SKIPPED) }
    }

    fun undo(m: Medication, at: Long) {
        viewModelScope.launch { DoseRecorder.undo(ctx, m.id, at) }
    }

    /** Cria ou atualiza. Fecha o passado com as regras antigas antes de mudar as regras. */
    fun save(m: Medication) {
        viewModelScope.launch {
            val mdao = db.medicationDao()
            val old = if (m.id != 0L) mdao.getById(m.id) else null
            if (old?.isActive == true) DoseRecorder.reconcileMissed(ctx)
            val fresh = if (m.id != 0L) mdao.getById(m.id) else null
            val now = System.currentTimeMillis()

            val savedId: Long
            if (fresh == null) {
                savedId = mdao.insert(m.copy(id = 0, lastReconciledAt = now, createdAt = now))
            } else {
                val reactivated = !fresh.isActive && m.isActive
                mdao.update(
                    m.copy(
                        lastReconciledAt = if (reactivated) now else fresh.lastReconciledAt,
                        createdAt = fresh.createdAt
                    )
                )
                savedId = fresh.id
            }
            val saved = mdao.getById(savedId)
            if (saved != null && !saved.stockBaixo) Notifier.cancelStock(ctx, savedId)
            Scheduler.rescheduleAll(ctx)
        }
    }

    fun setActive(m: Medication, active: Boolean) = save(m.copy(isActive = active))

    fun delete(m: Medication) {
        viewModelScope.launch {
            DoseRecorder.reconcileMissed(ctx)
            db.medicationDao().getById(m.id)?.let { db.medicationDao().delete(it) }
            Notifier.cancelStock(ctx, m.id)
            Scheduler.rescheduleAll(ctx)
        }
    }

    /** Um único botão "Repor": soma a quantidade definida para este medicamento. */
    fun refill(m: Medication) {
        viewModelScope.launch {
            val mdao = db.medicationDao()
            val fresh = mdao.getById(m.id) ?: return@launch
            val updated = fresh.copy(
                stockComprimidos = Num.arredondar(fresh.stockComprimidos + maxOf(fresh.quantidadeReposicao, 1))
            )
            mdao.update(updated)
            if (!updated.stockBaixo) Notifier.cancelStock(ctx, m.id)
        }
    }
}

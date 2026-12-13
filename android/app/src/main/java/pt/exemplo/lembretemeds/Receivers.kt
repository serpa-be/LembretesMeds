package pt.exemplo.lembretemeds

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MedsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannels(this)
    }
}

/** Dispara à hora de cada toma (e no fim de cada soneca). */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent.getBooleanExtra(Notifier.EXTRA_TEST, false)) {
                    Notifier.showTest(app)
                } else {
                    val medId = intent.getLongExtra(Notifier.EXTRA_MED, -1L)
                    val at = intent.getLongExtra(Notifier.EXTRA_AT, -1L)
                    if (medId >= 0 && at >= 0) {
                        val db = AppDatabase.get(app)
                        val med = db.medicationDao().getById(medId)
                        val log = db.doseLogDao().find(medId, at)
                        val done = log?.status == Status.TAKEN || log?.status == Status.SKIPPED
                        if (med != null && med.isActive && !done) Notifier.showDose(app, med, at)
                    }
                }
                Scheduler.rescheduleAll(app)   // renova a janela de alarmes
            } finally {
                result.finish()
            }
        }
    }
}

/** Botões "Tomado" e "Soneca" da notificação: funcionam com a app fechada. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        val app = context.applicationContext
        val medId = intent.getLongExtra(Notifier.EXTRA_MED, -1L)
        val at = intent.getLongExtra(Notifier.EXTRA_AT, -1L)
        val action = intent.action
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (medId >= 0 && at >= 0) {
                    when (action) {
                        Notifier.ACTION_TAKEN -> DoseRecorder.apply(app, medId, at, Status.TAKEN)
                        Notifier.ACTION_SNOOZE -> DoseRecorder.apply(app, medId, at, Status.SNOOZED)
                    }
                    Notifier.cancelDose(app, medId, at)
                }
            } finally {
                result.finish()
            }
        }
    }
}

/** Reagenda os alarmes depois de reiniciar, atualizar a app ou mudar a hora/fuso. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Scheduler.rescheduleAll(app)
            } finally {
                result.finish()
            }
        }
    }
}

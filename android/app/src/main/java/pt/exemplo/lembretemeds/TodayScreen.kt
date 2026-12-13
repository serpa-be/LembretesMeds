package pt.exemplo.lembretemeds

import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId

sealed interface DoseState {
    data object Pending : DoseState
    data object Overdue : DoseState
    data object Taken : DoseState
    data class Snoozed(val until: Long) : DoseState
    data object Skipped : DoseState
}

data class DoseItem(val med: Medication, val at: Long, val log: DoseLog?) {
    fun state(now: Long): DoseState {
        val l = log
        if (l != null) {
            when (l.status) {
                Status.TAKEN -> return DoseState.Taken
                Status.SKIPPED -> return DoseState.Skipped
                Status.MISSED -> return DoseState.Overdue
                Status.SNOOZED -> {
                    val until = l.snoozedUntil
                    if (until != null && until > now) return DoseState.Snoozed(until)
                }
            }
        }
        return if (now > at + GRACE_MS) DoseState.Overdue else DoseState.Pending
    }
}

fun buildDoseItems(meds: List<Medication>, logs: List<DoseLog>, now: Long): List<DoseItem> {
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val byKey = logs.associateBy { Pair(it.medicationId, it.scheduledAt) }
    return meds
        .filter { it.isActive }
        .flatMap { m -> m.occurrences(start, end).map { at -> DoseItem(m, at, byKey[Pair(m.id, at)]) } }
        .sortedBy { it.at }
}

@Composable
fun stateColor(s: DoseState): Color {
    val dark = isSystemInDarkTheme()
    return when (s) {
        DoseState.Pending -> if (dark) Color(0xFF8AB4F8) else Color(0xFF1A5FBF)
        DoseState.Overdue -> if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E)
        DoseState.Taken -> if (dark) Color(0xFF81C995) else Color(0xFF1B6E34)
        is DoseState.Snoozed -> if (dark) Color(0xFFFFB74D) else Color(0xFF9A5A00)
        DoseState.Skipped -> if (dark) Color(0xFFBDBDBD) else Color(0xFF616161)
    }
}

@Composable
fun StatusGlyph(state: DoseState, color: Color, size: Dp = 34.dp) {
    when (state) {
        DoseState.Pending -> Box(Modifier.size(size - 4.dp).border(3.dp, color, CircleShape))
        DoseState.Overdue -> Icon(Icons.Filled.Warning, contentDescription = null, tint = color, modifier = Modifier.size(size))
        DoseState.Taken -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = color, modifier = Modifier.size(size))
        is DoseState.Snoozed -> Icon(Icons.Filled.Refresh, contentDescription = null, tint = color, modifier = Modifier.size(size))
        DoseState.Skipped -> Icon(Icons.Filled.Close, contentDescription = null, tint = color, modifier = Modifier.size(size))
    }
}

private fun stateLabel(item: DoseItem, state: DoseState): String = when (state) {
    DoseState.Pending -> "Pendente"
    DoseState.Overdue -> "Atrasado"
    DoseState.Taken -> item.log?.actionAt?.let { "Tomado às ${Fmt.time(it)}" } ?: "Tomado"
    is DoseState.Snoozed -> "Adiado até ${Fmt.time(state.until)}"
    DoseState.Skipped -> "Saltado"
}

@Composable
fun TodayScreen(
    meds: List<Medication>,
    logs: List<DoseLog>,
    now: Long,
    notificationsOk: Boolean,
    exactOk: Boolean,
    onEnableNotifications: () -> Unit,
    onEnableExact: () -> Unit,
    onTake: (Medication, Long) -> Unit,
    onUndo: (Medication, Long) -> Unit,
    onSnooze: (Medication, Long) -> Unit,
    onSkip: (Medication, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val doses = remember(meds, logs, now / 60_000L) { buildDoseItems(meds, logs, now) }
    val done = doses.count { it.state(now) is DoseState.Taken }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!notificationsOk) {
            item {
                BannerCard(
                    text = "As notificações estão desativadas: a app não o consegue avisar.",
                    button = "Ativar lembretes",
                    onClick = onEnableNotifications
                )
            }
        }
        if (!exactOk) {
            item {
                BannerCard(
                    text = "Permita «Alarmes e lembretes» para os avisos tocarem à hora certa.",
                    button = "Abrir definições",
                    onClick = onEnableExact
                )
            }
        }

        if (doses.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Sem tomas hoje", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Adicione um medicamento no separador Medicamentos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                Text(
                    "$done de ${doses.size} tomadas · ${Fmt.dayHeader(now)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(doses, key = { "${it.med.id}-${it.at}" }) { item ->
                DoseRow(
                    item = item,
                    now = now,
                    onTake = { onTake(item.med, item.at) },
                    onUndo = { onUndo(item.med, item.at) },
                    onSnooze = { onSnooze(item.med, item.at) },
                    onSkip = { onSkip(item.med, item.at) }
                )
            }
        }
    }
}

@Composable
private fun BannerCard(text: String, button: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onClick) { Text(button) }
        }
    }
}

@Composable
fun DoseRow(
    item: DoseItem,
    now: Long,
    onTake: () -> Unit,
    onUndo: () -> Unit,
    onSnooze: () -> Unit,
    onSkip: () -> Unit
) {
    val state = item.state(now)
    val color = stateColor(state)
    var menu by remember { mutableStateOf(false) }
    val med = item.med

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val desc = if (state is DoseState.Taken) "Desfazer toma de ${med.name}" else "Marcar ${med.name} como tomado"
            IconButton(
                onClick = { if (state is DoseState.Taken) onUndo() else onTake() },
                modifier = Modifier.size(56.dp).semantics { contentDescription = desc }
            ) {
                StatusGlyph(state, color)
            }

            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(med.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (med.generico.isNotBlank()) {
                    Text(
                        med.generico,
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val detail = listOf(med.doseTexto(), med.notes).filter { it.isNotBlank() }.joinToString(" · ")
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stateLabel(item, state),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = color
                )
                if (med.stockBaixo) {
                    Text(
                        "⚠ " + med.stockTexto(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (med.stockEsgotado) stateColor(DoseState.Overdue) else stateColor(DoseState.Snoozed(0))
                    )
                }
            }

            Text(Fmt.time(item.at), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Mais opções")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Adiar") }, onClick = { menu = false; onSnooze() })
                    DropdownMenuItem(text = { Text("Saltar") }, onClick = { menu = false; onSkip() })
                }
            }
        }
    }
}

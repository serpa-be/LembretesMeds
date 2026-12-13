package pt.exemplo.lembretemeds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private const val DAY_MS = 86_400_000L

@Composable
fun HistoryScreen(logs: List<DoseLog>, now: Long, modifier: Modifier = Modifier) {
    var filter by rememberSaveable { mutableStateOf(0) }

    val recent = remember(logs, now / 60_000L) {
        logs.filter { it.scheduledAt >= now - 30 * DAY_MS && it.scheduledAt <= now + DAY_MS }
    }
    val filtered = when (filter) {
        1 -> recent.filter { it.status == Status.TAKEN }
        2 -> recent.filter { it.status == Status.MISSED || it.status == Status.SKIPPED }
        else -> recent
    }
    val grouped = filtered
        .groupBy { Fmt.startOfDay(it.scheduledAt) }
        .toList()
        .sortedByDescending { it.first }

    val week = recent.filter { it.scheduledAt >= now - 7 * DAY_MS && it.scheduledAt <= now && it.status != Status.SNOOZED }
    val adherence = if (week.isEmpty()) null else {
        val taken = week.count { it.status == Status.TAKEN }
        "Últimos 7 dias: ${taken * 100 / week.size} % tomadas ($taken de ${week.size})"
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Todas", "Tomadas", "Falhadas").forEachIndexed { i, label ->
                    FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(label) })
                }
            }
        }
        if (adherence != null) {
            item { Text(adherence, style = MaterialTheme.typography.titleSmall) }
        }
        if (recent.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 32.dp)) {
                    Text("Sem histórico", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "As tomas aparecem aqui depois de acontecerem.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        grouped.forEach { (day, dayLogs) ->
            item(key = "h$day") {
                Text(
                    Fmt.dayHeader(day),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(dayLogs.sortedBy { it.scheduledAt }, key = { it.id }) { log -> LogRow(log) }
        }
    }
}

@Composable
private fun LogRow(log: DoseLog) {
    val state: DoseState = when (log.status) {
        Status.TAKEN -> DoseState.Taken
        Status.SKIPPED -> DoseState.Skipped
        Status.SNOOZED -> DoseState.Snoozed(log.snoozedUntil ?: 0L)
        else -> DoseState.Overdue
    }
    val color = stateColor(state)
    var text = when (log.status) {
        Status.TAKEN -> "Tomado" + (log.actionAt?.let { " às " + Fmt.time(it) } ?: "")
        Status.MISSED -> "Falhada"
        Status.SKIPPED -> "Saltada"
        else -> "Adiada"
    }
    if (log.snoozeCount > 0) text += " · adiada ${log.snoozeCount}×"

    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatusGlyph(state, color, size = 28.dp)
            Column(Modifier.weight(1f)) {
                Text(log.medicationName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Bold)
            }
            Text(Fmt.time(log.scheduledAt), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

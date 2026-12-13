package pt.exemplo.lembretemeds

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun MedicationsScreen(
    meds: List<Medication>,
    snoozeMinutes: Int,
    onSnoozeChange: (Int) -> Unit,
    onEdit: (Medication) -> Unit,
    onToggle: (Medication, Boolean) -> Unit,
    onDelete: (Medication) -> Unit,
    onRefill: (Medication) -> Unit,
    onTestAlert: () -> Unit,
    onSoundSettings: () -> Unit,
    onBatterySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var toDelete by remember { mutableStateOf<Medication?>(null) }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (meds.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 32.dp)) {
                    Text("Sem medicamentos", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Toque em Adicionar para criar o primeiro.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(meds, key = { it.id }) { med ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.weight(1f).clickable { onEdit(med) },
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                med.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (med.isActive) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (med.generico.isNotBlank()) {
                                Text(
                                    med.generico,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(med.doseTexto(), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                med.scheduleSummary(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (med.controlarStock) {
                                Text(
                                    if (med.stockBaixo) "⚠ " + med.stockTexto()
                                    else "Stock: " + Num.comprimidosTexto(med.stockComprimidos),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (med.stockBaixo) stateColor(DoseState.Overdue)
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = med.isActive,
                            onCheckedChange = { onToggle(med, it) }
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (med.controlarStock) {
                            FilledTonalButton(onClick = { onRefill(med) }) {
                                Text("Repor +${maxOf(med.quantidadeReposicao, 1)}")
                            }
                        } else {
                            Text("")
                        }
                        IconButton(onClick = { toDelete = med }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Apagar ${med.name}")
                        }
                    }
                }
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Definições", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Tempo de soneca", style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 30).forEach { m ->
                            FilterChip(
                                selected = snoozeMinutes == m,
                                onClick = { onSnoozeChange(m) },
                                label = { Text("$m min") }
                            )
                        }
                    }
                    OutlinedButton(onClick = onTestAlert, modifier = Modifier.fillMaxWidth()) {
                        Text("Testar alerta com som (5 s)")
                    }
                    OutlinedButton(onClick = onSoundSettings, modifier = Modifier.fillMaxWidth()) {
                        Text("Som das notificações")
                    }
                    OutlinedButton(onClick = onBatterySettings, modifier = Modifier.fillMaxWidth()) {
                        Text("Bateria: permitir sem restrições")
                    }
                    Text(
                        "Depois de «Testar», bloqueie o ecrã. Se o telemóvel estiver em silêncio ou em Não incomodar, o som não toca.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    val target = toDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Apagar ${target.name}?") },
            text = { Text("O histórico de tomas é mantido.") },
            confirmButton = {
                TextButton(onClick = { onDelete(target); toDelete = null }) { Text("Apagar") }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text("Cancelar") }
            }
        )
    }
}

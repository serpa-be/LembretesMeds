@file:OptIn(ExperimentalMaterial3Api::class)

package pt.exemplo.lembretemeds

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

private fun pickTime(ctx: Context, minutes: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(ctx, { _, h, m -> onPicked(h * 60 + m) }, minutes / 60, minutes % 60, true).show()
}

private fun pickDate(ctx: Context, initialMs: Long, withTime: Boolean, onPicked: (Long) -> Unit) {
    val zone = ZoneId.systemDefault()
    val dt = Instant.ofEpochMilli(initialMs).atZone(zone).toLocalDateTime()
    DatePickerDialog(ctx, { _, y, mo, d ->
        if (withTime) {
            TimePickerDialog(ctx, { _, h, mi ->
                onPicked(LocalDateTime.of(y, mo + 1, d, h, mi).atZone(zone).toInstant().toEpochMilli())
            }, dt.hour, dt.minute, true).show()
        } else {
            onPicked(LocalDateTime.of(y, mo + 1, d, 0, 0).atZone(zone).toInstant().toEpochMilli())
        }
    }, dt.year, dt.monthValue - 1, dt.dayOfMonth).show()
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    decimal: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    supporting: String? = null,
    isError: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            onChange(raw.filter { c -> c.isDigit() || (decimal && (c == ',' || c == '.')) })
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        isError = isError,
        supportingText = if (supporting != null) { { Text(supporting) } } else null,
        modifier = modifier
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp)
    )
}

@Composable
fun MedicationFormScreen(
    initial: Medication?,
    onBack: () -> Unit,
    onSave: (Medication) -> Unit
) {
    val ctx = LocalContext.current
    val nowMs = System.currentTimeMillis()

    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var generico by rememberSaveable { mutableStateOf(initial?.generico ?: "") }
    var comprimidos by rememberSaveable {
        mutableStateOf(initial?.let { Num.formatar(it.comprimidosPorToma) } ?: "1")
    }
    var notes by rememberSaveable { mutableStateOf(initial?.notes ?: "") }

    var kind by rememberSaveable { mutableStateOf(initial?.kind ?: Kind.DAILY) }
    var timesCsv by rememberSaveable { mutableStateOf(initial?.timesOfDay ?: "480") }
    var weekdaysCsv by rememberSaveable { mutableStateOf(initial?.weekdays?.ifBlank { "1,2,3,4,5" } ?: "1,2,3,4,5") }
    var intervalHours by rememberSaveable { mutableStateOf((initial?.intervalHours ?: 8).toString()) }
    var intervalDays by rememberSaveable { mutableStateOf((initial?.intervalDays ?: 2).toString()) }
    var startAt by rememberSaveable { mutableStateOf(initial?.startAt ?: Fmt.truncMinute(nowMs)) }

    var controlarStock by rememberSaveable { mutableStateOf(initial?.controlarStock ?: false) }
    var stock by rememberSaveable {
        mutableStateOf(initial?.let { Num.formatar(it.stockComprimidos) } ?: "0")
    }
    var reposicao by rememberSaveable { mutableStateOf((initial?.quantidadeReposicao ?: 20).toString()) }
    var minimo by rememberSaveable { mutableStateOf((initial?.stockMinimoAlerta ?: 20).toString()) }
    var active by rememberSaveable { mutableStateOf(initial?.isActive ?: true) }

    val times = timesCsv.split(',').mapNotNull { it.trim().toIntOrNull() }
    val weekdaySet = weekdaysCsv.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
    fun setTimes(l: List<Int>) { timesCsv = l.joinToString(",") }

    val dose = Num.parse(comprimidos)
    val hoursValue = intervalHours.toIntOrNull()
    val daysValue = intervalDays.toIntOrNull()
    val doseOk = dose != null && dose > 0.0
    val canSave = name.isNotBlank() && doseOk &&
        (kind != Kind.WEEKDAYS || weekdaySet.isNotEmpty()) &&
        (kind != Kind.EVERY_HOURS || (hoursValue != null && hoursValue in 1..24)) &&
        (kind != Kind.EVERY_DAYS || (daysValue != null && daysValue >= 2)) &&
        (kind == Kind.EVERY_HOURS || kind == Kind.EVERY_DAYS || times.isNotEmpty())

    val refillAmount = maxOf(reposicao.toIntOrNull() ?: 20, 1)

    fun save() {
        val d = dose ?: return
        val anchor = when (kind) {
            Kind.EVERY_HOURS -> Fmt.truncMinute(startAt)
            Kind.EVERY_DAYS -> Fmt.startOfDay(startAt)
            else -> if (initial != null && (initial.kind == Kind.DAILY || initial.kind == Kind.WEEKDAYS)) {
                initial.startAt
            } else {
                Fmt.truncMinute(System.currentTimeMillis())
            }
        }
        val now = System.currentTimeMillis()
        val base = initial ?: Medication(name = "", startAt = anchor, lastReconciledAt = now, createdAt = now)
        onSave(
            base.copy(
                name = name.trim(),
                generico = generico.trim(),
                notes = notes.trim(),
                comprimidosPorToma = Num.arredondar(d),
                isActive = active,
                kind = kind,
                timesOfDay = times.distinct().sorted().joinToString(","),
                weekdays = weekdaySet.sorted().joinToString(","),
                intervalHours = hoursValue ?: 8,
                intervalDays = daysValue ?: 2,
                startAt = anchor,
                controlarStock = controlarStock,
                stockComprimidos = Num.arredondar(Num.parse(stock) ?: 0.0),
                stockMinimoAlerta = minOf(minimo.toIntOrNull() ?: 20, 99999),
                quantidadeReposicao = minOf(refillAmount, 99999)
            )
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (initial == null) "Novo medicamento" else "Editar medicamento") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    TextButton(onClick = { save() }, enabled = canSave) { Text("Guardar") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionTitle("Medicamento")
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Nome (ex.: Brufen)") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = generico, onValueChange = { generico = it },
                label = { Text("Genérico (opcional, ex.: Ibuprofeno)") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            NumberField(
                label = "Comprimidos por toma",
                value = comprimidos, onChange = { comprimidos = it }, decimal = true,
                supporting = if (doseOk) "Pode usar decimais, por exemplo 0,5 ou 1,5." else "Indique um número maior que 0.",
                isError = !doseOk
            )
            OutlinedTextField(
                value = notes, onValueChange = { notes = it },
                label = { Text("Notas (ex.: após as refeições)") },
                modifier = Modifier.fillMaxWidth()
            )

            SectionTitle("Frequência")
            Kind.all.forEach { k ->
                Row(
                    Modifier.fillMaxWidth().clickable { kind = k }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = kind == k, onClick = { kind = k })
                    Text(Kind.title(k), style = MaterialTheme.typography.bodyLarge)
                }
            }

            if (kind == Kind.WEEKDAYS) {
                SectionTitle("Dias da semana")
                for (d in 1..7) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(weekdayLong[d - 1], style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = d in weekdaySet,
                            onCheckedChange = { on ->
                                val s = if (on) weekdaySet + d else weekdaySet - d
                                weekdaysCsv = s.sorted().joinToString(",")
                            }
                        )
                    }
                }
            }

            if (kind == Kind.EVERY_HOURS) {
                SectionTitle("Intervalo")
                NumberField(
                    label = "A cada quantas horas (1 a 24)",
                    value = intervalHours, onChange = { intervalHours = it }, decimal = false,
                    isError = hoursValue == null || hoursValue !in 1..24
                )
                OutlinedButton(
                    onClick = { pickDate(ctx, startAt, true) { startAt = it } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Primeira toma: ${Fmt.dateTime(startAt)}") }
            } else {
                if (kind == Kind.EVERY_DAYS) {
                    SectionTitle("Intervalo")
                    NumberField(
                        label = "A cada quantos dias (2 ou mais)",
                        value = intervalDays, onChange = { intervalDays = it }, decimal = false,
                        isError = daysValue == null || daysValue < 2
                    )
                    OutlinedButton(
                        onClick = { pickDate(ctx, startAt, false) { startAt = it } },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Começar em: ${Fmt.date(startAt)}") }
                }
                SectionTitle("Horas")
                times.forEachIndexed { i, m ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                pickTime(ctx, m) { newM ->
                                    val l = times.toMutableList()
                                    l[i] = newM
                                    setTimes(l)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(Fmt.minutes(m), style = MaterialTheme.typography.titleMedium) }
                        if (times.size > 1) {
                            IconButton(onClick = {
                                val l = times.toMutableList()
                                l.removeAt(i)
                                setTimes(l)
                            }) { Icon(Icons.Filled.Delete, contentDescription = "Remover hora") }
                        }
                    }
                }
                FilledTonalButton(onClick = { setTimes(times + 720) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Adicionar hora")
                }
            }

            SectionTitle("Stock")
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Controlar stock", style = MaterialTheme.typography.bodyLarge)
                Switch(checked = controlarStock, onCheckedChange = { controlarStock = it })
            }
            if (controlarStock) {
                NumberField(
                    label = "Stock atual (comprimidos)",
                    value = stock, onChange = { stock = it }, decimal = true
                )
                FilledTonalButton(
                    onClick = {
                        val atual = Num.parse(stock) ?: 0.0
                        stock = Num.formatar(minOf(atual + refillAmount, 999_999.0))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Repor +$refillAmount") }
                NumberField(
                    label = "Quantidade a repor por clique",
                    value = reposicao, onChange = { reposicao = it }, decimal = false
                )
                NumberField(
                    label = "Stock mínimo de aviso",
                    value = minimo, onChange = { minimo = it }, decimal = false
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Desconto por toma", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        Num.comprimidosTexto(dose ?: 0.0),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "O stock é em comprimidos. Cada toma marcada como Tomada desconta o valor de «Comprimidos por toma». " +
                        "Se desfizer a toma, os comprimidos voltam. Avisa quando restarem ${minimo.toIntOrNull() ?: 20} ou menos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (initial != null) {
                SectionTitle("Estado")
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Ativo", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = active, onCheckedChange = { active = it })
                }
            }
            Column(Modifier.padding(bottom = 24.dp)) {}
        }
    }
}

import SwiftUI
import SwiftData
import UIKit

struct TimeEntry: Identifiable {
    let id = UUID()
    var date: Date

    init(minutes: Int) {
        date = Calendar.current.date(bySettingHour: minutes / 60, minute: minutes % 60,
                                     second: 0, of: .now)!
    }
    var minutes: Int {
        let c = Calendar.current.dateComponents([.hour, .minute], from: date)
        return (c.hour ?? 0) * 60 + (c.minute ?? 0)
    }
}

struct MedicationFormView: View {
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    let medication: Medication?

    @State private var name = ""
    @State private var generico = ""
    @State private var notes = ""
    // Campos numéricos em texto: só se convertem ao guardar (evita perder a última edição).
    @State private var comprimidosTexto = "1"
    @State private var stockTexto = "0"
    @State private var minimoTexto = "20"
    @State private var reposicaoTexto = "20"
    @State private var controlarStock = false
    @State private var kind: ScheduleKind = .daily
    @State private var times: [TimeEntry] = [TimeEntry(minutes: 8 * 60)]
    @State private var weekdays: Set<Int> = [2, 3, 4, 5, 6]
    @State private var intervalHours = 8
    @State private var intervalDays = 2
    @State private var startDate = Date()
    @State private var isActive = true

    init(medication: Medication? = nil) {
        self.medication = medication
        guard let m = medication else { return }
        _name = State(initialValue: m.name)
        _generico = State(initialValue: m.generico)
        _notes = State(initialValue: m.notes)
        _comprimidosTexto = State(initialValue: Medication.formatarNumero(m.comprimidosPorToma))
        _stockTexto = State(initialValue: Medication.formatarNumero(m.stockComprimidos))
        _minimoTexto = State(initialValue: String(m.stockMinimoAlerta))
        _reposicaoTexto = State(initialValue: String(m.quantidadeReposicao))
        _controlarStock = State(initialValue: m.controlarStock)
        _kind = State(initialValue: m.kind)
        _times = State(initialValue: m.timesOfDay.isEmpty
                       ? [TimeEntry(minutes: 8 * 60)]
                       : m.timesOfDay.sorted().map { TimeEntry(minutes: $0) })
        _weekdays = State(initialValue: Set(m.weekdays))
        _intervalHours = State(initialValue: m.intervalHours)
        _intervalDays = State(initialValue: m.intervalDays)
        _startDate = State(initialValue: m.startDate)
        _isActive = State(initialValue: m.isActive)
    }

    // MARK: - Valores convertidos

    private var comprimidos: Double? {
        guard let v = Medication.parseNumero(comprimidosTexto), v > 0 else { return nil }
        return Medication.arredondar(v)
    }
    private var stockValor: Double { Medication.arredondar(Medication.parseNumero(stockTexto) ?? 0) }
    private var minimoValor: Int { Int(min(Medication.parseNumero(minimoTexto) ?? 20, 99999)) }
    private var reposicaoValor: Int { max(Int(min(Medication.parseNumero(reposicaoTexto) ?? 20, 99999)), 1) }

    var body: some View {
        Form {
            Section {
                TextField("Nome (ex.: Brufen)", text: $name)
                TextField("Genérico (opcional, ex.: Ibuprofeno)", text: $generico)
                campoNumerico("Comprimidos por toma", texto: $comprimidosTexto, teclado: .decimalPad)
                TextField("Notas (ex.: após as refeições)", text: $notes, axis: .vertical)
            } header: {
                Text("Medicamento")
            } footer: {
                if comprimidos == nil {
                    Text("Indique um número de comprimidos maior que 0.").foregroundStyle(.red)
                } else {
                    Text("Pode usar decimais, por exemplo 0,5 ou 1,5 comprimidos.")
                }
            }

            Section("Frequência") {
                Picker("Repetir", selection: $kind) {
                    ForEach(ScheduleKind.allCases) { Text($0.title).tag($0) }
                }
            }

            if kind == .weekdays {
                Section("Dias da semana") {
                    ForEach(orderedWeekdays, id: \.self) { w in
                        Toggle(Calendar.current.weekdaySymbols[w - 1].capitalized,
                               isOn: binding(for: w))
                    }
                }
            }

            if kind == .everyXHours {
                Section("Intervalo") {
                    Stepper("A cada \(intervalHours) h", value: $intervalHours, in: 1...24)
                    DatePicker("Primeira toma", selection: $startDate)
                }
            } else {
                if kind == .everyXDays {
                    Section("Intervalo") {
                        Stepper("A cada \(intervalDays) dias", value: $intervalDays, in: 2...30)
                        DatePicker("Começar em", selection: $startDate, displayedComponents: .date)
                    }
                }
                Section("Horas") {
                    ForEach($times) { $t in
                        DatePicker("Hora", selection: $t.date, displayedComponents: .hourAndMinute)
                    }
                    .onDelete { offsets in
                        if offsets.count < times.count { times.remove(atOffsets: offsets) }
                    }
                    Button("Adicionar hora", systemImage: "plus.circle.fill") {
                        times.append(TimeEntry(minutes: 12 * 60))
                    }
                }
            }

            Section {
                Toggle("Controlar stock", isOn: $controlarStock)
                if controlarStock {
                    campoNumerico("Stock atual (comprimidos)", texto: $stockTexto, teclado: .decimalPad)
                    Button {
                        stockTexto = Medication.formatarNumero(min(stockValor + Double(reposicaoValor), 999_999))
                    } label: {
                        Label("Repor +\(reposicaoValor)", systemImage: "plus.circle.fill")
                    }
                    campoNumerico("Quantidade a repor", texto: $reposicaoTexto, teclado: .numberPad)
                    campoNumerico("Stock mínimo de aviso", texto: $minimoTexto, teclado: .numberPad)
                    HStack {
                        Text("Desconto por toma")
                        Spacer()
                        Text(Medication.comprimidosTexto(comprimidos ?? 0))
                            .foregroundStyle(.secondary)
                    }
                }
            } header: {
                Text("Stock")
            } footer: {
                if controlarStock {
                    Text("O stock é em comprimidos. Cada toma marcada como Tomada desconta o valor de «Comprimidos por toma». Se desfizer a toma, os comprimidos voltam. Avisa quando restarem \(minimoValor) ou menos (por defeito 20).")
                }
            }

            if medication != nil {
                Section { Toggle("Ativo", isOn: $isActive) }
            }
        }
        .navigationTitle(medication == nil ? "Novo medicamento" : "Editar medicamento")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                if medication == nil { Button("Cancelar") { dismiss() } }
            }
            ToolbarItem(placement: .confirmationAction) {
                Button("Guardar", action: save).disabled(!canSave)
            }
            ToolbarItemGroup(placement: .keyboard) {
                Spacer()
                Button("Concluído") {
                    UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder),
                                                    to: nil, from: nil, for: nil)
                }
            }
        }
    }

    // MARK: - Helpers

    private func campoNumerico(_ titulo: String, texto: Binding<String>,
                               teclado: UIKeyboardType) -> some View {
        HStack {
            Text(titulo)
            Spacer()
            TextField("0", text: texto)
                .keyboardType(teclado)
                .multilineTextAlignment(.trailing)
                .frame(width: 90)
        }
    }

    private var canSave: Bool {
        !name.trimmingCharacters(in: .whitespaces).isEmpty
        && comprimidos != nil
        && (kind != .weekdays || !weekdays.isEmpty)
    }

    private var orderedWeekdays: [Int] {
        let first = Calendar.current.firstWeekday
        return (0..<7).map { (first - 1 + $0) % 7 + 1 }
    }

    private func binding(for weekday: Int) -> Binding<Bool> {
        Binding(get: { weekdays.contains(weekday) },
                set: { if $0 { weekdays.insert(weekday) } else { weekdays.remove(weekday) } })
    }

    private func zeroSeconds(_ date: Date) -> Date {
        let cal = Calendar.current
        return cal.date(from: cal.dateComponents([.year, .month, .day, .hour, .minute], from: date))!
    }

    private func save() {
        guard let dose = comprimidos else { return }
        if medication?.isActive == true { DoseRecorder.reconcileMissed(context: context) }

        let anchor: Date
        switch kind {
        case .everyXHours: anchor = zeroSeconds(startDate)
        case .everyXDays: anchor = Calendar.current.startOfDay(for: startDate)
        default: anchor = medication?.startDate ?? zeroSeconds(.now)
        }

        let med = medication ?? Medication(name: "")
        if medication == nil { context.insert(med) }

        med.name = name.trimmingCharacters(in: .whitespaces)
        med.generico = generico.trimmingCharacters(in: .whitespaces)
        med.comprimidosPorToma = dose
        med.dosage = med.doseTexto          // campo antigo mantido em sincronia
        med.controlarStock = controlarStock
        med.stockComprimidos = max(stockValor, 0)
        med.stockMinimoAlerta = max(minimoValor, 0)
        med.quantidadeReposicao = reposicaoValor
        med.migradoComprimidos = true
        med.notes = notes.trimmingCharacters(in: .whitespaces)
        med.kind = kind
        med.timesOfDay = Array(Set(times.map(\.minutes))).sorted()
        med.weekdays = weekdays.sorted()
        med.intervalHours = intervalHours
        med.intervalDays = intervalDays
        med.startDate = anchor
        if medication != nil, isActive, !med.isActive { med.lastReconciledAt = .now }
        med.isActive = isActive
        try? context.save()
        if !med.stockBaixo { NotificationManager.shared.clearStockAlert(for: med.id) }

        Task {
            if NotificationManager.shared.authorization == .notDetermined {
                await NotificationManager.shared.requestAuthorization()
            }
            await NotificationManager.shared.rescheduleAll()
        }
        dismiss()
    }
}

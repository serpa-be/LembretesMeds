import SwiftUI
import SwiftData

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
    @State private var dosage = ""
    @State private var notes = ""
    @State private var controlarStock = false
    @State private var stockAtual = 0
    @State private var stockMinimo = 20
    @State private var quantidadePorToma = 1
    @State private var quantidadeReposicao = 20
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
        _dosage = State(initialValue: m.dosage)
        _notes = State(initialValue: m.notes)
        _controlarStock = State(initialValue: m.controlarStock)
        _stockAtual = State(initialValue: m.stockAtual)
        _stockMinimo = State(initialValue: m.stockMinimoAlerta)
        _quantidadePorToma = State(initialValue: m.quantidadePorToma)
        _quantidadeReposicao = State(initialValue: m.quantidadeReposicao)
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

    var body: some View {
        Form {
            Section("Medicamento") {
                TextField("Nome (ex.: Brufen)", text: $name)
                TextField("Genérico (opcional, ex.: Ibuprofeno)", text: $generico)
                TextField("Dosagem (ex.: 500 mg)", text: $dosage)
                TextField("Notas (ex.: após as refeições)", text: $notes, axis: .vertical)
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
                    HStack {
                        Text("Stock atual")
                        Spacer()
                        TextField("0", value: $stockAtual, format: .number)
                            .keyboardType(.numberPad)
                            .multilineTextAlignment(.trailing)
                            .frame(width: 90)
                    }
                    Button {
                        stockAtual = min(max(stockAtual, 0) + max(quantidadeReposicao, 1), 99999)
                    } label: {
                        Label("Repor +\(max(quantidadeReposicao, 1))", systemImage: "plus.circle.fill")
                    }
                    HStack {
                        Text("Quantidade a repor")
                        Spacer()
                        TextField("20", value: $quantidadeReposicao, format: .number)
                            .keyboardType(.numberPad)
                            .multilineTextAlignment(.trailing)
                            .frame(width: 90)
                    }
                    Stepper("Ajustar reposição: \(quantidadeReposicao)", value: $quantidadeReposicao, in: 1...99999)
                    HStack {
                        Text("Stock mínimo de aviso")
                        Spacer()
                        TextField("20", value: $stockMinimo, format: .number)
                            .keyboardType(.numberPad)
                            .multilineTextAlignment(.trailing)
                            .frame(width: 90)
                    }
                    Stepper("Ajustar mínimo: \(stockMinimo)", value: $stockMinimo, in: 0...99999)
                    Stepper("Unidades por toma: \(quantidadePorToma)", value: $quantidadePorToma, in: 1...20)
                }
            } header: {
                Text("Stock")
            } footer: {
                if controlarStock {
                    Text("Avisa quando o stock for \(stockMinimo) ou menos (por defeito 20; pode usar qualquer valor). Cada toma marcada como Tomada desconta \(quantidadePorToma) do stock; se desfizer a toma, a unidade volta.")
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
        }
    }

    private var canSave: Bool {
        !name.trimmingCharacters(in: .whitespaces).isEmpty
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
        med.dosage = dosage.trimmingCharacters(in: .whitespaces)
        med.controlarStock = controlarStock
        med.stockAtual = max(stockAtual, 0)
        med.stockMinimoAlerta = min(max(stockMinimo, 0), 99999)
        med.quantidadePorToma = max(quantidadePorToma, 1)
        med.quantidadeReposicao = min(max(quantidadeReposicao, 1), 99999)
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

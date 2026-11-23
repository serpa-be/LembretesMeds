import SwiftUI
import SwiftData

struct MedicationListView: View {
    @Environment(\.modelContext) private var context
    @Query(sort: \Medication.name) private var meds: [Medication]
    @AppStorage("snoozeMinutes") private var snoozeMinutes = 10
    @State private var showingAdd = false
    @State private var toDelete: Medication?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(meds) { med in
                        MedicationRow(med: med)
                    }
                    .onDelete { offsets in toDelete = offsets.first.map { meds[$0] } }
                }
                Section("Definições") {
                    Picker("Tempo de soneca", selection: $snoozeMinutes) {
                        ForEach([5, 10, 15, 30], id: \.self) { Text("\($0) minutos").tag($0) }
                    }
                }
            }
            .overlay {
                if meds.isEmpty {
                    ContentUnavailableView("Sem medicamentos", systemImage: "pills",
                        description: Text("Toque em + para adicionar o primeiro."))
                }
            }
            .navigationTitle("Medicamentos")
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button("Adicionar", systemImage: "plus") { showingAdd = true }
                }
            }
            .sheet(isPresented: $showingAdd) {
                NavigationStack { MedicationFormView() }
            }
            .confirmationDialog(
                "Apagar \(toDelete?.name ?? "")?",
                isPresented: Binding(get: { toDelete != nil },
                                     set: { if !$0 { toDelete = nil } }),
                titleVisibility: .visible
            ) {
                Button("Apagar", role: .destructive) {
                    if let med = toDelete { delete(med) }
                    toDelete = nil
                }
            } message: {
                Text("O histórico de tomas é mantido.")
            }
            .onChange(of: snoozeMinutes) {
                NotificationManager.shared.registerCategories()
            }
        }
    }

    private func delete(_ med: Medication) {
        DoseRecorder.reconcileMissed(context: context)
        context.delete(med)
        try? context.save()
        Task { await NotificationManager.shared.rescheduleAll() }
    }
}

struct MedicationRow: View {
    @Environment(\.modelContext) private var context
    let med: Medication

    var body: some View {
        HStack {
            NavigationLink {
                MedicationFormView(medication: med)
            } label: {
                VStack(alignment: .leading, spacing: 2) {
                    Text(med.name).font(.headline)
                    if !med.dosage.isEmpty {
                        Text(med.dosage).font(.subheadline).foregroundStyle(.secondary)
                    }
                    Text(med.scheduleSummary).font(.caption).foregroundStyle(.secondary)
                }
                .opacity(med.isActive ? 1 : 0.5)
            }
            Toggle("Ativo", isOn: Binding(
                get: { med.isActive },
                set: { newValue in
                    if newValue { med.lastReconciledAt = .now }
                    else { DoseRecorder.reconcileMissed(context: context) }
                    med.isActive = newValue
                    try? context.save()
                    Task { await NotificationManager.shared.rescheduleAll() }
                }))
            .labelsHidden()
            .fixedSize()
        }
    }
}

import SwiftUI
import SwiftData
import UIKit

enum DoseState: Equatable {
    case pending, overdue, taken, snoozed(until: Date), skipped

    var icon: String {
        switch self {
        case .pending: "circle"
        case .overdue: "exclamationmark.circle.fill"
        case .taken: "checkmark.circle.fill"
        case .snoozed: "clock.fill"
        case .skipped: "slash.circle"
        }
    }
    var color: Color {
        switch self {
        case .pending: .blue
        case .overdue: .red
        case .taken: .green
        case .snoozed: .orange
        case .skipped: .gray
        }
    }
    var label: String {
        switch self {
        case .pending: "Pendente"
        case .overdue: "Atrasado"
        case .taken: "Tomado"
        case .snoozed(let until): "Adiado até \(until.formatted(date: .omitted, time: .shortened))"
        case .skipped: "Saltado"
        }
    }
}

struct DoseItem: Identifiable {
    let medication: Medication
    let scheduledDate: Date
    let log: DoseLog?

    var id: String { NotificationManager.slotKey(medication.id, scheduledDate) }

    func state(at now: Date) -> DoseState {
        if let log {
            switch log.status {
            case .taken: return .taken
            case .skipped: return .skipped
            case .snoozed:
                if let until = log.snoozedUntil, until > now { return .snoozed(until: until) }
            case .missed:
                return .overdue
            }
        }
        return now > scheduledDate.addingTimeInterval(AppConfig.grace) ? .overdue : .pending
    }
}

struct TodayView: View {
    @Environment(\.modelContext) private var context
    @Query(filter: #Predicate<Medication> { $0.isActive }, sort: \Medication.name)
    private var meds: [Medication]
    @Query private var logs: [DoseLog]
    private var notifications = NotificationManager.shared

    init() {
        let cutoff = Calendar.current.date(byAdding: .day, value: -2, to: .now)!
        _logs = Query(filter: #Predicate<DoseLog> { $0.scheduledDate >= cutoff })
    }

    var body: some View {
        NavigationStack {
            TimelineView(.periodic(from: .now, by: 30)) { timeline in
                let items = doseItems(now: timeline.date)
                let done = items.filter { $0.state(at: timeline.date) == .taken }.count

                List {
                    permissionBanner

                    Section {
                        ForEach(items) { item in
                            DoseRow(item: item, now: timeline.date,
                                    onTake: { take(item) }, onUndo: { undo(item) })
                                .swipeActions(edge: .leading, allowsFullSwipe: true) {
                                    Button("Tomado", systemImage: "checkmark") { take(item) }.tint(.green)
                                }
                                .swipeActions(edge: .trailing) {
                                    Button("Adiar", systemImage: "clock") { snooze(item) }.tint(.orange)
                                    Button("Saltar", systemImage: "forward") { skip(item) }.tint(.gray)
                                }
                        }
                    } header: {
                        if !items.isEmpty {
                            Text("\(done) de \(items.count) tomadas · \(Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide)))")
                        }
                    }
                }
                .overlay {
                    if items.isEmpty {
                        ContentUnavailableView("Sem tomas hoje", systemImage: "pills",
                            description: Text("Adicione um medicamento no separador Medicamentos."))
                    }
                }
            }
            .navigationTitle("Hoje")
            .task { await notifications.refreshAuthorization() }
        }
    }

    private func doseItems(now: Date) -> [DoseItem] {
        let cal = Calendar.current
        let start = cal.startOfDay(for: now)
        let end = cal.date(byAdding: .day, value: 1, to: start)!
        return meds.flatMap { med in
            med.occurrences(in: start..<end).map { date in
                DoseItem(medication: med, scheduledDate: date,
                         log: logs.first { $0.medicationID == med.id && $0.scheduledDate == date })
            }
        }
        .sorted { $0.scheduledDate < $1.scheduledDate }
    }

    private func take(_ item: DoseItem) {
        DoseRecorder.apply(.taken, to: item.medication, scheduledDate: item.scheduledDate, context: context)
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }

    private func snooze(_ item: DoseItem) {
        DoseRecorder.apply(.snoozed, to: item.medication, scheduledDate: item.scheduledDate,
                           snoozeMinutes: notifications.snoozeMinutes, context: context)
    }

    private func skip(_ item: DoseItem) {
        DoseRecorder.apply(.skipped, to: item.medication, scheduledDate: item.scheduledDate, context: context)
    }

    private func undo(_ item: DoseItem) {
        DoseRecorder.undo(medicationID: item.medication.id, scheduledDate: item.scheduledDate, context: context)
        Task { await NotificationManager.shared.rescheduleAll() }
    }

    private func openSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) {
            UIApplication.shared.open(url)
        }
    }

    @ViewBuilder private var permissionBanner: some View {
        switch notifications.authorization {
        case .notDetermined:
            Section {
                Button {
                    Task {
                        await NotificationManager.shared.requestAuthorization()
                        await NotificationManager.shared.rescheduleAll()
                    }
                } label: {
                    Label("Ativar lembretes", systemImage: "bell.badge")
                        .font(.headline)
                }
            } footer: {
                Text("Sem notificações a app não o consegue avisar.")
            }
        case .denied:
            Section {
                Button(action: openSettings) {
                    Label("Notificações desativadas. Abrir Definições", systemImage: "bell.slash")
                        .foregroundStyle(.red)
                }
            }
        default:
            if notifications.soundDisabled {
                Section {
                    Button(action: openSettings) {
                        Label("O som das notificações está desligado. Abrir Definições",
                              systemImage: "speaker.slash")
                            .foregroundStyle(.orange)
                    }
                }
            }
        }
    }
}

struct DoseRow: View {
    let item: DoseItem
    let now: Date
    let onTake: () -> Void
    let onUndo: () -> Void

    var body: some View {
        let state = item.state(at: now)
        HStack(spacing: 14) {
            Button {
                state == .taken ? onUndo() : onTake()
            } label: {
                Image(systemName: state.icon)
                    .font(.system(size: 32))
                    .foregroundStyle(state.color)
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(state == .taken ? "Desfazer toma" : "Marcar como tomado")

            VStack(alignment: .leading, spacing: 2) {
                Text(item.medication.name).font(.headline)
                if !item.medication.generico.isEmpty {
                    Text(item.medication.generico)
                        .font(.subheadline).italic().foregroundStyle(.secondary)
                }
                let detail = [item.medication.doseTexto, item.medication.notes]
                    .filter { !$0.isEmpty }.joined(separator: " · ")
                if !detail.isEmpty {
                    Text(detail).font(.subheadline).foregroundStyle(.secondary)
                }
                Text(statusText(state)).font(.caption.bold()).foregroundStyle(state.color)
                if item.medication.stockBaixo {
                    Label(item.medication.stockTexto, systemImage: "exclamationmark.triangle.fill")
                        .font(.caption.bold())
                        .foregroundStyle(item.medication.stockEsgotado ? .red : .orange)
                }
            }
            Spacer()
            Text(item.scheduledDate, format: .dateTime.hour().minute())
                .font(.title3.monospacedDigit().weight(.semibold))
        }
        .padding(.vertical, 4)
    }

    private func statusText(_ state: DoseState) -> String {
        if state == .taken, let t = item.log?.actionDate {
            return "Tomado às \(t.formatted(date: .omitted, time: .shortened))"
        }
        return state.label
    }
}

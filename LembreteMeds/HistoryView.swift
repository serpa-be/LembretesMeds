import SwiftUI
import SwiftData

struct HistoryView: View {
    @Query private var logs: [DoseLog]
    @State private var filter: Filter = .all

    enum Filter: String, CaseIterable, Identifiable {
        case all = "Todas", taken = "Tomadas", problems = "Falhadas"
        var id: String { rawValue }
    }

    init() {
        let cutoff = Calendar.current.date(byAdding: .day, value: -30, to: .now)!
        _logs = Query(filter: #Predicate<DoseLog> { $0.scheduledDate >= cutoff },
                      sort: [SortDescriptor(\.scheduledDate, order: .reverse)])
    }

    private var filtered: [DoseLog] {
        switch filter {
        case .all: logs
        case .taken: logs.filter { $0.status == .taken }
        case .problems: logs.filter { $0.status == .missed || $0.status == .skipped }
        }
    }

    private var grouped: [(day: Date, logs: [DoseLog])] {
        Dictionary(grouping: filtered) { Calendar.current.startOfDay(for: $0.scheduledDate) }
            .map { (day: $0.key, logs: $0.value.sorted { $0.scheduledDate < $1.scheduledDate }) }
            .sorted { $0.day > $1.day }
    }

    private var adherenceText: String? {
        let weekAgo = Calendar.current.date(byAdding: .day, value: -7, to: .now)!
        let recent = logs.filter { $0.scheduledDate >= weekAgo && $0.status != .snoozed }
        guard !recent.isEmpty else { return nil }
        let taken = recent.filter { $0.status == .taken }.count
        return "Últimos 7 dias: \(taken * 100 / recent.count) % tomadas (\(taken) de \(recent.count))"
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Picker("Filtro", selection: $filter) {
                        ForEach(Filter.allCases) { Text($0.rawValue).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(Color.clear)
                } footer: {
                    if let adherenceText { Text(adherenceText).font(.subheadline) }
                }

                ForEach(grouped, id: \.day) { group in
                    Section(group.day.formatted(.dateTime.weekday(.wide).day().month(.wide))) {
                        ForEach(group.logs) { LogRow(log: $0) }
                    }
                }
            }
            .overlay {
                if logs.isEmpty {
                    ContentUnavailableView("Sem histórico", systemImage: "clock.arrow.circlepath",
                        description: Text("As tomas aparecem aqui depois de acontecerem."))
                }
            }
            .navigationTitle("Histórico")
        }
    }
}

struct LogRow: View {
    let log: DoseLog

    private var icon: String {
        switch log.status {
        case .taken: "checkmark.circle.fill"
        case .missed: "xmark.circle.fill"
        case .skipped: "slash.circle"
        case .snoozed: "clock.fill"
        }
    }
    private var color: Color {
        switch log.status {
        case .taken: .green
        case .missed: .red
        case .skipped: .gray
        case .snoozed: .orange
        }
    }
    private var statusText: String {
        var text: String
        switch log.status {
        case .taken:
            text = "Tomado" + (log.actionDate.map { " às " + $0.formatted(date: .omitted, time: .shortened) } ?? "")
        case .missed: text = "Falhada"
        case .skipped: text = "Saltada"
        case .snoozed: text = "Adiada"
        }
        if log.snoozeCount > 0 { text += " · adiada \(log.snoozeCount)×" }
        return text
    }

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: icon).foregroundStyle(color).font(.title2)
            VStack(alignment: .leading, spacing: 2) {
                Text(log.medicationName).font(.headline)
                Text(statusText).font(.subheadline).foregroundStyle(color)
            }
            Spacer()
            Text(log.scheduledDate, format: .dateTime.hour().minute())
                .font(.body.monospacedDigit()).foregroundStyle(.secondary)
        }
    }
}

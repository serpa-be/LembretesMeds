import Foundation
import SwiftData

enum AppConfig {
    /// Depois deste tempo sem confirmação, a toma passa a "atrasada/falhada".
    static let graceMinutes = 30
    static var grace: TimeInterval { TimeInterval(graceMinutes * 60) }
}

enum ScheduleKind: String, CaseIterable, Identifiable {
    case daily, weekdays, everyXHours, everyXDays
    var id: String { rawValue }
    var title: String {
        switch self {
        case .daily: "Todos os dias"
        case .weekdays: "Dias da semana"
        case .everyXHours: "A cada X horas"
        case .everyXDays: "A cada X dias"
        }
    }
}

enum DoseStatus: String {
    case taken, snoozed, skipped, missed
}

@Model
final class Medication {
    @Attribute(.unique) var id: UUID
    var name: String
    var dosage: String
    var notes: String
    var isActive: Bool
    var createdAt: Date
    var kindRaw: String
    var timesOfDay: [Int]       // minutos desde a meia-noite (480 = 08:00)
    var weekdays: [Int]         // 1 = domingo ... 7 = sábado
    var intervalHours: Int
    var intervalDays: Int
    var startDate: Date
    var lastReconciledAt: Date

    // --- v1.1: campos novos. Valores por defeito NA DECLARAÇÃO => migração leve segura ---
    var generico: String = ""
    var controlarStock: Bool = false
    var stockAtual: Int = 0
    var stockMinimoAlerta: Int = 20
    var quantidadePorToma: Int = 1
    var quantidadeReposicao: Int = 20   // unidades somadas a cada clique em "Repor"

    // --- v1.2: dose e stock em comprimidos (decimais). Valores por defeito na declaração. ---
    // Os campos antigos `dosage` (texto), `stockAtual` e `quantidadePorToma` (inteiros) são
    // mantidos só por compatibilidade com os dados já gravados; a app passa a usar os novos.
    var comprimidosPorToma: Double = 1
    var stockComprimidos: Double = 0
    var migradoComprimidos: Bool = false

    var doseTexto: String { Self.comprimidosTexto(comprimidosPorToma) }
    var stockBaixo: Bool { controlarStock && stockComprimidos <= Double(stockMinimoAlerta) }
    var stockEsgotado: Bool { controlarStock && stockComprimidos <= 0 }
    var stockTexto: String {
        stockEsgotado ? "Sem stock" : "Stock baixo: \(Self.comprimidosTexto(stockComprimidos))"
    }

    // MARK: - Números

    static func arredondar(_ v: Double) -> Double { (v * 100).rounded() / 100 }

    static func formatarNumero(_ v: Double) -> String {
        v.formatted(.number.grouping(.never).precision(.fractionLength(0...2)))
    }

    static func comprimidosTexto(_ v: Double) -> String {
        abs(v - 1) < 0.0001 ? "1 comprimido" : "\(formatarNumero(v)) comprimidos"
    }

    /// Aceita "0,5" e "0.5".
    static func parseNumero(_ s: String) -> Double? {
        let t = s.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")
        guard !t.isEmpty, let v = Double(t), v.isFinite, v >= 0 else { return nil }
        return v
    }

    /// Migração única: converte stock e unidades por toma antigos (inteiros) para comprimidos.
    @MainActor
    static func migrarLegacy(in context: ModelContext) {
        let meds = (try? context.fetch(FetchDescriptor<Medication>())) ?? []
        var changed = false
        for med in meds where !med.migradoComprimidos {
            med.stockComprimidos = Double(max(med.stockAtual, 0))
            med.comprimidosPorToma = Double(max(med.quantidadePorToma, 1))
            med.migradoComprimidos = true
            changed = true
        }
        if changed { try? context.save() }
    }

    var kind: ScheduleKind {
        get { ScheduleKind(rawValue: kindRaw) ?? .daily }
        set { kindRaw = newValue.rawValue }
    }

    init(name: String, dosage: String = "", notes: String = "",
         kind: ScheduleKind = .daily, timesOfDay: [Int] = [8 * 60],
         weekdays: [Int] = [], intervalHours: Int = 8, intervalDays: Int = 2,
         startDate: Date = .now) {
        self.id = UUID()
        self.name = name
        self.dosage = dosage
        self.notes = notes
        self.isActive = true
        self.createdAt = .now
        self.kindRaw = kind.rawValue
        self.timesOfDay = timesOfDay
        self.weekdays = weekdays
        self.intervalHours = intervalHours
        self.intervalDays = intervalDays
        self.startDate = startDate
        self.lastReconciledAt = .now
        self.migradoComprimidos = true
    }

    // MARK: - Cálculo das tomas

    func occurrences(in range: Range<Date>, calendar: Calendar = .current) -> [Date] {
        var result: [Date] = []

        if kind == .everyXHours {
            let step = TimeInterval(max(intervalHours, 1) * 3600)
            var t = startDate
            if t < range.lowerBound {
                let skips = floor(range.lowerBound.timeIntervalSince(t) / step)
                t = t.addingTimeInterval(skips * step)
                if t < range.lowerBound { t = t.addingTimeInterval(step) }
            }
            while t < range.upperBound {
                result.append(t)
                t = t.addingTimeInterval(step)
            }
            return result
        }

        var day = calendar.startOfDay(for: range.lowerBound)
        while day < range.upperBound {
            if runs(on: day, calendar: calendar) {
                for m in timesOfDay {
                    if let d = calendar.date(bySettingHour: m / 60, minute: m % 60, second: 0, of: day),
                       d >= range.lowerBound, d < range.upperBound, d >= startDate {
                        result.append(d)
                    }
                }
            }
            guard let next = calendar.date(byAdding: .day, value: 1, to: day) else { break }
            day = next
        }
        return result.sorted()
    }

    private func runs(on day: Date, calendar: Calendar) -> Bool {
        switch kind {
        case .daily, .everyXHours:
            return true
        case .weekdays:
            return weekdays.contains(calendar.component(.weekday, from: day))
        case .everyXDays:
            let days = calendar.dateComponents([.day], from: calendar.startOfDay(for: startDate), to: day).day ?? 0
            return days >= 0 && days % max(intervalDays, 1) == 0
        }
    }

    var scheduleSummary: String {
        let times = timesOfDay.sorted().map { Self.formatMinutes($0) }.joined(separator: ", ")
        switch kind {
        case .daily:
            return "Todos os dias · \(times)"
        case .weekdays:
            let names = weekdays.sorted().map { Calendar.current.shortWeekdaySymbols[$0 - 1] }
            return "\(names.joined(separator: ", ")) · \(times)"
        case .everyXHours:
            return "A cada \(intervalHours) h desde as \(startDate.formatted(date: .omitted, time: .shortened))"
        case .everyXDays:
            return "A cada \(intervalDays) dias · \(times)"
        }
    }

    private static func formatMinutes(_ m: Int) -> String { String(format: "%02d:%02d", m / 60, m % 60) }
}

@Model
final class DoseLog {
    var medicationID: UUID
    var medicationName: String
    var dosage: String
    var scheduledDate: Date
    var statusRaw: String
    var actionDate: Date?
    var snoozedUntil: Date?
    var snoozeCount: Int
    var stockDeduzido: Int = 0   // v1.1 (legado, inteiros)
    var stockDeduzidoComprimidos: Double = 0   // v1.2: comprimidos descontados nesta toma

    var status: DoseStatus {
        get { DoseStatus(rawValue: statusRaw) ?? .missed }
        set { statusRaw = newValue.rawValue }
    }

    init(medicationID: UUID, medicationName: String, dosage: String,
         scheduledDate: Date, status: DoseStatus) {
        self.medicationID = medicationID
        self.medicationName = medicationName
        self.dosage = dosage
        self.scheduledDate = scheduledDate
        self.statusRaw = status.rawValue
        self.snoozeCount = 0
    }
}

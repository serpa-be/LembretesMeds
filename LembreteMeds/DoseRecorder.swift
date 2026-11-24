import Foundation
import SwiftData

@MainActor
enum DoseRecorder {

    static func log(for medicationID: UUID, at date: Date, in context: ModelContext) -> DoseLog? {
        var d = FetchDescriptor<DoseLog>(predicate: #Predicate {
            $0.medicationID == medicationID && $0.scheduledDate == date
        })
        d.fetchLimit = 1
        return try? context.fetch(d).first
    }

    static func medication(id: UUID, in context: ModelContext) -> Medication? {
        var d = FetchDescriptor<Medication>(predicate: #Predicate { $0.id == id })
        d.fetchLimit = 1
        return try? context.fetch(d).first
    }

    /// Desconta os comprimidos da toma (valor da dosagem). Devolve true se acabou de atingir o limite de aviso.
    private static func deductStock(for med: Medication, entry: DoseLog) -> Bool {
        guard med.controlarStock else {
            entry.stockDeduzido = 0
            entry.stockDeduzidoComprimidos = 0
            return false
        }
        let before = med.stockComprimidos
        let after = Medication.arredondar(max(before - max(med.comprimidosPorToma, 0), 0))
        entry.stockDeduzido = 0
        entry.stockDeduzidoComprimidos = Medication.arredondar(before - after)
        med.stockComprimidos = after
        let limit = Double(med.stockMinimoAlerta)
        let crossedLimit = before > limit && after <= limit
        let justRanOut = after <= 0 && before > 0
        return crossedLimit || justRanOut
    }

    private static func restoreStock(for med: Medication, entry: DoseLog) {
        // Compatível com tomas registadas na v1.1 (campo antigo, em unidades inteiras).
        let amount = entry.stockDeduzidoComprimidos > 0
            ? entry.stockDeduzidoComprimidos : Double(entry.stockDeduzido)
        guard med.controlarStock, amount > 0 else { return }
        med.stockComprimidos = Medication.arredondar(med.stockComprimidos + amount)
        entry.stockDeduzido = 0
        entry.stockDeduzidoComprimidos = 0
        if !med.stockBaixo { NotificationManager.shared.clearStockAlert(for: med.id) }
    }

    static func apply(_ status: DoseStatus, to med: Medication, scheduledDate: Date,
                      snoozeMinutes: Int = 10, context: ModelContext) {
        let entry: DoseLog
        let wasTaken: Bool
        if let existing = log(for: med.id, at: scheduledDate, in: context) {
            entry = existing
            wasTaken = existing.status == .taken
        } else {
            entry = DoseLog(medicationID: med.id, medicationName: med.name, dosage: med.doseTexto,
                            scheduledDate: scheduledDate, status: status)
            context.insert(entry)
            wasTaken = false
        }
        entry.status = status

        // Stock: só mexe quando a toma passa a "tomada" (ou deixa de ser), nunca duas vezes.
        var lowStockReached = false
        if status == .taken && !wasTaken {
            lowStockReached = deductStock(for: med, entry: entry)
        } else if status != .taken && wasTaken {
            restoreStock(for: med, entry: entry)
        }

        switch status {
        case .taken, .skipped:
            entry.actionDate = .now
            entry.snoozedUntil = nil
        case .snoozed:
            entry.snoozeCount += 1
            entry.snoozedUntil = Date().addingTimeInterval(Double(snoozeMinutes * 60))
        case .missed:
            break
        }
        try? context.save()

        let manager = NotificationManager.shared
        manager.clearNotifications(medicationID: med.id, scheduledDate: scheduledDate)
        if status == .snoozed {
            manager.scheduleSnooze(for: med, scheduledDate: scheduledDate, minutes: snoozeMinutes)
        }
        if lowStockReached { manager.notifyLowStock(for: med) }
    }

    static func undo(medicationID: UUID, scheduledDate: Date, context: ModelContext) {
        if let entry = log(for: medicationID, at: scheduledDate, in: context) {
            if entry.status == .taken, let med = medication(id: medicationID, in: context) {
                restoreStock(for: med, entry: entry)
            }
            context.delete(entry)
            try? context.save()
        }
    }

    static func reconcileMissed(context: ModelContext, now: Date = .now) {
        let cutoff = now.addingTimeInterval(-AppConfig.grace)
        let floorDate = now.addingTimeInterval(-60 * 24 * 3600)
        let meds = (try? context.fetch(FetchDescriptor<Medication>())) ?? []

        for med in meds where med.isActive {
            let from = max(med.lastReconciledAt, floorDate)
            guard from < cutoff else { continue }
            let medID = med.id
            let existing = (try? context.fetch(FetchDescriptor<DoseLog>(predicate: #Predicate {
                $0.medicationID == medID && $0.scheduledDate >= from
            }))) ?? []
            let known = Set(existing.map(\.scheduledDate))
            for date in med.occurrences(in: from..<cutoff) where !known.contains(date) {
                context.insert(DoseLog(medicationID: med.id, medicationName: med.name,
                                       dosage: med.doseTexto, scheduledDate: date, status: .missed))
            }
            med.lastReconciledAt = cutoff
        }

        let snoozedRaw = DoseStatus.snoozed.rawValue
        let snoozed = (try? context.fetch(FetchDescriptor<DoseLog>(predicate: #Predicate {
            $0.statusRaw == snoozedRaw
        }))) ?? []
        for entry in snoozed where (entry.snoozedUntil ?? entry.scheduledDate) <= cutoff {
            entry.status = .missed
        }
        try? context.save()
    }
}

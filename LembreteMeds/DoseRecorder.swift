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

    static func apply(_ status: DoseStatus, to med: Medication, scheduledDate: Date,
                      snoozeMinutes: Int = 10, context: ModelContext) {
        let entry: DoseLog
        if let existing = log(for: med.id, at: scheduledDate, in: context) {
            entry = existing
        } else {
            entry = DoseLog(medicationID: med.id, medicationName: med.name, dosage: med.dosage,
                            scheduledDate: scheduledDate, status: status)
            context.insert(entry)
        }
        entry.status = status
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
    }

    static func undo(medicationID: UUID, scheduledDate: Date, context: ModelContext) {
        if let entry = log(for: medicationID, at: scheduledDate, in: context) {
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
                                       dosage: med.dosage, scheduledDate: date, status: .missed))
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

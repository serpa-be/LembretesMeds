import Foundation
import SwiftData
import UserNotifications

@MainActor
@Observable
final class NotificationManager: NSObject, UNUserNotificationCenterDelegate {
    static let shared = NotificationManager()

    static let categoryID = "DOSE_REMINDER"
    static let takenAction = "ACTION_TAKEN"
    static let snoozeAction = "ACTION_SNOOZE"
    private let maxScheduled = 60   // o iOS aceita 64; sobram 4 para sonecas

    var authorization: UNAuthorizationStatus = .notDetermined
    var soundSetting: UNNotificationSetting = .notSupported
    @ObservationIgnored private var container: ModelContainer?
    @ObservationIgnored private let center = UNUserNotificationCenter.current()

    var isAuthorized: Bool {
        [.authorized, .provisional, .ephemeral].contains(authorization)
    }

    /// Notificações permitidas, mas com o som desligado nas Definições do iOS.
    var soundDisabled: Bool { isAuthorized && soundSetting == .disabled }

    var snoozeMinutes: Int {
        let v = UserDefaults.standard.integer(forKey: "snoozeMinutes")
        return v == 0 ? 10 : v
    }

    nonisolated static func slotKey(_ id: UUID, _ date: Date) -> String {
        "\(id.uuidString)-\(Int(date.timeIntervalSince1970))"
    }

    func configure(container: ModelContainer) {
        self.container = container
        center.delegate = self
        registerCategories()
    }

    func registerCategories() {
        let taken = UNNotificationAction(identifier: Self.takenAction, title: "Tomado", options: [])
        let snooze = UNNotificationAction(identifier: Self.snoozeAction,
                                          title: "Soneca (\(snoozeMinutes) min)", options: [])
        let category = UNNotificationCategory(identifier: Self.categoryID,
                                              actions: [taken, snooze],
                                              intentIdentifiers: [], options: [])
        center.setNotificationCategories([category])
    }

    func refreshAuthorization() async {
        let settings = await center.notificationSettings()
        authorization = settings.authorizationStatus
        soundSetting = settings.soundSetting
    }

    func requestAuthorization() async {
        _ = try? await center.requestAuthorization(options: [.alert, .sound, .badge])
        await refreshAuthorization()
    }

    /// Reconstrói a janela de notificações. Idempotente.
    func rescheduleAll() async {
        await refreshAuthorization()
        guard let context = container?.mainContext else { return }

        let pending = await center.pendingNotificationRequests()
        let meds = (try? context.fetch(FetchDescriptor<Medication>())) ?? []
        let active = meds.filter(\.isActive)
        let activeIDs = Set(active.map { $0.id.uuidString })

        let stale = pending.filter { req in
            req.identifier.hasPrefix("dose-") ||
            (req.identifier.hasPrefix("snooze-") &&
             !activeIDs.contains(req.content.userInfo["medicationID"] as? String ?? ""))
        }.map(\.identifier)
        center.removePendingNotificationRequests(withIdentifiers: stale)

        guard isAuthorized else { return }

        let now = Date()
        let horizon = Calendar.current.date(byAdding: .day, value: 30, to: now)!

        let futureLogs = (try? context.fetch(FetchDescriptor<DoseLog>(predicate: #Predicate {
            $0.scheduledDate >= now
        }))) ?? []
        let handled = Set(futureLogs
            .filter { $0.status == .taken || $0.status == .skipped }
            .map { Self.slotKey($0.medicationID, $0.scheduledDate) })

        var upcoming: [(med: Medication, date: Date)] = []
        for med in active {
            for date in med.occurrences(in: now..<horizon)
            where !handled.contains(Self.slotKey(med.id, date)) {
                upcoming.append((med, date))
            }
        }
        upcoming.sort { $0.date < $1.date }

        for item in upcoming.prefix(maxScheduled) {
            let comps = Calendar.current.dateComponents(
                [.year, .month, .day, .hour, .minute], from: item.date)
            let trigger = UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)
            let request = UNNotificationRequest(
                identifier: "dose-\(Self.slotKey(item.med.id, item.date))",
                content: makeContent(for: item.med, scheduledDate: item.date),
                trigger: trigger)
            try? await center.add(request)
        }
    }

    func scheduleSnooze(for med: Medication, scheduledDate: Date, minutes: Int) {
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: TimeInterval(minutes * 60), repeats: false)
        let request = UNNotificationRequest(
            identifier: "snooze-\(Self.slotKey(med.id, scheduledDate))",
            content: makeContent(for: med, scheduledDate: scheduledDate),
            trigger: trigger)
        center.add(request) { _ in }
    }

    // MARK: - Stock e teste

    func notifyLowStock(for med: Medication) {
        let c = UNMutableNotificationContent()
        c.title = med.stockEsgotado ? "\(med.name): sem stock" : "\(med.name) está a acabar"
        c.body = med.stockEsgotado
            ? "Já não restam comprimidos. Reponha o medicamento."
            : "Restam \(Medication.comprimidosTexto(med.stockComprimidos)). Está na altura de repor."
        c.sound = .default
        let request = UNNotificationRequest(
            identifier: "stock-\(med.id.uuidString)", content: c,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 2, repeats: false))
        center.add(request) { _ in }
    }

    func clearStockAlert(for medicationID: UUID) {
        let ids = ["stock-\(medicationID.uuidString)"]
        center.removePendingNotificationRequests(withIdentifiers: ids)
        center.removeDeliveredNotifications(withIdentifiers: ids)
    }

    /// Alerta de teste daqui a 5 segundos, para verificar o som.
    func scheduleTest() {
        let c = UNMutableNotificationContent()
        c.title = "Teste de alerta"
        c.body = "Se ouviu o som, os lembretes estão a funcionar."
        c.sound = .default
        let request = UNNotificationRequest(
            identifier: "test-alert", content: c,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false))
        center.add(request) { _ in }
    }

    func clearNotifications(medicationID: UUID, scheduledDate: Date) {
        let key = Self.slotKey(medicationID, scheduledDate)
        let ids = ["dose-\(key)", "snooze-\(key)"]
        center.removePendingNotificationRequests(withIdentifiers: ids)
        center.removeDeliveredNotifications(withIdentifiers: ids)
    }

    private func makeContent(for med: Medication, scheduledDate: Date) -> UNMutableNotificationContent {
        let c = UNMutableNotificationContent()
        c.title = "Hora de tomar \(med.name)"
        c.body = [med.doseTexto, med.notes].filter { !$0.isEmpty }.joined(separator: " · ")
        c.sound = .default
        c.categoryIdentifier = Self.categoryID
        c.interruptionLevel = .timeSensitive
        c.userInfo = ["medicationID": med.id.uuidString,
                      "scheduledDate": scheduledDate.timeIntervalSince1970]
        return c
    }

    func debugPrintPending() async {
        let pending = await center.pendingNotificationRequests()
        print("Pendentes: \(pending.count)")
        for r in pending.prefix(10) { print(" •", r.identifier) }
    }

    // MARK: - UNUserNotificationCenterDelegate

    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter,
                                            willPresent notification: UNNotification) async
        -> UNNotificationPresentationOptions {
        [.banner, .list, .sound]
    }

    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter,
                                            didReceive response: UNNotificationResponse) async {
        let info = response.notification.request.content.userInfo
        guard let idString = info["medicationID"] as? String,
              let medicationID = UUID(uuidString: idString),
              let timestamp = info["scheduledDate"] as? Double else { return }
        let action = response.actionIdentifier
        await handle(action: action, medicationID: medicationID,
                     scheduledDate: Date(timeIntervalSince1970: timestamp))
    }

    private func handle(action: String, medicationID: UUID, scheduledDate: Date) {
        guard let context = container?.mainContext else { return }
        var d = FetchDescriptor<Medication>(predicate: #Predicate { $0.id == medicationID })
        d.fetchLimit = 1
        guard let med = try? context.fetch(d).first else { return }

        switch action {
        case Self.takenAction:
            DoseRecorder.apply(.taken, to: med, scheduledDate: scheduledDate, context: context)
        case Self.snoozeAction:
            DoseRecorder.apply(.snoozed, to: med, scheduledDate: scheduledDate,
                               snoozeMinutes: snoozeMinutes, context: context)
        default:
            break
        }
    }
}

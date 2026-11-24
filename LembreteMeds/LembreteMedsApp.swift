import SwiftUI
import SwiftData

@main
struct LembreteMedsApp: App {
    let container: ModelContainer
    @Environment(\.scenePhase) private var scenePhase

    init() {
        do {
            container = try ModelContainer(for: Medication.self, DoseLog.self)
        } catch {
            fatalError("Não foi possível criar a base de dados: \(error)")
        }
        // Converte dados antigos (v1.0/v1.1) para comprimidos; corre só uma vez por medicamento.
        Medication.migrarLegacy(in: container.mainContext)
        NotificationManager.shared.configure(container: container)
    }

    var body: some Scene {
        WindowGroup { RootView() }
            .modelContainer(container)
            .onChange(of: scenePhase, initial: true) { _, phase in
                guard phase == .active else { return }
                Task { @MainActor in
                    DoseRecorder.reconcileMissed(context: container.mainContext)
                    await NotificationManager.shared.rescheduleAll()
                }
            }
    }
}

struct RootView: View {
    var body: some View {
        TabView {
            TodayView()
                .tabItem { Label("Hoje", systemImage: "checkmark.circle") }
            MedicationListView()
                .tabItem { Label("Medicamentos", systemImage: "pills") }
            HistoryView()
                .tabItem { Label("Histórico", systemImage: "clock.arrow.circlepath") }
        }
    }
}

import SwiftUI
import AppKit

@main
struct FlightDeskApp: App {
    @State private var store = FlightStore.shared

    init() {
        Task { @MainActor in
            FlightStore.shared.start()
            MailImporter.shared.start()
        }
    }

    var body: some Scene {
        WindowGroup("FlightDesk", id: "main") {
            ContentView()
                .environment(store)
                .frame(minWidth: 900, minHeight: 600)
        }
        .defaultSize(width: 1100, height: 760)

        MenuBarExtra {
            MenuBarView()
                .environment(store)
        } label: {
            MenuBarLabel()
                .environment(store)
        }
        .menuBarExtraStyle(.window)

        Settings {
            SettingsView()
                .environment(store)
        }
    }
}

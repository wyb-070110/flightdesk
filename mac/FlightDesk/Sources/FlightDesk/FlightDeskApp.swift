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
                .frame(minWidth: 940, minHeight: 620)
        }
        .windowStyle(.automatic)
        .windowToolbarStyle(.unified(showsTitle: false))
        .defaultSize(width: 1140, height: 780)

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

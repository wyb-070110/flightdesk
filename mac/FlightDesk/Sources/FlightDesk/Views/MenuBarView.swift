import AppKit
import SwiftUI

struct MenuBarView: View {
    @Environment(FlightStore.self) private var store
    @Environment(\.openWindow) private var openWindow

    private var topFlights: [WatchedFlight] {
        Array(store.upcoming.prefix(5))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("FlightDesk")
                    .font(.headline)
                if store.isUsingDemo {
                    DemoTag()
                }
                Spacer()
                if let last = store.lastRefresh {
                    Text(TimeFmt.relative(last))
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }

            if topFlights.isEmpty {
                VStack(spacing: 6) {
                    Image(systemName: "airplane")
                        .font(.title3)
                        .foregroundStyle(.secondary)
                    Text("暂无关注的航班")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 18)
            } else {
                VStack(spacing: 8) {
                    ForEach(topFlights) { watched in
                        compactFlightCard(watched.flight)
                    }
                }
            }

            Divider()

            HStack(spacing: 8) {
                Button("打开主窗口") {
                    openWindow(id: "main")
                    NSApp.activate(ignoringOtherApps: true)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.small)

                Button {
                    Task {
                        await store.refreshAll()
                    }
                } label: {
                    if store.isRefreshing {
                        ProgressView()
                            .controlSize(.small)
                    } else {
                        Text("刷新")
                    }
                }
                .controlSize(.small)
                .disabled(store.isRefreshing)

                Spacer()

                SettingsLink {
                    Text("设置…")
                }
                .controlSize(.small)

                Button("退出") {
                    NSApp.terminate(nil)
                }
                .controlSize(.small)
            }
        }
        .padding(12)
        .frame(width: 320)
    }

    private func compactFlightCard(_ flight: Flight) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            HStack(spacing: 6) {
                Text(flight.flightNo)
                    .font(.subheadline.weight(.bold).monospacedDigit())

                Text("\(flight.origin.displayName) → \(flight.destination.displayName)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)

                Spacer(minLength: 4)

                PhaseBadge(phase: flight.phase, compact: true)
            }

            HStack(spacing: 8) {
                Text("出发 \(TimeFmt.md(flight.departure.planned ?? flight.departure.best, flight.origin.timeZone)) \(TimeFmt.hm(flight.departure.best, flight.origin.timeZone, relativeTo: flight.departure.planned, flight.origin.timeZone))")
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.primary)

                if let gate = flight.boardingGate?.trimmingCharacters(in: .whitespacesAndNewlines), !gate.isEmpty {
                    Text("登机口 \(gate)")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(.blue)
                }

                Spacer(minLength: 4)

                DelayBadge(minutes: flight.departureDelayMinutes, compact: true)
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)
                .fill(.regularMaterial)
        )
        .overlay(
            RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.75)
        )
    }
}

struct MenuBarLabel: View {
    @Environment(FlightStore.self) private var store

    var body: some View {
        if let next = store.nextFlight {
            HStack(spacing: 4) {
                Image(systemName: "airplane")
                Text(labelText(for: next.flight))
                    .monospacedDigit()
            }
        } else {
            Image(systemName: "airplane")
        }
    }

    private func labelText(for flight: Flight) -> String {
        var parts: [String] = [flight.flightNo]
        if let gate = flight.boardingGate?.trimmingCharacters(in: .whitespacesAndNewlines), !gate.isEmpty {
            parts.append(gate)
        }
        let hm = TimeFmt.hm(flight.departure.best, flight.origin.timeZone)
        if hm != "--" {
            parts.append(hm)
        }
        return parts.joined(separator: " ")
    }
}

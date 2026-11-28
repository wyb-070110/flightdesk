import AppKit
import SwiftUI

struct SearchView: View {
    @Environment(FlightStore.self) private var store

    private enum Mode: String, CaseIterable, Identifiable {
        case byNumber = "按航班号"
        case byRoute = "按航线"
        var id: String { rawValue }
    }

    @State private var mode: Mode = .byNumber
    @State private var flightNumber: String = ""
    @State private var originCode: String = ""
    @State private var destinationCode: String = ""
    @State private var date: Date = Calendar.current.startOfDay(for: Date())

    @State private var results: [Flight] = []
    @State private var hasSearched: Bool = false
    @State private var isSearching: Bool = false
    @State private var errorMessage: String?

    private var canSearch: Bool {
        switch mode {
        case .byNumber:
            return !flightNumber.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        case .byRoute:
            return !originCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                && !destinationCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            headerBar
            searchCard

            if let errorMessage {
                HStack(spacing: 8) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .foregroundStyle(.red)
                    Text(errorMessage)
                        .font(.subheadline)
                        .foregroundStyle(.red)
                        .textSelection(.enabled)
                }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.red.opacity(0.08), in: RoundedRectangle(cornerRadius: MacRadius.inner, style: .continuous))
            }

            resultsArea
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private var headerBar: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text("查询航班")
                    .font(.title2.weight(.bold))
                Text("支持按航班号或起降机场三字码查询，并添加到关注列表")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            if store.isUsingDemo {
                DemoTag()
            }
        }
    }

    private var searchCard: some View {
        CardSurface {
            VStack(alignment: .leading, spacing: 14) {
                Picker("查询方式", selection: $mode) {
                    ForEach(Mode.allCases) { item in
                        Text(item.rawValue).tag(item)
                    }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .frame(maxWidth: 240)

                HStack(spacing: 10) {
                    if mode == .byNumber {
                        TextField("航班号，例如 MU5101", text: $flightNumber)
                            .textFieldStyle(.roundedBorder)
                            .onSubmit { triggerSearch() }
                    } else {
                        TextField("出发城市或机场，如 北京 / PEK", text: $originCode)
                            .textFieldStyle(.roundedBorder)
                            .onSubmit { triggerSearch() }

                        Button {
                            swap(&originCode, &destinationCode)
                        } label: {
                            Image(systemName: "arrow.left.arrow.right")
                        }
                        .buttonStyle(.borderless)
                        .help("交换出发与到达机场")

                        TextField("到达城市或机场，如 上海 / SHA", text: $destinationCode)
                            .textFieldStyle(.roundedBorder)
                            .onSubmit { triggerSearch() }
                    }

                }

                HStack(alignment: .center, spacing: 12) {
                    VStack(alignment: .leading, spacing: 1) {
                        Text("出发日期")
                            .font(.caption.weight(.semibold))
                        Text("当地时间")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    .frame(width: 56, alignment: .leading)

                    DepartureDatePicker(date: $date)

                    Spacer(minLength: 8)

                    Button {
                        triggerSearch()
                    } label: {
                        if isSearching {
                            ProgressView()
                                .controlSize(.small)
                                .frame(width: 48)
                        } else {
                            Text("查询")
                                .frame(minWidth: 48)
                        }
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(isSearching || !canSearch)
                }
            }
        }
    }

    @ViewBuilder
    private var resultsArea: some View {
        if isSearching && results.isEmpty {
            VStack(spacing: 10) {
                ProgressView()
                Text("正在查询航班…")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if !hasSearched {
            ContentUnavailableView(
                "输入航班号或航线开始查询",
                systemImage: "magnifyingglass",
                description: Text("例如输入 MU5101，或 北京 → 上海（填城市名查所有机场，填三字码只查该机场）")
            )
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if results.isEmpty {
            ContentUnavailableView(
                "未找到航班",
                systemImage: "airplane.circle",
                description: Text("请检查航班号、三字码或出发日期后重试")
            )
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            ScrollView {
                LazyVStack(spacing: 10) {
                    ForEach(results) { flight in
                        resultRow(flight)
                    }
                }
            }
        }
    }

    private func resultRow(_ flight: Flight) -> some View {
        let watched = store.isWatched(flight.id)

        return CardSurface {
            HStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 8) {
                        Text(flight.flightNo)
                            .font(.headline.monospacedDigit())

                        if let airline = flight.airline, !airline.isEmpty {
                            Text(airline)
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        }
                        AirlineBadge(flightNo: flight.flightNo)

                        PhaseBadge(phase: flight.phase, compact: true)
                        DelayBadge(minutes: flight.departureDelayMinutes, compact: true)
                    }

                    HStack(spacing: 8) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(TimeFmt.hm(flight.departure.best, flight.origin.timeZone,
                                            relativeTo: flight.departure.planned, flight.origin.timeZone))
                                .font(.title3.weight(.semibold).monospacedDigit())
                            Text("\(TimeFmt.dateLabel(flight.departure.planned ?? flight.departure.best, flight.origin.timeZone)) · \(flight.origin.displayName) \(flight.origin.code)\(terminalSuffix(flight.origin.terminal))")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }

                        Image(systemName: "arrow.right")
                            .font(.caption)
                            .foregroundStyle(.tertiary)
                            .padding(.horizontal, 4)

                        VStack(alignment: .leading, spacing: 2) {
                            Text(TimeFmt.hm(flight.arrival.best, flight.destination.timeZone,
                                            relativeTo: flight.departure.planned, flight.origin.timeZone))
                                .font(.title3.weight(.semibold).monospacedDigit())
                            Text("\(TimeFmt.dateLabel(flight.arrival.best, flight.destination.timeZone)) · \(flight.destination.displayName) \(flight.destination.code)\(terminalSuffix(flight.destination.terminal))")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }

                Spacer()

                if watched {
                    Button("已关注") {}
                        .disabled(true)
                        .buttonStyle(.bordered)
                } else {
                    Button("关注") {
                        store.watch(flight)
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
        }
    }

    private func terminalSuffix(_ terminal: String?) -> String {
        guard let t = terminal?.trimmingCharacters(in: .whitespacesAndNewlines), !t.isEmpty else {
            return ""
        }
        return " \(t)"
    }

    private func triggerSearch() {
        guard canSearch, !isSearching else { return }
        Task {
            await performSearch()
        }
    }

    private func performSearch() async {
        isSearching = true
        errorMessage = nil
        defer {
            isSearching = false
            hasSearched = true
        }

        do {
            switch mode {
            case .byNumber:
                let num = flightNumber.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
                results = try await store.searchByNumber(num, date: date)
            case .byRoute:
                let from = originCode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
                let to = destinationCode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
                results = try await store.searchByRoute(from: from, to: to, date: date)
            }
        } catch {
            results = []
            errorMessage = error.localizedDescription
        }
    }
}

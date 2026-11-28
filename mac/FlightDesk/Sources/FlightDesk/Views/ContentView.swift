import SwiftUI

struct ContentView: View {
    @Environment(FlightStore.self) private var store

    @State private var selectedFlightID: String?
    @State private var didAutoSelect = false

    var body: some View {
        NavigationSplitView {
            sidebarContent
                .navigationSplitViewColumnWidth(min: 280, ideal: 310, max: 380)
        } detail: {
            ZStack {
                MacAtmosphericBackdrop()
                if let flightID = selectedFlightID {
                    FlightDetailView(flightID: flightID)
                } else {
                    SearchView()
                }
            }
        }
        .navigationSplitViewStyle(.balanced)
        .onAppear { autoSelectIfNeeded() }
        .onChange(of: store.upcoming.map(\.id)) { _, _ in autoSelectIfNeeded() }
        .toolbar {
            ToolbarItem(placement: .automatic) {
                Button {
                    selectedFlightID = nil
                } label: {
                    Label("查航班", systemImage: "magnifyingglass")
                }
                .help("按航班号或航线查询新航班")
            }
            ToolbarItem(placement: .automatic) {
                Button {
                    Task {
                        await store.refreshAll()
                    }
                } label: {
                    if store.isRefreshing {
                        ProgressView()
                            .controlSize(.small)
                    } else {
                        Label("刷新全部", systemImage: "arrow.clockwise")
                    }
                }
                .disabled(store.isRefreshing)
                .help("刷新所有关注的航班")
            }
        }
    }

    private func autoSelectIfNeeded() {
        guard !didAutoSelect else { return }
        if selectedFlightID == nil, let first = store.upcoming.first {
            selectedFlightID = first.id
            didAutoSelect = true
        }
    }

    private var sidebarContent: some View {
        VStack(spacing: 0) {
            if store.isUsingDemo {
                HStack(alignment: .top, spacing: 6) {
                    Image(systemName: "info.circle.fill")
                        .foregroundStyle(.orange)
                        .font(.caption)
                        .padding(.top, 1)
                    Text("演示数据 · 在设置里连接云端后显示真实航班")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.orange.opacity(0.10), in: RoundedRectangle(cornerRadius: MacRadius.inner, style: .continuous))
                .padding(.horizontal, 12)
                .padding(.top, 8)
            }

            if !mail.pending.isEmpty {
                mailSection
                    .padding(.horizontal, 12)
                    .padding(.top, 10)
            }

            if store.upcoming.isEmpty {
                ContentUnavailableView(
                    "暂无关注航班",
                    systemImage: "airplane",
                    description: Text("点击顶部「查航班」搜索并关注行程")
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List(selection: $selectedFlightID) {
                    let list = store.upcoming
                    ForEach(Array(list.enumerated()), id: \.element.id) { index, watched in
                        if index > 0, let transfer = TransferDetector.between(list[index - 1].flight, watched.flight) {
                            HStack(spacing: 6) {
                                Image(systemName: "arrow.triangle.branch")
                                    .font(.caption2)
                                Text("\(transfer.airportLabel)中转 · \(transfer.durationText)")
                                    .font(.caption2.weight(.semibold).monospacedDigit())
                                    .lineLimit(1)
                                Spacer()
                                Text(transfer.urgency.label)
                                    .font(.caption2.weight(.bold))
                            }
                            .foregroundStyle(transfer.urgency.color)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(transfer.urgency.color.opacity(0.13), in: Capsule())
                            .listRowSeparator(.hidden)
                            .listRowInsets(EdgeInsets(top: 2, leading: 10, bottom: 2, trailing: 10))
                        }

                        sidebarRow(watched)
                            .tag(watched.id)
                            .listRowInsets(EdgeInsets(top: 5, leading: 10, bottom: 5, trailing: 10))
                            .contextMenu {
                                Button("刷新") {
                                    Task {
                                        await store.refresh(watched.id)
                                    }
                                }
                                Button("取消关注", role: .destructive) {
                                    if selectedFlightID == watched.id {
                                        selectedFlightID = nil
                                    }
                                    store.unwatch(watched.id)
                                }
                            }
                    }
                }
                .listStyle(.sidebar)
            }

            // 侧栏底部同步状态条
            HStack(spacing: 6) {
                Circle()
                    .fill(store.isCloud ? Color.green : Color.secondary)
                    .frame(width: 6, height: 6)
                Text(store.lastRefresh.map { "上次同步 \(TimeFmt.relative($0))" } ?? "等待同步")
                    .font(.caption2.monospacedDigit())
                    .foregroundStyle(.secondary)
                Spacer()
                if let status = store.cloudStatus {
                    Text("\(status.callsToday)/\(status.dailyCallLimit)")
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(.tertiary)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
        }
    }

    // MARK: 邮件里发现的航班（待确认）

    private var mail: MailImporter { MailImporter.shared }

    private var mailSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Image(systemName: "envelope.badge")
                    .foregroundStyle(Color.accentColor)
                Text("邮件里发现的航班")
                    .font(.caption.weight(.semibold))
                Text("\(mail.pending.count)")
                    .font(.caption2.weight(.semibold).monospacedDigit())
                    .padding(.horizontal, 6)
                    .padding(.vertical, 1)
                    .background(Color.accentColor.opacity(0.18), in: Capsule())
                Spacer()
            }
            ForEach(mail.pending) { f in
                mailRow(f)
            }
            if let err = mail.lastError {
                Text(err)
                    .font(.caption2)
                    .foregroundStyle(.red)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.accentColor.opacity(0.08), in: RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous))
    }

    private func mailRow(_ f: MailFlight) -> some View {
        let busy = mail.working.contains(f.id)
        let day = MailImporter.date(from: f.date)
        return VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 6) {
                Text(f.flightNo)
                    .font(.subheadline.weight(.semibold).monospacedDigit())
                Text(TimeFmt.dateLabel(day, .current))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.secondary)
                Spacer(minLength: 4)
                if let dep = f.dep, let arr = f.arr, !dep.isEmpty, !arr.isEmpty {
                    Text("\(dep)→\(arr)")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
            }
            if let subject = f.subject, !subject.isEmpty {
                Text(subject)
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
                    .lineLimit(1)
                    .help(subject)
            }
            HStack(spacing: 8) {
                Button("关注") { Task { await mail.accept(f) } }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.small)
                Button("忽略") { Task { await mail.ignore(f) } }
                    .buttonStyle(.borderless)
                    .controlSize(.small)
                if busy { ProgressView().controlSize(.mini) }
            }
            .disabled(busy)
        }
        .padding(8)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: MacRadius.inner, style: .continuous))
    }

    private func sidebarRow(_ watched: WatchedFlight) -> some View {
        let flight = watched.flight
        return VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Text(flight.flightNo)
                    .font(.headline.weight(.bold).monospacedDigit())
                CategoryBadge(category: flight.category, compact: true)
                Spacer(minLength: 4)
                PhaseBadge(phase: flight.phase, compact: true)
            }

            HStack(alignment: .firstTextBaseline, spacing: 5) {
                Text(flight.origin.code)
                    .font(.subheadline.weight(.bold).monospacedDigit())
                Text("→")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
                Text(flight.destination.code)
                    .font(.subheadline.weight(.bold).monospacedDigit())
                Text("\(flight.origin.displayName) · \(flight.destination.displayName)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }

            HStack(spacing: 6) {
                Text(TimeFmt.dateLabel(flight.departure.planned ?? flight.departure.best, flight.origin.timeZone))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.secondary)
                Text(TimeFmt.hm(flight.departure.best, flight.origin.timeZone))
                    .font(.caption.weight(.semibold).monospacedDigit())
                Text("→")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
                Text(TimeFmt.hm(flight.arrival.best, flight.destination.timeZone,
                                relativeTo: flight.departure.planned, flight.origin.timeZone))
                    .font(.caption.weight(.semibold).monospacedDigit())
                Spacer(minLength: 4)
                DelayBadge(minutes: flight.departureDelayMinutes, compact: true)
            }
        }
        .padding(.vertical, 4)
    }
}

import SwiftUI

struct ContentView: View {
    @Environment(FlightStore.self) private var store
    @Environment(\.colorScheme) private var colorScheme

    var onSelectionChange: ((String?) -> Void)? = nil

    @State private var selectedFlightID: String?
    @State private var didAutoSelect = false
    @State private var sidebarWidth: CGFloat = 312
    @State private var dragStartWidth: CGFloat?

    /// 将连续中转的航班归入同一行程组；组内 spacing = 0 让中转条紧贴上下行程卡，组间留白区分独立行程
    private struct JourneySegment: Identifiable {
        let watched: WatchedFlight
        let transferFromPrev: TransferInfo?
        var id: String { watched.id }
    }

    private struct JourneyGroup: Identifiable {
        let segments: [JourneySegment]
        var id: String { segments.first?.id ?? UUID().uuidString }
    }

    private var journeyGroups: [JourneyGroup] {
        let list = store.upcoming
        guard !list.isEmpty else { return [] }
        var groups: [[JourneySegment]] = []
        for (idx, w) in list.enumerated() {
            if idx > 0, let transfer = TransferDetector.between(list[idx - 1].flight, w.flight) {
                groups[groups.count - 1].append(JourneySegment(watched: w, transferFromPrev: transfer))
            } else {
                groups.append([JourneySegment(watched: w, transferFromPrev: nil)])
            }
        }
        return groups.map { JourneyGroup(segments: $0) }
    }

    var body: some View {
        HStack(spacing: 0) {
            sidebarContent
                .frame(width: sidebarWidth)
                .frame(maxHeight: .infinity)
                .background {
                    ZStack {
                        Color(nsColor: .windowBackgroundColor)
                        Rectangle().fill(.ultraThinMaterial)
                    }
                    .ignoresSafeArea()
                }

            sidebarResizeDivider

            Group {
                if let flightID = selectedFlightID {
                    FlightDetailView(flightID: flightID)
                } else {
                    SearchView()
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background { MacAtmosphericBackdrop() }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .onAppear { autoSelectIfNeeded() }
        .onChange(of: store.upcoming.map(\.id)) { _, _ in autoSelectIfNeeded() }
        .onChange(of: selectedFlightID) { _, newValue in onSelectionChange?(newValue) }
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button {
                    selectedFlightID = nil
                } label: {
                    Label("查航班", systemImage: "magnifyingglass")
                }
                .help("按航班号或航线查询新航班")
            }
            ToolbarItem(placement: .primaryAction) {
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

    private var sidebarResizeDivider: some View {
        ZStack {
            Rectangle()
                .fill(Color.primary.opacity(colorScheme == .dark ? 0.12 : 0.08))
                .frame(width: 1)
                .ignoresSafeArea()
        }
        .frame(width: 5)
        .frame(maxHeight: .infinity)
        .contentShape(Rectangle())
        .onHover { inside in
            if inside {
                NSCursor.resizeLeftRight.push()
            } else {
                NSCursor.pop()
            }
        }
        .gesture(
            DragGesture(minimumDistance: 1, coordinateSpace: .global)
                .onChanged { value in
                    let base = dragStartWidth ?? sidebarWidth
                    if dragStartWidth == nil { dragStartWidth = sidebarWidth }
                    sidebarWidth = min(380, max(280, base + value.translation.width))
                }
                .onEnded { _ in
                    dragStartWidth = nil
                }
        )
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
            // 阻断 ScrollView 自动吞并顶部 Toolbar ScrollPocket，确保视觉渲染坐标与点击命中坐标 1:1 严格对齐
            Color.clear.frame(height: 1)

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
                .background(Color.orange.opacity(0.10), in: RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous))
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
                ScrollView(.vertical, showsIndicators: true) {
                    VStack(spacing: 14) {
                        ForEach(journeyGroups) { group in
                            // 同一中转行程内 spacing = 0，使独立中转小条上下紧贴两张行程卡且比例恒定
                            VStack(spacing: 0) {
                                ForEach(group.segments) { seg in
                                    if let transfer = seg.transferFromPrev {
                                        TransferBridgeStrip(info: transfer)
                                    }
                                    sidebarCard(seg.watched, isSelected: selectedFlightID == seg.watched.id)
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .frame(maxWidth: .infinity)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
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
        .padding(10)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous))
    }

    private func sidebarCard(_ watched: WatchedFlight, isSelected: Bool) -> some View {
        let flight = watched.flight
        let shape = RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)

        return Button {
            selectedFlightID = watched.id
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    Text(flight.flightNo)
                        .font(.headline.weight(.bold).monospacedDigit())
                        .foregroundStyle(.primary)
                    AirlineBadge(flightNo: flight.flightNo, size: 15)
                    CategoryBadge(category: flight.category, compact: true)
                    Spacer(minLength: 4)
                    PhaseBadge(phase: flight.phase, compact: true)
                }

                HStack(alignment: .firstTextBaseline, spacing: 5) {
                    Text(flight.origin.code)
                        .font(.subheadline.weight(.bold).monospacedDigit())
                        .foregroundStyle(.primary)
                    Text("→")
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                    Text(flight.destination.code)
                        .font(.subheadline.weight(.bold).monospacedDigit())
                        .foregroundStyle(.primary)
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
                        .foregroundStyle(.primary)
                    Text("→")
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                    Text(TimeFmt.hm(flight.arrival.best, flight.destination.timeZone,
                                    relativeTo: flight.departure.planned, flight.origin.timeZone))
                        .font(.caption.weight(.semibold).monospacedDigit())
                        .foregroundStyle(.primary)
                    Spacer(minLength: 4)
                    DelayBadge(minutes: flight.departureDelayMinutes, compact: true)
                }
            }
            .padding(.horizontal, 13)
            .padding(.vertical, 11)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                if isSelected {
                    shape.fill(Color.accentColor.opacity(colorScheme == .dark ? 0.22 : 0.14))
                } else {
                    shape.fill(colorScheme == .dark ? Color.white.opacity(0.06) : Color.black.opacity(0.035))
                }
            }
            .overlay {
                shape.strokeBorder(
                    isSelected ? Color.accentColor.opacity(0.85) : Color.primary.opacity(0.08),
                    lineWidth: isSelected ? 1.5 : 0.75
                )
            }
        }
        .buttonStyle(SidebarCardButtonStyle(shape: shape))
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

private struct SidebarCardButtonStyle: ButtonStyle {
    let shape: RoundedRectangle

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .opacity(configuration.isPressed ? 0.82 : 1.0)
            .contentShape(shape)
    }
}

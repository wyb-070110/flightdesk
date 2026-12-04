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

            sidebarResizeDivider

            ZStack {
                if let flightID = selectedFlightID {
                    // 切换航班时右侧轻微上移淡入
                    FlightDetailView(flightID: flightID)
                        .id(flightID)
                        .transition(.asymmetric(
                            insertion: .opacity.combined(with: .offset(y: 10)),
                            removal: .opacity
                        ))
                } else {
                    SearchView()
                        .transition(.opacity)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .animation(.spring(response: 0.32, dampingFraction: 0.9), value: selectedFlightID)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background { MacAtmosphericBackdrop() }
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
                Text("待确认的航班")
                    .font(.caption.weight(.semibold))
                Text("· \(mail.pending.count)")
                    .font(.caption.weight(.semibold).monospacedDigit())
                    .foregroundStyle(Color.ticketMuted)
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
        .background(Color.ticketPaper, in: RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous))
        .shadow(color: .black.opacity(0.05), radius: 8, y: 3)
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
        .padding(.vertical, 6)
        .overlay(alignment: .top) { Rectangle().fill(Color.hairline).frame(height: 0.8) }
    }

    private func sidebarCard(_ watched: WatchedFlight, isSelected: Bool) -> some View {
        let flight = watched.flight
        let (statusLabel, statusValue) = stubStatus(flight)
        let depTz = flight.origin.timeZone, arrTz = flight.destination.timeZone

        return Button {
            selectedFlightID = watched.id
        } label: {
            Ticket(selected: isSelected, corner: 16, padding: 14) {
                VStack(alignment: .leading, spacing: 10) {
                    HStack(spacing: 6) {
                        AirlineBadge(flightNo: flight.flightNo, size: 15)
                        Text(flight.flightNo)
                            .font(.headline.weight(.bold).monospacedDigit())
                        if let airline = shortAirline(flight.airline) {
                            // 放不下就整段不显示（标志已经说明了航司），不出现半截字
                            ViewThatFits(in: .horizontal) {
                                Text(airline).font(.caption).foregroundStyle(Color.ticketMuted).lineLimit(1)
                                Color.clear.frame(width: 0, height: 0)
                            }
                        }
                        Spacer(minLength: 4)
                        PhaseBadge(phase: flight.phase, compact: true)
                    }
                    HStack(alignment: .top) {
                        endpoint(flight.origin.code, flight.origin.displayName,
                                 TimeFmt.hm(flight.departure.best, depTz), trailing: false)
                        VStack(spacing: 2) {
                            TicketTrack(progress: flight.progress(), color: flight.phase.toneColor == .ticketMuted ? .accentColor : flight.phase.toneColor)
                            if let d = flight.departure.best, let a = flight.arrival.best, a > d {
                                let mins = Int(a.timeIntervalSince(d) / 60)
                                Text("\(mins / 60)h\(mins % 60)m")
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(Color.ticketMuted)
                            }
                        }
                        .padding(.horizontal, 8)
                        .padding(.top, 9)
                        endpoint(flight.destination.code, flight.destination.displayName,
                                 TimeFmt.hm(flight.arrival.best, arrTz, relativeTo: flight.departure.planned, depTz), trailing: true)
                    }
                }
            } stub: {
                StubCell(label: "日期", value: TimeFmt.dateLabel(flight.departure.planned ?? flight.departure.best, depTz))
                StubCell(label: "登机口", value: flight.boardingGate.flatMap { $0.isEmpty ? nil : $0 } ?? "—")
                StubCell(label: statusLabel, value: statusValue, alignTrailing: true)
            }
        }
        .buttonStyle(SidebarCardButtonStyle())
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

    private func endpoint(_ code: String, _ city: String, _ time: String, trailing: Bool) -> some View {
        VStack(alignment: trailing ? .trailing : .leading, spacing: 1) {
            Text(code).font(.ticket(26))
            Text(city).font(.caption).foregroundStyle(Color.ticketMuted).lineLimit(1)
            Text(time).font(.ticket(17)).padding(.top, 4).contentTransition(.numericText())
        }
    }
}

/// 按下轻微缩小回弹；悬停时微微上浮
private struct SidebarCardButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        HoverLift(pressed: configuration.isPressed) { configuration.label }
    }
}

private struct HoverLift<Content: View>: View {
    let pressed: Bool
    @ViewBuilder let content: () -> Content
    @State private var hovering = false

    var body: some View {
        content()
            .scaleEffect(pressed ? 0.98 : (hovering ? 1.008 : 1))
            .offset(y: hovering && !pressed ? -1 : 0)
            .animation(.spring(response: 0.25, dampingFraction: 0.7), value: pressed)
            .animation(.easeOut(duration: 0.15), value: hovering)
            .onHover { hovering = $0 }
            .contentShape(Rectangle())
    }
}

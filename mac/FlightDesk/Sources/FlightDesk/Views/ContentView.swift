import SwiftUI

struct ContentView: View {
    @Environment(FlightStore.self) private var store

    @State private var selectedFlightID: String?

    var body: some View {
        NavigationSplitView {
            sidebarContent
                .navigationSplitViewColumnWidth(min: 250, ideal: 280, max: 360)
        } detail: {
            if let flightID = selectedFlightID {
                FlightDetailView(flightID: flightID)
            } else {
                SearchView()
            }
        }
        .toolbar {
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

    private var sidebarContent: some View {
        VStack(spacing: 0) {
            if store.isUsingDemo {
                HStack(alignment: .top, spacing: 6) {
                    Image(systemName: "info.circle.fill")
                        .foregroundStyle(.orange)
                        .font(.caption)
                        .padding(.top, 1)
                    Text("演示数据 · 在设置里填入飞常准 API key 后显示真实航班")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.orange.opacity(0.1))

                Divider()
            }

            Button {
                selectedFlightID = nil
            } label: {
                HStack {
                    Text("＋ 查航班")
                        .font(.subheadline.weight(.semibold))
                    Spacer()
                }
                .padding(.vertical, 4)
            }
            .buttonStyle(.borderedProminent)
            .padding(12)

            Divider()

            if !mail.pending.isEmpty {
                mailSection
                Divider()
            }

            if store.upcoming.isEmpty {
                ContentUnavailableView(
                    "暂无关注航班",
                    systemImage: "airplane",
                    description: Text("点击上方「＋ 查航班」搜索并关注航班")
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
                                Text("\(transfer.titleText) · \(transfer.airportLabel) \(transfer.durationText)")
                                    .font(.caption2.weight(.medium))
                                    .lineLimit(1)
                                Spacer()
                                Text(transfer.urgency.label)
                                    .font(.caption2.weight(.semibold))
                            }
                            .foregroundStyle(transfer.urgency.color)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(transfer.urgency.color.opacity(0.12), in: RoundedRectangle(cornerRadius: 8))
                            .listRowSeparator(.hidden)
                        }
                        sidebarRow(watched)
                            .tag(watched.id)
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
        .background(Color.accentColor.opacity(0.06))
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
        .background(Color(nsColor: .controlBackgroundColor).opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    private func sidebarRow(_ watched: WatchedFlight) -> some View {
        let flight = watched.flight
        return VStack(alignment: .leading, spacing: 5) {
            HStack(spacing: 6) {
                Text(flight.flightNo)
                    .font(.headline.monospacedDigit())

                Spacer(minLength: 4)

                PhaseBadge(phase: flight.phase, compact: true)
            }

            HStack(spacing: 4) {
                Text("\(flight.origin.displayName) → \(flight.destination.displayName)")
                    .font(.subheadline)
                    .foregroundStyle(.primary)
                    .lineLimit(1)

                Spacer(minLength: 4)

                Text("\(TimeFmt.md(flight.departure.planned ?? flight.departure.best, flight.origin.timeZone)) \(TimeFmt.hm(flight.departure.best, flight.origin.timeZone, relativeTo: flight.departure.planned, flight.origin.timeZone))")
                    .font(.subheadline.weight(.medium).monospacedDigit())
                    .foregroundStyle(.secondary)
            }

            if let delay = flight.departureDelayMinutes, delay > 0 {
                DelayBadge(minutes: delay, compact: true)
            }
        }
        .padding(.vertical, 4)
    }
}

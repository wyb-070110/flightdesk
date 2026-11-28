import AppKit
import SwiftUI

struct FlightDetailView: View {
    let flightID: String

    @Environment(FlightStore.self) private var store

    @State private var isRefreshingOne = false
    @State private var weatherByAirport: [String: [WeatherDay]] = [:]
    @State private var isLoadingWeather = false
    @State private var weatherError: String?
    @State private var showRawData = false

    private var watched: WatchedFlight? {
        store.watched.first { $0.id == flightID }
    }

    var body: some View {
        Group {
            if let w = watched {
                ScrollView(.vertical, showsIndicators: true) {
                    VStack(alignment: .leading, spacing: 16) {
                        headerSection(w.flight)
                        routeCard(w.flight)
                        infoGrid(w.flight)
                        extraSection(w.flight)
                        previousFlightCard(w.flight.previous)
                        FlightMapView(flight: w.flight, track: w.track)
                            .frame(height: 320)
                        weatherCard(w.flight)
                        footerSection(w)
                    }
                    .padding(20)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ContentUnavailableView(
                    "航班已移除",
                    systemImage: "airplane.circle",
                    description: Text("该航班已从关注列表中移除，请从左侧选择其他航班或重新查询。")
                )
            }
        }
        .onChange(of: flightID) { _, _ in
            showRawData = false
        }
        // 每次打开 / 切换航班自动查起降两地天气（FlightStore 有 3 小时缓存）
        .task(id: flightID) {
            weatherByAirport = [:]
            weatherError = nil
            if let f = watched?.flight { await loadWeather(for: f) }
        }
    }

    // MARK: - 头部

    private func headerSection(_ flight: Flight) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if flight.isDemo {
                DemoTag()
            }

            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text(flight.flightNo)
                    .font(.system(size: 34, weight: .bold, design: .rounded))
                    .monospacedDigit()

                CategoryBadge(category: flight.category)
                PhaseBadge(phase: flight.phase)

                DelayBadge(minutes: displayDelayMinutes(for: flight))

                Spacer()

                Text(flight.date)
                    .font(.subheadline.weight(.medium).monospacedDigit())
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(.ultraThinMaterial, in: Capsule())
            }

            HStack(spacing: 8) {
                if let airline = nonEmpty(flight.airline) {
                    Text(airline)
                }
                AirlineBadge(flightNo: flight.flightNo, showAllianceName: true, size: 18)
                if nonEmpty(flight.airline) != nil, let aircraft = nonEmpty(flight.aircraftType) {
                    Text("·")
                        .foregroundStyle(.tertiary)
                    Text(aircraft)
                } else if let aircraft = nonEmpty(flight.aircraftType) {
                    Text(aircraft)
                }
                if let status = nonEmpty(flight.statusText), status != flight.phase.label {
                    Text("·")
                        .foregroundStyle(.tertiary)
                    Text(status)
                }
            }
            .font(.subheadline)
            .foregroundStyle(.secondary)
        }
    }

    private func displayDelayMinutes(for flight: Flight) -> Int? {
        if flight.phase == .arrived {
            return flight.arrivalDelayMinutes ?? flight.departureDelayMinutes
        }
        return flight.departureDelayMinutes ?? flight.arrivalDelayMinutes
    }

    // MARK: - 航程卡

    private func routeCard(_ flight: Flight) -> some View {
        CardSurface {
            VStack(spacing: 16) {
                HStack(alignment: .top, spacing: 16) {
                    airportColumn(flight.origin, alignment: .leading)

                    progressColumn(flight)
                        .frame(maxWidth: .infinity)
                        .padding(.top, 14)

                    airportColumn(flight.destination, alignment: .trailing)
                }

                Divider()

                HStack(alignment: .top, spacing: 24) {
                    timesBlock(
                        title: "出发 · \(TimeFmt.dateLabel(flight.departure.planned ?? flight.departure.best, flight.origin.timeZone))（当地）",
                        times: flight.departure,
                        timeZone: flight.origin.timeZone,
                        base: flight.departure.planned,
                        baseTz: flight.origin.timeZone,
                        alignment: .leading
                    )

                    Spacer(minLength: 16)

                    timesBlock(
                        title: "到达 · \(TimeFmt.dateLabel(flight.arrival.planned ?? flight.arrival.best, flight.destination.timeZone))（当地）",
                        times: flight.arrival,
                        timeZone: flight.destination.timeZone,
                        base: flight.departure.planned,
                        baseTz: flight.origin.timeZone,
                        alignment: .trailing
                    )
                }
            }
        }
    }

    private func airportColumn(_ airport: AirportRef, alignment: HorizontalAlignment) -> some View {
        VStack(alignment: alignment, spacing: 4) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(airport.code)
                    .font(.system(size: 26, weight: .bold, design: .rounded))
                if let terminal = nonEmpty(airport.terminal) {
                    Text(terminal)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(Color.secondary.opacity(0.12), in: Capsule())
                }
            }

            Text(airport.displayName)
                .font(.headline)

            if let name = nonEmpty(airport.name), name != airport.displayName {
                Text(name)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        }
        .frame(minWidth: 110, alignment: alignment == .leading ? .leading : .trailing)
    }

    private func progressColumn(_ flight: Flight) -> some View {
        let progress = flight.progress()
        return VStack(spacing: 8) {
            GeometryReader { geo in
                let width = max(geo.size.width, 1)
                let clamped = min(1, max(0, progress))
                let iconX = clamped * width

                ZStack(alignment: .leading) {
                    Capsule()
                        .fill(Color.secondary.opacity(0.2))
                        .frame(height: 4)

                    Capsule()
                        .fill(Color.accentColor)
                        .frame(width: max(0, iconX), height: 4)

                    Image(systemName: "airplane")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(Color.accentColor)
                        .background(
                            Circle()
                                .fill(Color(nsColor: .controlBackgroundColor))
                                .frame(width: 22, height: 22)
                        )
                        .position(x: min(max(10, iconX), max(10, width - 10)), y: geo.size.height / 2)
                }
            }
            .frame(height: 22)

            Text(progressLabel(progress, phase: flight.phase))
                .font(.caption2)
                .foregroundStyle(.secondary)
        }
    }

    private func progressLabel(_ progress: Double, phase: FlightPhase) -> String {
        switch phase {
        case .arrived:
            return "已抵达"
        case .cancelled:
            return "已取消"
        default:
            if progress <= 0 {
                return "未起飞"
            }
            return "飞行进度 \(Int((progress * 100).rounded()))%"
        }
    }

    private func timesBlock(
        title: String,
        times: FlightTimes,
        timeZone: TimeZone,
        base: Date?,
        baseTz: TimeZone,
        alignment: HorizontalAlignment
    ) -> some View {
        let bestKind: TimeKind = {
            if times.actual != nil { return .actual }
            if times.estimated != nil { return .estimated }
            return .planned
        }()

        return VStack(alignment: alignment, spacing: 6) {
            Text(title)
                .font(.caption.weight(.medium))
                .foregroundStyle(.secondary)

            timeRow(label: "计划", value: TimeFmt.hm(times.planned, timeZone, relativeTo: base, baseTz), isPrimary: bestKind == .planned)
            timeRow(label: "预计", value: TimeFmt.hm(times.estimated, timeZone, relativeTo: base, baseTz), isPrimary: bestKind == .estimated)
            timeRow(label: "实际", value: TimeFmt.hm(times.actual, timeZone, relativeTo: base, baseTz), isPrimary: bestKind == .actual)
        }
        .frame(minWidth: 130, alignment: alignment == .leading ? .leading : .trailing)
    }

    private enum TimeKind {
        case planned, estimated, actual
    }

    private func timeRow(label: String, value: String, isPrimary: Bool) -> some View {
        HStack(spacing: 8) {
            Text(label)
                .font(.caption)
                .foregroundStyle(.secondary)
            Text(value)
                .font(isPrimary ? .body.weight(.bold).monospacedDigit() : .subheadline.monospacedDigit())
                .foregroundStyle(isPrimary ? .primary : .secondary)
        }
    }

    // MARK: - 信息网格

    private func infoGrid(_ flight: Flight) -> some View {
        let shareText: String? = flight.shareCodes.isEmpty ? nil : flight.shareCodes.joined(separator: ", ")
        let items: [(String, String?)] = [
            ("值机柜台", flight.checkInCounters),
            ("登机口", flight.boardingGate),
            ("行李转盘", flight.baggageClaim),
            ("出发航站楼", flight.origin.terminal),
            ("到达航站楼", flight.destination.terminal),
            ("机号", flight.registration),
            ("准点率", flight.onTimeRate),
            ("共享航班", shareText)
        ]

        let columns = [
            GridItem(.adaptive(minimum: 130), spacing: 10)
        ]

        return LazyVGrid(columns: columns, spacing: 10) {
            ForEach(items, id: \.0) { title, rawValue in
                let value = nonEmpty(rawValue)
                VStack(alignment: .leading, spacing: 4) {
                    Text(title)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(value ?? "待公布")
                        .font(.subheadline.weight(value == nil ? .regular : .semibold))
                        .foregroundStyle(value == nil ? .tertiary : .primary)
                        .lineLimit(2)
                        .textSelection(.enabled)
                }
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(
                    .regularMaterial,
                    in: RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)
                        .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.75)
                )
            }
        }
    }

    // MARK: - 更多信息（飞常准附加字段，只显示有数据的项）

    @ViewBuilder
    private func extraSection(_ flight: Flight) -> some View {
        if let e = flight.extra {
            let dz = flight.origin.timeZone, az = flight.destination.timeZone
            let t: (Date?, TimeZone) -> String? = { d, tz in d.map { TimeFmt.hm($0, tz) } }
            let groups: [(String, String, [(String, String?)])] = [
                ("时间节点", "clock", [
                    ("值机截止", t(e.checkInClose, dz)),
                    ("开始登机", t(e.boardingStart, dz)),
                    ("登机结束", t(e.boardingEnd, dz)),
                    ("撤轮挡", t(e.gateOut, dz)),
                    ("上轮挡", t(e.gateIn, az)),
                    ("预计出站", t(e.exitTime, az)),
                ]),
                ("机场与登机", "figure.walk", [
                    ("头等/公务值机", e.premiumCheckIn),
                    ("建议入口", e.entrance),
                    ("出发机位", [e.departureStand, e.departureBridge].compactMap { $0 }.joined(separator: " · ").nilIfEmpty),
                    ("到达机位", [e.arrivalStand, e.arrivalBridge].compactMap { $0 }.joined(separator: " · ").nilIfEmpty),
                    ("经停", e.stopover),
                ]),
                ("飞机与航线", "airplane", [
                    ("机型", e.aircraftName),
                    ("机龄", e.aircraftAgeYears.map { $0 < 1 ? "不到 1 年" : String(format: "%.0f 年", $0) }),
                    ("距离", e.distanceKm.map { "\(Int($0)) 公里" }),
                    ("飞行时长", e.durationMinutes.map { m in let m = Int(m); return m >= 60 ? "\(m / 60) 小时 \(m % 60) 分" : "\(m) 分钟" }),
                ]),
                ("今日天气", "cloud.sun", [
                    ("出发地", e.departureWeather?.text),
                    ("目的地", e.arrivalWeather?.text),
                ]),
                ("电话", "phone", [
                    ("航司客服", e.airlinePhone),
                    ("出发机场", e.departureAirportPhone),
                    ("到达机场", e.arrivalAirportPhone),
                ]),
            ]
            VStack(alignment: .leading, spacing: 14) {
                if let reason = nonEmpty(e.delayReason) {
                    Label("延误原因：\(reason)", systemImage: "exclamationmark.triangle.fill")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.orange)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color.orange.opacity(0.12), in: RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous))
                }
                ForEach(groups, id: \.0) { title, icon, items in
                    let shown = items.filter { nonEmpty($0.1) != nil }
                    if !shown.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            Label(title, systemImage: icon)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.secondary)
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 130), spacing: 10)], spacing: 10) {
                                ForEach(shown, id: \.0) { label, value in
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(label).font(.caption).foregroundStyle(.secondary)
                                        Text(value ?? "")
                                            .font(.subheadline.weight(.semibold).monospacedDigit())
                                            .lineLimit(2)
                                            .textSelection(.enabled)
                                    }
                                    .padding(14)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .background(
                                        .regularMaterial,
                                        in: RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)
                                    )
                                    .overlay(
                                        RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)
                                            .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.75)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // MARK: - 前序航班卡

    private func previousFlightCard(_ previous: PreviousFlight?) -> some View {
        CardSurface {
            VStack(alignment: .leading, spacing: 10) {
                Label("前序航班", systemImage: "arrow.uturn.backward.circle")
                    .font(.headline)

                if let prev = previous {
                    HStack(alignment: .center, spacing: 12) {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 8) {
                                Text(prev.flightNo)
                                    .font(.title3.weight(.bold).monospacedDigit())
                                PhaseBadge(phase: prev.phase, compact: true)
                            }
                            Text("\(prev.origin.displayName) (\(prev.origin.code)) → \(prev.destination.displayName) (\(prev.destination.code))")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        }

                        Spacer()

                        VStack(alignment: .trailing, spacing: 2) {
                            Text(prev.arrival.actual != nil ? "实际到达" : "预计到达")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            Text(TimeFmt.hm(prev.arrival.best, prev.destination.timeZone))
                                .font(.title3.weight(.semibold).monospacedDigit())
                        }
                    }
                } else {
                    Text("暂无前序航班信息")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
            }
        }
    }

    // MARK: - 起降两地天气（出行当日 + 次日）

    private func weatherCard(_ flight: Flight) -> some View {
        let depDay = flight.departure.planned ?? flight.departure.best ?? Date()
        let arrDay = flight.arrival.planned ?? flight.arrival.best ?? Date()
        let depDays = weatherByAirport[flight.origin.code]
        let arrDays = weatherByAirport[flight.destination.code]
        let depInRange = depDays.flatMap { Self.forecast(for: depDay, tz: flight.origin.timeZone, in: $0) } != nil
        let arrInRange = arrDays.flatMap { Self.forecast(for: arrDay, tz: flight.destination.timeZone, in: $0) } != nil
        let isFallbackToday = (depDays != nil && !depInRange) || (arrDays != nil && !arrInRange)

        return CardSurface {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Label("天气", systemImage: "cloud.sun")
                        .font(.headline)
                    Text(isFallbackToday ? "距出行较远 · 暂显示当地今日天气" : "出行当日与次日 · 当地日期")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Spacer()
                    if isLoadingWeather {
                        ProgressView().controlSize(.small)
                    }
                }

                if let weatherError {
                    Text(weatherError)
                        .font(.caption)
                        .foregroundStyle(.red)
                }

                HStack(alignment: .top, spacing: 14) {
                    weatherColumn(title: "出发", airport: flight.origin, day: depDay)
                    Divider()
                    weatherColumn(title: "到达", airport: flight.destination, day: arrDay)
                }
            }
        }
    }

    private func weatherColumn(title: String, airport: AirportRef, day: Date?) -> some View {
        let tz = airport.timeZone
        let travelDay = day ?? Date()
        let nextDay = travelDay.addingTimeInterval(86400)
        let days = weatherByAirport[airport.code]
        let hasTravelForecast = days.flatMap { Self.forecast(for: travelDay, tz: tz, in: $0) } != nil

        return VStack(alignment: .leading, spacing: 8) {
            Text("\(title) · \(airport.displayName) \(airport.code)")
                .font(.subheadline.weight(.semibold))
            HStack(spacing: 8) {
                if hasTravelForecast || days == nil || days?.isEmpty == true {
                    weatherTile(label: "当日", date: travelDay, tz: tz, days: days)
                    weatherTile(label: "次日", date: nextDay, tz: tz, days: days)
                } else if let days {
                    // 出行日超出预报范围时，自动回退显示当地今日与明日天气
                    weatherFallbackTile(label: "今日", day: days.first)
                    if days.count > 1 {
                        weatherFallbackTile(label: "明日", day: days[1])
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func weatherFallbackTile(label: String, day: WeatherDay?) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(day.map { "\(label) \($0.date.suffix(5))" } ?? label)
                .font(.caption.monospacedDigit())
                .foregroundStyle(.secondary)
            if let day {
                Text(day.summary)
                    .font(.subheadline.weight(.medium))
                    .lineLimit(1)
                Text(temperatureRange(day))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.secondary)
            } else {
                Text("--")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, minHeight: 72, alignment: .topLeading)
        .background(RoundedRectangle(cornerRadius: MacRadius.inner, style: .continuous).fill(Color.secondary.opacity(0.08)))
    }

    private func weatherTile(label: String, date: Date, tz: TimeZone, days: [WeatherDay]?) -> some View {
        let match = days.flatMap { Self.forecast(for: date, tz: tz, in: $0) }
        return VStack(alignment: .leading, spacing: 4) {
            Text("\(label) \(TimeFmt.dateLabel(date, tz))")
                .font(.caption.monospacedDigit())
                .foregroundStyle(.secondary)
            if let match {
                Text(match.summary)
                    .font(.subheadline.weight(.medium))
                    .lineLimit(1)
                Text(temperatureRange(match))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.secondary)
            } else if days == nil {
                Text(isLoadingWeather ? "查询中…" : "--")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            } else {
                Text("超出预报范围")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                Text("只能查今天起 3 天")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, minHeight: 72, alignment: .topLeading)
        .background(RoundedRectangle(cornerRadius: MacRadius.inner, style: .continuous).fill(Color.secondary.opacity(0.08)))
    }

    /// 在预报里找某个当地日期：先按日期字符串匹配，匹配不上再按"今天起第几天"取
    static func forecast(for date: Date, tz: TimeZone, in days: [WeatherDay]) -> WeatherDay? {
        let key = FlightStore.dayString(date, tz)
        let digits = key.filter(\.isNumber)
        if let hit = days.first(where: { $0.date.hasPrefix(key) || $0.date.filter(\.isNumber).hasPrefix(digits) }) {
            return hit
        }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = tz
        let offset = cal.dateComponents([.day], from: cal.startOfDay(for: Date()), to: cal.startOfDay(for: date)).day ?? -1
        let datesParsed = days.contains { $0.date.filter(\.isNumber).count >= 8 }
        guard !datesParsed, offset >= 0, offset < days.count else { return nil }
        return days[offset]
    }

    private func temperatureRange(_ day: WeatherDay) -> String {
        switch (nonEmpty(day.tempLow), nonEmpty(day.tempHigh)) {
        case let (low?, high?): return "\(low) ~ \(high)"
        case let (low?, nil): return "最低 \(low)"
        case let (nil, high?): return "最高 \(high)"
        case (nil, nil): return "--"
        }
    }

    /// 查起降两地天气；FlightStore 按"机场+日期"缓存，每个机场每天只真实调用一次
    private func loadWeather(for flight: Flight) async {
        isLoadingWeather = true
        weatherError = nil
        defer { isLoadingWeather = false }
        for code in Set([flight.origin.code, flight.destination.code]) {
            do {
                weatherByAirport[code] = try await store.weather(airport: code)
            } catch {
                weatherByAirport[code] = []
                weatherError = error.localizedDescription
            }
        }
    }

    // MARK: - 底部操作与原始数据

    private func footerSection(_ w: WatchedFlight) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .center, spacing: 12) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("更新于 \(TimeFmt.relative(w.flight.lastUpdated))")
                        .font(.caption)
                        .foregroundStyle(.secondary)

                    if let err = nonEmpty(w.lastError) {
                        Text(err)
                            .font(.caption2)
                            .foregroundStyle(.red)
                    }
                }

                Spacer()

                Button {
                    Task {
                        isRefreshingOne = true
                        await store.refresh(flightID)
                        isRefreshingOne = false
                    }
                } label: {
                    if isRefreshingOne {
                        ProgressView()
                            .controlSize(.small)
                    } else {
                        Label("刷新", systemImage: "arrow.clockwise")
                    }
                }
                .disabled(isRefreshingOne)

                Button(role: .destructive) {
                    store.unwatch(flightID)
                } label: {
                    Label("取消关注", systemImage: "star.slash")
                }
            }

            CardSurface {
                DisclosureGroup("原始数据", isExpanded: $showRawData) {
                    if w.flight.raw.isEmpty {
                        Text("无原始字段")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .padding(.top, 8)
                    } else {
                        let sorted = w.flight.raw.sorted { $0.key < $1.key }
                        VStack(alignment: .leading, spacing: 4) {
                            ForEach(sorted, id: \.key) { pair in
                                HStack(alignment: .top, spacing: 8) {
                                    Text(pair.key)
                                        .foregroundStyle(.secondary)
                                        .frame(minWidth: 140, alignment: .leading)
                                    Text(pair.value)
                                        .foregroundStyle(.primary)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                }
                                .font(.system(.caption, design: .monospaced))
                            }
                        }
                        .textSelection(.enabled)
                        .padding(.top, 8)
                    }
                }
                .font(.subheadline.weight(.medium))
            }
        }
    }

    private func nonEmpty(_ text: String?) -> String? {
        guard let trimmed = text?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else {
            return nil
        }
        return trimmed
    }
}

private extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
}

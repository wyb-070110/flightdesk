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
                        if w.flight.isDemo { DemoTag() }
                        detailTicket(w.flight)
                        FlightMapView(flight: w.flight, track: w.track)
                            .frame(height: 280)
                        if let reason = nonEmpty(w.flight.extra?.delayReason) {
                            CardSurface(title: "延误原因") {
                                Text(reason).font(.body.weight(.medium)).foregroundStyle(.orange)
                            }
                        }
                        infoSheet(w.flight)
                        if let prev = w.flight.previous { previousFlightCard(prev) }
                        weatherCard(w.flight)
                        footerSection(w)
                    }
                    .padding(20)
                    .frame(maxWidth: 860, alignment: .leading)
                    .frame(maxWidth: .infinity)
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

    // MARK: - 大登机牌（航司、航班号、状态、航线、时刻表；票根：日期/值机/登机口/转盘/倒计时）

    private func detailTicket(_ flight: Flight) -> some View {
        let depTz = flight.origin.timeZone, arrTz = flight.destination.timeZone
        let (statusLabel, statusValue) = stubStatus(flight)
        let meta = [shortAirline(flight.airline), nonEmpty(flight.aircraftType)].compactMap { $0 }.joined(separator: " · ")
        return Ticket(corner: 22, padding: 22) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 8) {
                    AirlineBadge(flightNo: flight.flightNo, showAllianceName: true, size: 18)
                    if !meta.isEmpty {
                        Text(meta).font(.subheadline).foregroundStyle(Color.ticketMuted).lineLimit(1)
                    }
                    Spacer()
                    CategoryBadge(category: flight.category)
                }
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    Text(flight.flightNo)
                        .font(.ticket(38))
                        .strikethrough(flight.phase == .cancelled)
                    Spacer()
                    PhaseBadge(phase: flight.phase)
                }
                .padding(.top, 6)
                HStack(spacing: 10) {
                    if let status = nonEmpty(flight.statusText), status != flight.phase.label {
                        Text(status).foregroundStyle(flight.phase.toneColor)
                    }
                    DelayBadge(minutes: displayDelayMinutes(for: flight))
                }
                .font(.subheadline.weight(.medium))

                HStack(alignment: .top, spacing: 0) {
                    bigEndpoint(flight.origin, time: flight.departure, tz: depTz, base: nil, baseTz: depTz, trailing: false)
                    VStack(spacing: 4) {
                        TicketTrack(progress: flight.progress(),
                                    color: flight.phase.toneColor == .ticketMuted ? .accentColor : flight.phase.toneColor)
                        Text(progressLabel(flight))
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(Color.ticketMuted)
                    }
                    .padding(.horizontal, 18)
                    .padding(.top, 20)
                    bigEndpoint(flight.destination, time: flight.arrival, tz: arrTz, base: flight.departure.planned, baseTz: depTz, trailing: true)
                }
                .padding(.top, 18)

                Rectangle().fill(Color.hairline).frame(height: 0.8).padding(.vertical, 14)

                HStack(alignment: .top, spacing: 32) {
                    timesBlock(
                        title: "出发 \(flight.origin.code) · 当地时间",
                        times: flight.departure, timeZone: depTz,
                        base: flight.departure.planned, baseTz: depTz, alignment: .leading
                    )
                    Spacer(minLength: 16)
                    timesBlock(
                        title: "到达 \(flight.destination.code) · 当地时间",
                        times: flight.arrival, timeZone: arrTz,
                        base: flight.departure.planned, baseTz: depTz, alignment: .trailing
                    )
                }
            }
        } stub: {
            StubCell(label: "日期", value: TimeFmt.dateLabel(flight.departure.planned ?? flight.departure.best, depTz))
            StubCell(label: "值机", value: nonEmpty(flight.checkInCounters) ?? "—")
            StubCell(label: "登机口", value: nonEmpty(flight.boardingGate) ?? "—")
            StubCell(label: "行李转盘", value: nonEmpty(flight.baggageClaim) ?? "—")
            StubCell(label: statusLabel, value: statusValue, alignTrailing: true)
        }
    }

    private func bigEndpoint(_ airport: AirportRef, time: FlightTimes, tz: TimeZone, base: Date?, baseTz: TimeZone, trailing: Bool) -> some View {
        let delayed = (time.delayMinutes ?? 0) >= 5 && time.planned != nil && time.best != nil && time.best != time.planned
        return VStack(alignment: trailing ? .trailing : .leading, spacing: 2) {
            Text(airport.code).font(.ticket(44))
            Text([airport.displayName, nonEmpty(airport.terminal)].compactMap { $0 }.joined(separator: " "))
                .font(.subheadline)
                .foregroundStyle(Color.ticketMuted)
                .lineLimit(1)
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                if delayed && !trailing { struck(TimeFmt.hm(time.planned, tz, relativeTo: base, baseTz)) }
                Text(TimeFmt.hm(time.best, tz, relativeTo: base, baseTz))
                    .font(.ticket(26))
                    .foregroundStyle(delayed ? Color.orange : Color.primary)
                    .contentTransition(.numericText())
                if delayed && trailing { struck(TimeFmt.hm(time.planned, tz, relativeTo: base, baseTz)) }
            }
            .padding(.top, 8)
        }
    }

    private func struck(_ t: String) -> some View {
        Text(t).font(.caption.monospacedDigit()).strikethrough().foregroundStyle(Color.ticketMuted)
    }

    private func displayDelayMinutes(for flight: Flight) -> Int? {
        if flight.phase == .arrived {
            return flight.arrivalDelayMinutes ?? flight.departureDelayMinutes
        }
        return flight.departureDelayMinutes ?? flight.arrivalDelayMinutes
    }

    private func progressLabel(_ flight: Flight) -> String {
        if let d = flight.departure.best, let a = flight.arrival.best, a > d {
            let m = Int(a.timeIntervalSince(d) / 60)
            return "\(m / 60)h\(m % 60)m"
        }
        return ""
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

    // MARK: - 航班信息：两列定义列表，只列已知；未公布的合成一行灰字

    private func infoSheet(_ flight: Flight) -> some View {
        let share: String? = flight.shareCodes.isEmpty ? nil : flight.shareCodes.joined(separator: ", ")
        var rows: [(String, String)] = [
            ("出发航站楼", flight.origin.terminal), ("到达航站楼", flight.destination.terminal),
            ("机号", flight.registration), ("准点率", flight.onTimeRate), ("共享航班", share),
        ].compactMap { k, v in nonEmpty(v).map { (k, $0) } }
        var phones: [(String, String)] = []
        if let e = flight.extra {
            let dz = flight.origin.timeZone, az = flight.destination.timeZone
            let t: (Date?, TimeZone) -> String? = { d, tz in d.map { TimeFmt.hm($0, tz) } }
            let more: [(String, String?)] = [
                ("值机截止", t(e.checkInClose, dz)), ("开始登机", t(e.boardingStart, dz)), ("登机结束", t(e.boardingEnd, dz)),
                ("撤轮挡", t(e.gateOut, dz)), ("上轮挡", t(e.gateIn, az)), ("预计出站", t(e.exitTime, az)),
                ("头等/公务值机", e.premiumCheckIn), ("建议入口", e.entrance),
                ("出发机位", [e.departureStand, e.departureBridge].compactMap { $0 }.joined(separator: " · ").nilIfEmpty),
                ("到达机位", [e.arrivalStand, e.arrivalBridge].compactMap { $0 }.joined(separator: " · ").nilIfEmpty),
                ("经停", e.stopover),
                ("机型", e.aircraftName == flight.aircraftType ? nil : e.aircraftName),
                ("机龄", e.aircraftAgeYears.map { $0 < 1 ? "不到 1 年" : String(format: "%.0f 年", $0) }),
                ("距离", e.distanceKm.map { "\(Int($0)) 公里" }),
            ]
            rows += more.compactMap { k, v in nonEmpty(v).map { (k, $0) } }
            phones = [("航司客服", e.airlinePhone), ("出发机场", e.departureAirportPhone), ("到达机场", e.arrivalAirportPhone)]
                .compactMap { k, v in nonEmpty(v).map { (k, $0) } }
        }
        let pending = [("值机柜台", flight.checkInCounters), ("登机口", flight.boardingGate),
                       ("行李转盘", flight.baggageClaim), ("机号", flight.registration)]
            .filter { nonEmpty($0.1) == nil }.map(\.0)
        let half = (rows.count + 1) / 2
        let left = Array(rows.prefix(half)), right = Array(rows.dropFirst(half))

        return VStack(spacing: 16) {
            CardSurface(title: "航班信息") {
                HStack(alignment: .top, spacing: 28) {
                    VStack(spacing: 0) {
                        ForEach(Array(left.enumerated()), id: \.offset) { i, r in DefinitionRow(label: r.0, value: r.1, divider: i > 0) }
                    }
                    VStack(spacing: 0) {
                        ForEach(Array(right.enumerated()), id: \.offset) { i, r in DefinitionRow(label: r.0, value: r.1, divider: i > 0) }
                    }
                }
                if !pending.isEmpty {
                    Text("待公布：\(pending.joined(separator: "、"))")
                        .font(.caption)
                        .foregroundStyle(Color.ticketMuted)
                        .padding(.top, 6)
                }
            }
            if !phones.isEmpty {
                CardSurface(title: "电话") {
                    HStack(alignment: .top, spacing: 28) {
                        ForEach(phones, id: \.0) { k, v in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(k).font(.caption).foregroundStyle(Color.ticketMuted)
                                Text(v).font(.subheadline.weight(.semibold).monospacedDigit()).textSelection(.enabled)
                            }
                        }
                        Spacer(minLength: 0)
                    }
                }
            }
        }
    }

    // MARK: - 前序航班卡

    private func previousFlightCard(_ prev: PreviousFlight) -> some View {
        CardSurface(title: "前序航班") {
            HStack(alignment: .center, spacing: 12) {
                Text(prev.flightNo).font(.ticket(20))
                Text("\(prev.origin.code) → \(prev.destination.code)")
                    .font(.ticket(16, weight: .medium))
                    .foregroundStyle(Color.ticketMuted)
                PhaseBadge(phase: prev.phase, compact: true)
                Spacer()
                VStack(alignment: .trailing, spacing: 1) {
                    Text(prev.arrival.actual != nil ? "实际到达" : "预计到达")
                        .font(.caption)
                        .foregroundStyle(Color.ticketMuted)
                    Text(TimeFmt.hm(prev.arrival.best, prev.destination.timeZone))
                        .font(.ticket(20))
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
                    Text("天气")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(Color.ticketMuted)
                    Text(isFallbackToday ? "离出行还远，先看当地今明两天" : "出行当日与次日 · 当地日期")
                        .font(.caption)
                        .foregroundStyle(Color.ticketMuted)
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
        .background(RoundedRectangle(cornerRadius: MacRadius.inner, style: .continuous).fill(Color.ticketInner))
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
        .background(RoundedRectangle(cornerRadius: MacRadius.inner, style: .continuous).fill(Color.ticketInner))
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

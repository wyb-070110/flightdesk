import Foundation

/// 飞常准数据源。接口来自官方 variflight-mcp 源码：
/// POST https://mcp.variflight.com/api/v1/mcp/data
/// Header: X-VARIFLIGHT-KEY
/// Body: {"endpoint": "<name>", "params": {...}}
///
/// 官方代码只列出了概要字段（时间、状态、航站楼、登机口、准点率）。
/// 值机柜台、行李转盘、前序航班、机号的字段名未经确认，这里按多个候选名尝试解析，
/// 所有原始字段都保存在 Flight.raw 里，拿到真实返回后再精确对齐。
struct VariFlightProvider: FlightProvider {
    let apiKey: String
    var baseURL = URL(string: "https://mcp.variflight.com/api/v1/mcp/data")!
    var name: String { "飞常准" }

    // MARK: FlightProvider

    func flights(number: String, date: String) async throws -> [Flight] {
        let data = try await call("flight", ["fnum": number, "date": date])
        return Self.items(in: data).compactMap { Self.parseFlight($0, fallbackDate: date) }
    }

    func flights(from: String, to: String, date: String) async throws -> [Flight] {
        // 三字码既可能是机场也可能是城市；先按机场查，查不到再按城市查
        let byAirport = try await call("flights", ["dep": from, "arr": to, "date": date])
        var list = Self.items(in: byAirport).compactMap { Self.parseFlight($0, fallbackDate: date) }
        if list.isEmpty {
            let byCity = try await call("flights", ["depcity": from, "arrcity": to, "date": date])
            list = Self.items(in: byCity).compactMap { Self.parseFlight($0, fallbackDate: date) }
        }
        return list
    }

    func position(registration: String) async throws -> TrackPoint? {
        let anum = registration.replacingOccurrences(of: "-", with: "")
        let data = try await call("realtimeLocation", ["anum": anum])
        let dict = Self.items(in: data).first ?? (data as? [String: Any]).flatMap { $0["data"] as? [String: Any] }
        guard let d = dict else { return nil }
        return Self.parsePosition(Self.flatten(d))
    }

    func weather(airport: String) async throws -> [WeatherDay] {
        let data = try await call("futureAirportWeather", ["code": airport, "type": "1"])
        return Self.items(in: data).enumerated().map { i, raw in
            let d = Self.flatten(raw)
            let date = Self.first(d, ["date", "Date", "forecastDate", "day", "time"]) ?? "第 \(i + 1) 天"
            let summary = Self.first(d, ["weather", "Weather", "text", "desc", "dayWeather", "weatherDesc", "condition"])
                ?? d.filter { !$0.value.isEmpty }.map { "\($0.key)=\($0.value)" }.sorted().prefix(3).joined(separator: " ")
            return WeatherDay(
                date: date,
                summary: summary,
                tempLow: Self.first(d, ["low", "tempMin", "min", "minTemp", "temperatureMin", "nightTemp"]),
                tempHigh: Self.first(d, ["high", "tempMax", "max", "maxTemp", "temperatureMax", "dayTemp"])
            )
        }
    }

    // MARK: 请求

    private func call(_ endpoint: String, _ params: [String: String]) async throws -> Any {
        var req = URLRequest(url: baseURL)
        req.httpMethod = "POST"
        req.timeoutInterval = 20
        req.setValue(apiKey, forHTTPHeaderField: "X-VARIFLIGHT-KEY")
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: ["endpoint": endpoint, "params": params])
        let (body, resp) = try await URLSession.shared.data(for: req)
        let status = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let json = try? JSONSerialization.jsonObject(with: body)
        guard (200..<300).contains(status) else {
            let msg = (json as? [String: Any]).flatMap(Self.message) ?? String(data: body, encoding: .utf8) ?? ""
            throw FlightDeskError.api("飞常准接口错误 \(status)：\(msg.prefix(200))")
        }
        guard let json else { throw FlightDeskError.api("飞常准返回的不是 JSON") }
        if let dict = json as? [String: Any] {
            // 常见包装：{code, message, data}；code 非成功且没有 data 时报错
            let code = dict["code"].map { "\($0)" }
            let hasData = dict["data"] != nil && !(dict["data"] is NSNull)
            if let code, !["0", "200", "1", "true"].contains(code), !hasData {
                throw FlightDeskError.api("飞常准：\(Self.message(dict) ?? "错误码 \(code)")")
            }
        }
        return json
    }

    private static func message(_ d: [String: Any]) -> String? {
        for k in ["message", "msg", "error", "error_msg", "errmsg"] { if let s = d[k] as? String, !s.isEmpty { return s } }
        return nil
    }

    // MARK: 解析（static，便于单元测试）

    /// 取出列表：data 可能是数组、单个对象，或者直接就是数组
    static func items(in json: Any) -> [[String: Any]] {
        if let arr = json as? [[String: Any]] { return arr }
        guard let dict = json as? [String: Any] else { return [] }
        if let arr = dict["data"] as? [[String: Any]] { return arr }
        if let inner = dict["data"] as? [String: Any] {
            for k in ["list", "flights", "items", "result", "data"] {
                if let arr = inner[k] as? [[String: Any]] { return arr }
            }
            return [inner]
        }
        if dict["FlightNo"] != nil { return [dict] }
        return []
    }

    /// 把一层字典转成 [String: String]（嵌套对象展开为 key.sub）
    static func flatten(_ d: [String: Any], prefix: String = "") -> [String: String] {
        var out: [String: String] = [:]
        for (k, v) in d {
            let key = prefix.isEmpty ? k : "\(prefix).\(k)"
            switch v {
            case let s as String: out[key] = s
            case let n as NSNumber: out[key] = n.stringValue
            case let sub as [String: Any]: out.merge(flatten(sub, prefix: key)) { a, _ in a }
            case is NSNull: break
            case let arr as [Any]:
                if let data = try? JSONSerialization.data(withJSONObject: arr), let s = String(data: data, encoding: .utf8) { out[key] = s }
            default: out[key] = "\(v)"
            }
        }
        return out
    }

    /// 按候选 key 依次取第一个非空值（不区分大小写）
    static func first(_ d: [String: String], _ keys: [String]) -> String? {
        let lower = Dictionary(d.map { ($0.key.lowercased(), $0.value) }, uniquingKeysWith: { a, _ in a })
        for k in keys {
            if let v = lower[k.lowercased()]?.trimmingCharacters(in: .whitespaces), !v.isEmpty, v != "-", v != "--", v.lowercased() != "null" {
                return v
            }
        }
        return nil
    }

    static func parseFlight(_ rawDict: [String: Any], fallbackDate: String) -> Flight? {
        let d = flatten(rawDict)
        guard let no = first(d, ["FlightNo", "fnum", "flight_no", "flightNumber"]) else { return nil }

        let depCode = first(d, ["FlightDepcode", "DepAirportCode", "dep", "depCode"]) ?? "???"
        let arrCode = first(d, ["FlightArrcode", "ArrAirportCode", "arr", "arrCode"]) ?? "???"
        let depTZ = timeZone(offset: first(d, ["org_timezone", "FlightDepTimezone", "depTimezone"])) ?? AirportDB.timeZone(for: depCode) ?? TimeZone(identifier: "Asia/Shanghai")!
        let arrTZ = timeZone(offset: first(d, ["dst_timezone", "FlightArrTimezone", "arrTimezone"])) ?? AirportDB.timeZone(for: arrCode) ?? TimeZone(identifier: "Asia/Shanghai")!

        let origin = AirportRef(
            code: depCode,
            name: first(d, ["FlightDepAirport", "DepAirportZh", "depAirportName"]) ?? AirportDB.name(for: depCode),
            city: first(d, ["FlightDep", "DepCityZh", "depCityName"]),
            terminal: first(d, ["FlightHTerminal", "DepTerminal", "depTerminal"]),
            timeZoneID: depTZ.identifier
        )
        let destination = AirportRef(
            code: arrCode,
            name: first(d, ["FlightArrAirport", "ArrAirportZh", "arrAirportName"]) ?? AirportDB.name(for: arrCode),
            city: first(d, ["FlightArr", "ArrCityZh", "arrCityName"]),
            terminal: first(d, ["FlightTerminal", "ArrTerminal", "arrTerminal"]),
            timeZoneID: arrTZ.identifier
        )

        let departure = FlightTimes(
            planned: date(first(d, ["FlightDeptimePlanDate", "DepTime", "depPlanTime"]), depTZ),
            estimated: date(first(d, ["FlightDeptimeReadyDate", "depEstimateTime", "VeryZhunReadyDeptimeDate"]), depTZ),
            actual: date(first(d, ["FlightDeptimeDate", "depActualTime"]), depTZ)
        )
        let arrival = FlightTimes(
            planned: date(first(d, ["FlightArrtimePlanDate", "ArrTime", "arrPlanTime"]), arrTZ),
            estimated: date(first(d, ["FlightArrtimeReadyDate", "arrEstimateTime", "VeryZhunReadyArrtimeDate"]), arrTZ),
            actual: date(first(d, ["FlightArrtimeDate", "arrActualTime"]), arrTZ)
        )

        let stateText = first(d, ["FlightState", "state", "status"])
        let flightDate = departure.planned.map { FlightStore.dayString($0, depTZ) } ?? fallbackDate

        var f = Flight(
            flightNo: no.uppercased(),
            date: flightDate,
            airline: first(d, ["FlightCompany", "airline", "AirlineName"]),
            aircraftType: first(d, ["ftype", "generic", "AircraftType", "aircraftModel", "planeType"]),
            registration: first(d, ["anum", "AircraftNumber", "aircraftNo", "PlaneNo", "RegNo", "registration", "FlightAircraftNumber"]),
            origin: origin,
            destination: destination,
            departure: departure,
            arrival: arrival,
            phase: phase(from: stateText, departure: departure, arrival: arrival),
            statusText: stateText,
            checkInCounters: first(d, ["CheckinTable", "checkinCounter", "CheckInTable", "checkin"]),
            boardingGate: first(d, ["BoardGate", "gate", "BoardingGate"]),
            baggageClaim: first(d, ["BaggageID", "baggage", "BaggageTurntable", "Baggage", "BaggageCarousel"]),
            onTimeRate: first(d, ["OntimeRate", "onTimeRate", "ontime"]),
            shareCodes: (first(d, ["ShareFlightNo", "shareFlightNo"]) ?? "")
                .split(whereSeparator: { ",; /".contains($0) }).map(String.init).filter { !$0.isEmpty && $0 != no },
            previous: parsePrevious(d),
            position: parsePosition(d),
            lastUpdated: Date(),
            isDemo: false,
            raw: d
        )
        if f.shareCodes == [f.flightNo] { f.shareCodes = [] }
        f.origin.latitude = first(d, ["DepAirportLat"]).flatMap(Double.init)
        f.origin.longitude = first(d, ["DepAirportLon"]).flatMap(Double.init)
        f.destination.latitude = first(d, ["ArrAirportLat"]).flatMap(Double.init)
        f.destination.longitude = first(d, ["ArrAirportLon"]).flatMap(Double.init)
        f.extra = parseExtra(d, depTZ: depTZ, arrTZ: arrTZ)
        return f
    }

    /// 附加信息：字段名来自 2026-11-28 飞常准真实返回（与云端 parseExtra 一致）
    static func parseExtra(_ d: [String: String], depTZ: TimeZone, arrTZ: TimeZone) -> FlightExtra? {
        let firstClass = first(d, ["FirstClassCheckinTable"])
        let business = first(d, ["BusinessCheckinTable"])
        let premium: String? = {
            if let a = firstClass, let b = business, a != b { return "头等 \(a) · 公务 \(b)" }
            return firstClass ?? business
        }()
        let stop = (first(d, ["StopFlag"]) == "1" || first(d, ["StopCity"]) != nil) ? first(d, ["StopCity", "StopAirportCode"]) : nil
        let e = FlightExtra(
            aircraftName: first(d, ["generic"]),
            aircraftAgeYears: first(d, ["FlightYear"]).flatMap(Double.init),
            distanceKm: first(d, ["distance"]).flatMap(Double.init),
            durationMinutes: first(d, ["FlightDuration"]).flatMap(Double.init),
            checkInClose: date(first(d, ["LastCheckinTime"]), depTZ),
            boardingStart: date(first(d, ["EstimateBoardingStartTime"]), depTZ),
            boardingEnd: date(first(d, ["EstimateBoardingEndTime"]), depTZ),
            premiumCheckIn: premium,
            entrance: first(d, ["CheckDoor"]),
            departureStand: first(d, ["DepStandGate"]),
            arrivalStand: first(d, ["ArrStandGate"]),
            departureBridge: first(d, ["bridge"]),
            arrivalBridge: first(d, ["arr_bridge"]),
            delayReason: first(d, ["DelayReason"]),
            stopover: stop,
            departureWeather: parseWeather(first(d, ["DepWeather"])),
            arrivalWeather: parseWeather(first(d, ["ArrWeather"])),
            airlinePhone: first(d, ["airlinetel"]),
            departureAirportPhone: first(d, ["deptel"]),
            arrivalAirportPhone: first(d, ["arrtel"]),
            gateOut: date(first(d, ["FlightOutgateTime"]), depTZ),
            gateIn: date(first(d, ["FlightIngateTime"]), arrTZ),
            exitTime: date(first(d, ["FastestExitTime"]), arrTZ),
            cancelTime: date(first(d, ["FlightCancelTime"]), depTZ))
        return e == FlightExtra() ? nil : e
    }

    /// "晴||||16/10" → 晴，高 16，低 10
    static func parseWeather(_ s: String?) -> AirportWeather? {
        guard let s, !s.isEmpty else { return nil }
        let parts = s.split(separator: "|", omittingEmptySubsequences: false).map { $0.trimmingCharacters(in: .whitespaces) }
        let isTemp: (String) -> Bool = { $0.range(of: #"^-?\d+/-?\d+$"#, options: .regularExpression) != nil }
        let summary = parts.first { !$0.isEmpty && !isTemp($0) }
        let temps = parts.first(where: isTemp)?.split(separator: "/").map(String.init)
        if summary == nil && temps == nil { return nil }
        return AirportWeather(summary: summary ?? "", tempHigh: temps?.first, tempLow: temps?.last)
    }

    /// 前序航班：字段名未确认，匹配所有以 pre / Pre 开头的字段
    static func parsePrevious(_ d: [String: String]) -> PreviousFlight? {
        let pre = d.filter { $0.key.lowercased().hasPrefix("pre") || $0.key.lowercased().contains(".pre") || $0.key.lowercased().hasPrefix("preflight") }
        guard !pre.isEmpty else { return nil }
        let stripped = Dictionary(pre.map { kv -> (String, String) in
            var k = kv.key
            if let dot = k.lastIndex(of: ".") { k = String(k[k.index(after: dot)...]) }
            for p in ["PreFlight", "preFlight", "Pre", "pre"] where k.hasPrefix(p) { k = String(k.dropFirst(p.count)); break }
            return (k, kv.value)
        }, uniquingKeysWith: { a, _ in a })
        guard let no = first(stripped, ["No", "FlightNo", "Fnum", "Number", "flight_no"]) ?? first(pre, ["preFlightNo", "PreFlightNo", "pre_flight_no"]) else { return nil }
        let depCode = first(stripped, ["Depcode", "DepCode", "FlightDepcode", "Dep"]) ?? "???"
        let arrCode = first(stripped, ["Arrcode", "ArrCode", "FlightArrcode", "Arr"]) ?? "???"
        let depTZ = AirportDB.timeZone(for: depCode) ?? TimeZone(identifier: "Asia/Shanghai")!
        let arrTZ = AirportDB.timeZone(for: arrCode) ?? TimeZone(identifier: "Asia/Shanghai")!
        let dep = FlightTimes(
            planned: date(first(stripped, ["DeptimePlanDate", "FlightDeptimePlanDate", "DepPlanTime"]), depTZ),
            estimated: date(first(stripped, ["DeptimeReadyDate", "FlightDeptimeReadyDate"]), depTZ),
            actual: date(first(stripped, ["DeptimeDate", "FlightDeptimeDate"]), depTZ))
        let arr = FlightTimes(
            planned: date(first(stripped, ["ArrtimePlanDate", "FlightArrtimePlanDate", "ArrPlanTime"]), arrTZ),
            estimated: date(first(stripped, ["ArrtimeReadyDate", "FlightArrtimeReadyDate"]), arrTZ),
            actual: date(first(stripped, ["ArrtimeDate", "FlightArrtimeDate"]), arrTZ))
        let state = first(stripped, ["State", "FlightState", "Status"])
        return PreviousFlight(
            flightNo: no.uppercased(),
            origin: AirportRef(code: depCode, name: AirportDB.name(for: depCode), timeZoneID: depTZ.identifier),
            destination: AirportRef(code: arrCode, name: AirportDB.name(for: arrCode), timeZoneID: arrTZ.identifier),
            phase: phase(from: state, departure: dep, arrival: arr),
            departure: dep,
            arrival: arr)
    }

    static func parsePosition(_ d: [String: String]) -> TrackPoint? {
        guard let lat = first(d, ["lat", "latitude", "Lat", "Latitude", "y"]).flatMap(Double.init),
              let lon = first(d, ["lon", "lng", "longitude", "Lon", "Lng", "Longitude", "x"]).flatMap(Double.init),
              (-90...90).contains(lat), (-180...180).contains(lon), !(lat == 0 && lon == 0) else { return nil }
        let t = first(d, ["time", "timestamp", "updateTime", "ts"]).flatMap { s -> Date? in
            if let n = Double(s) { return Date(timeIntervalSince1970: n > 1e12 ? n / 1000 : n) }
            return date(s, TimeZone(identifier: "Asia/Shanghai")!)
        } ?? Date()
        return TrackPoint(
            time: t, latitude: lat, longitude: lon,
            altitudeMeters: first(d, ["alt", "altitude", "height", "Altitude"]).flatMap(Double.init),
            speedKmh: first(d, ["speed", "spd", "groundSpeed", "Speed"]).flatMap(Double.init),
            heading: first(d, ["heading", "angle", "direction", "course", "track", "Heading"]).flatMap(Double.init))
    }

    static func phase(from text: String?, departure: FlightTimes, arrival: FlightTimes) -> FlightPhase {
        let t = (text ?? "").lowercased()
        if t.contains("取消") || t.contains("cancel") { return .cancelled }
        if t.contains("备降") || t.contains("divert") { return .diverted }
        if t.contains("返航") || t.contains("return") { return .returned }
        if t.contains("到达") || t.contains("抵达") || t.contains("arriv") || t.contains("landed") { return .arrived }
        if t.contains("起飞") || t.contains("departed") || t.contains("airborne") || t.contains("en route") { return .departed }
        if t.contains("登机结束") || t.contains("关舱") || t.contains("gate closed") { return .boardingClosed }
        if t.contains("登机") || t.contains("boarding") { return .boarding }
        if t.contains("值机") || t.contains("check") { return .checkIn }
        if t.contains("延误") || t.contains("delay") { return .delayed }
        if t.contains("计划") || t.contains("正常") || t.contains("schedul") || t.contains("on time") { return .scheduled }
        // 没有状态文字时按时间推断
        if arrival.actual != nil { return .arrived }
        if departure.actual != nil { return .departed }
        if let d = departure.delayMinutes, d >= 15 { return .delayed }
        return text == nil ? .scheduled : .unknown
    }

    static func timeZone(offset: String?) -> TimeZone? {
        guard let s = offset, let n = Int(s) else { return nil }
        // 可能是秒（28800）或小时（8）
        let seconds = abs(n) <= 14 ? n * 3600 : n
        return TimeZone(secondsFromGMT: seconds)
    }

    static func date(_ s: String?, _ tz: TimeZone) -> Date? {
        guard let s, !s.hasPrefix("0000"), !s.isEmpty else { return nil }
        if let n = Double(s), n > 1e9 { return Date(timeIntervalSince1970: n > 1e12 ? n / 1000 : n) }
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = tz
        for fmt in ["yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy/MM/dd HH:mm:ss", "yyyy/MM/dd HH:mm"] {
            f.dateFormat = fmt
            if let d = f.date(from: s) { return d }
        }
        return nil
    }
}

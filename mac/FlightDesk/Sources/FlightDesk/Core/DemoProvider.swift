import Foundation
import CoreLocation

/// 没有 API key 时用的演示数据。时间都相对"现在"生成，所以每次打开都处在不同阶段。
struct DemoProvider: FlightProvider {
    var name: String { "演示数据" }

    func flights(number: String, date: String) async throws -> [Flight] {
        try await Task.sleep(for: .milliseconds(300))
        let all = Self.samples(now: Date())
        if let hit = all.first(where: { $0.flightNo == number }) { return [hit] }
        return [Self.synthetic(number: number, from: "PEK", to: "PVG", date: date, now: Date())]
    }

    func flights(from: String, to: String, date: String) async throws -> [Flight] {
        try await Task.sleep(for: .milliseconds(300))
        let hits = Self.samples(now: Date()).filter { $0.origin.code == from && $0.destination.code == to }
        if !hits.isEmpty { return hits }
        let airline = ["MU", "CA", "CZ"]
        return (0..<3).map { i in
            var f = Self.synthetic(number: "\(airline[i])\(5100 + i * 37)", from: from, to: to, date: date, now: Date())
            f.departure.planned = f.departure.planned?.addingTimeInterval(Double(i) * 2.5 * 3600)
            f.arrival.planned = f.arrival.planned?.addingTimeInterval(Double(i) * 2.5 * 3600)
            return f
        }
    }

    func position(registration: String) async throws -> TrackPoint? {
        Self.samples(now: Date()).first { $0.registration == registration }?.position
    }

    func weather(airport: String) async throws -> [WeatherDay] {
        try await Task.sleep(for: .milliseconds(200))
        let today = Date()
        return [("晴", "12", "21"), ("多云", "13", "19"), ("小雨", "11", "16")].enumerated().map { i, w in
            WeatherDay(date: FlightStore.dayString(today.addingTimeInterval(Double(i) * 86400)), summary: w.0, tempLow: w.1, tempHigh: w.2)
        }
    }

    // MARK: 样例

    static func samples(now: Date) -> [Flight] {
        let m: (Double) -> Date = { now.addingTimeInterval($0 * 60) }

        // 1. 飞行中：上海虹桥 → 北京首都
        var mu = base("MU5101", "东方航空", "A350-900", "B-DEMO1", "SHA", "上海", "T2", "PEK", "北京", "T2")
        mu.departure = FlightTimes(planned: m(-50), estimated: m(-42), actual: m(-40))
        mu.arrival = FlightTimes(planned: m(75), estimated: m(68), actual: nil)
        mu.phase = .departed
        mu.statusText = "起飞"
        mu.checkInCounters = "H01-H12"
        mu.boardingGate = "C12"
        mu.onTimeRate = "91%"
        mu.shareCodes = ["DL6311"]
        mu.previous = PreviousFlight(
            flightNo: "MU5100",
            origin: AirportRef(code: "PEK", name: "北京首都", city: "北京"),
            destination: AirportRef(code: "SHA", name: "上海虹桥", city: "上海"),
            phase: .arrived,
            departure: FlightTimes(planned: m(-260), estimated: nil, actual: m(-255)),
            arrival: FlightTimes(planned: m(-120), estimated: nil, actual: m(-118)))
        mu.position = interpolate(mu, progress: mu.progress(at: now), at: now)

        // 2. 延误：上海浦东 → 奥克兰，前序航班还在路上
        var nz = base("NZ288", "新西兰航空", "787-9", "ZK-DEMO", "PVG", "上海", "T1", "AKL", "奥克兰", "I")
        nz.departure = FlightTimes(planned: m(180), estimated: m(215), actual: nil)
        nz.arrival = FlightTimes(planned: m(180 + 690), estimated: m(215 + 680), actual: nil)
        nz.phase = .delayed
        nz.statusText = "延误"
        nz.checkInCounters = "G01-G10"
        nz.boardingGate = nil
        nz.onTimeRate = "78%"
        nz.shareCodes = ["MU779"]
        nz.previous = PreviousFlight(
            flightNo: "NZ289",
            origin: AirportRef(code: "AKL", name: "奥克兰", city: "奥克兰"),
            destination: AirportRef(code: "PVG", name: "上海浦东", city: "上海"),
            phase: .departed,
            departure: FlightTimes(planned: m(-600), estimated: nil, actual: m(-585)),
            arrival: FlightTimes(planned: m(90), estimated: m(115), actual: nil))

        // 3. 已到达，等行李：奥克兰 → 皇后镇
        var zq = base("NZ615", "新西兰航空", "A320neo", "ZK-DEMO2", "AKL", "奥克兰", "D", "ZQN", "皇后镇", nil)
        zq.departure = FlightTimes(planned: m(-140), estimated: nil, actual: m(-135))
        zq.arrival = FlightTimes(planned: m(-30), estimated: nil, actual: m(-28))
        zq.phase = .arrived
        zq.statusText = "到达"
        zq.boardingGate = "28"
        zq.baggageClaim = "3"
        zq.onTimeRate = "88%"

        // 4. 明天：北京首都 → 上海虹桥
        var ca = base("CA1831", "中国国航", "A330-300", "B-DEMO3", "PEK", "北京", "T3", "SHA", "上海", "T2")
        ca.departure = FlightTimes(planned: m(26 * 60), estimated: nil, actual: nil)
        ca.arrival = FlightTimes(planned: m(26 * 60 + 135), estimated: nil, actual: nil)
        ca.phase = .scheduled
        ca.statusText = "计划"
        ca.onTimeRate = "86%"

        return [mu, nz, zq, ca].map { f in
            var f = f
            f.date = FlightStore.dayString(f.departure.planned ?? now, f.origin.timeZone)
            return f
        }
    }

    static func synthetic(number: String, from: String, to: String, date: String, now: Date) -> Flight {
        var f = base(number, "演示航空", "A321", "B-DEMO9", from, AirportDB.name(for: from), "T1", to, AirportDB.name(for: to), "T2")
        let tz = f.origin.timeZone
        let day = VariFlightProvider.date("\(date) 09:30:00", tz) ?? now
        f.date = date
        f.departure = FlightTimes(planned: day, estimated: nil, actual: nil)
        f.arrival = FlightTimes(planned: day.addingTimeInterval(130 * 60), estimated: nil, actual: nil)
        f.phase = .scheduled
        f.statusText = "计划"
        return f
    }

    private static func base(_ no: String, _ airline: String, _ type: String, _ reg: String,
                             _ dep: String, _ depCity: String?, _ depT: String?,
                             _ arr: String, _ arrCity: String?, _ arrT: String?) -> Flight {
        Flight(
            flightNo: no, date: "", airline: airline, aircraftType: type, registration: reg,
            origin: AirportRef(code: dep, name: AirportDB.name(for: dep), city: depCity, terminal: depT),
            destination: AirportRef(code: arr, name: AirportDB.name(for: arr), city: arrCity, terminal: arrT),
            departure: FlightTimes(), arrival: FlightTimes(), phase: .scheduled,
            isDemo: true, raw: ["说明": "演示数据，不是真实航班"])
    }

    /// 沿大圆航线插值出当前位置
    static func interpolate(_ f: Flight, progress p: Double, at now: Date) -> TrackPoint? {
        guard let a = AirportDB.coordinate(for: f.origin.code), let b = AirportDB.coordinate(for: f.destination.code) else { return nil }
        let pts = GreatCircle.points(from: a, to: b, count: 101)
        let i = min(99, max(0, Int(p * 100)))
        let here = pts[i], next = pts[i + 1]
        let alt = p < 0.1 || p > 0.9 ? 4000.0 : 10400.0
        return TrackPoint(time: now, latitude: here.latitude, longitude: here.longitude,
                          altitudeMeters: alt, speedKmh: 840, heading: GreatCircle.bearing(from: here, to: next))
    }
}

/// 大圆航线计算（地图和演示数据共用）
enum GreatCircle {
    static func points(from a: CLLocationCoordinate2D, to b: CLLocationCoordinate2D, count: Int = 64) -> [CLLocationCoordinate2D] {
        let φ1 = a.latitude * .pi / 180, λ1 = a.longitude * .pi / 180
        let φ2 = b.latitude * .pi / 180, λ2 = b.longitude * .pi / 180
        let d = 2 * asin(sqrt(pow(sin((φ2 - φ1) / 2), 2) + cos(φ1) * cos(φ2) * pow(sin((λ2 - λ1) / 2), 2)))
        guard d > 1e-9, count >= 2 else { return [a, b] }
        return (0..<count).map { i in
            let f = Double(i) / Double(count - 1)
            let A = sin((1 - f) * d) / sin(d), B = sin(f * d) / sin(d)
            let x = A * cos(φ1) * cos(λ1) + B * cos(φ2) * cos(λ2)
            let y = A * cos(φ1) * sin(λ1) + B * cos(φ2) * sin(λ2)
            let z = A * sin(φ1) + B * sin(φ2)
            return CLLocationCoordinate2D(latitude: atan2(z, sqrt(x * x + y * y)) * 180 / .pi, longitude: atan2(y, x) * 180 / .pi)
        }
    }

    /// 从 a 指向 b 的初始方位角（正北顺时针，度）
    static func bearing(from a: CLLocationCoordinate2D, to b: CLLocationCoordinate2D) -> Double {
        let φ1 = a.latitude * .pi / 180, φ2 = b.latitude * .pi / 180
        let Δλ = (b.longitude - a.longitude) * .pi / 180
        let θ = atan2(sin(Δλ) * cos(φ2), cos(φ1) * sin(φ2) - sin(φ1) * cos(φ2) * cos(Δλ))
        return (θ * 180 / .pi + 360).truncatingRemainder(dividingBy: 360)
    }
}

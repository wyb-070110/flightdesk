import XCTest
@testable import FlightDesk

final class ParsingTests: XCTestCase {
    /// 字段名取自官方 variflight-mcp 的 shape.ts；CheckinTable / BaggageID / 前序航班为推测字段
    let sample: [String: Any] = [
        "code": 200,
        "data": [[
            "FlightNo": "MU5101", "FlightCompany": "中国东方航空", "ftype": "359",
            "ShareFlag": "0", "ShareFlightNo": "DL6311",
            "FlightDepcode": "SHA", "FlightArrcode": "PEK",
            "FlightDepAirport": "上海虹桥", "FlightArrAirport": "北京首都",
            "FlightDep": "上海", "FlightArr": "北京",
            "FlightHTerminal": "T2", "FlightTerminal": "T2",
            "BoardGate": "C12", "CheckinTable": "H01-H12", "BaggageID": "",
            "FlightDeptimePlanDate": "2026-11-28 08:00:00",
            "FlightArrtimePlanDate": "2026-11-28 10:15:00",
            "FlightDeptimeReadyDate": "2026-11-28 08:35:00",
            "FlightArrtimeReadyDate": "2026-11-28 10:45:00",
            "FlightDeptimeDate": "", "FlightArrtimeDate": "",
            "FlightState": "延误", "OntimeRate": "91%",
            "org_timezone": "28800", "dst_timezone": "28800",
            "PreFlightNo": "MU5100", "PreFlightDepcode": "PEK", "PreFlightArrcode": "SHA",
            "PreFlightState": "到达", "PreFlightArrtimeDate": "2026-11-28 07:10:00",
        ] as [String: Any]],
    ]

    func testParseFlight() throws {
        let items = VariFlightProvider.items(in: sample)
        XCTAssertEqual(items.count, 1)
        let f = try XCTUnwrap(VariFlightProvider.parseFlight(items[0], fallbackDate: "2026-11-28"))
        XCTAssertEqual(f.flightNo, "MU5101")
        XCTAssertEqual(f.origin.code, "SHA")
        XCTAssertEqual(f.destination.terminal, "T2")
        XCTAssertEqual(f.boardingGate, "C12")
        XCTAssertEqual(f.checkInCounters, "H01-H12")
        XCTAssertNil(f.baggageClaim, "空字符串应视为未公布")
        XCTAssertEqual(f.phase, .delayed)
        XCTAssertEqual(f.departureDelayMinutes, 35)   // 08:35 - 08:00
        XCTAssertEqual(f.arrivalDelayMinutes, 30)     // 10:45 - 10:15
        XCTAssertEqual(f.shareCodes, ["DL6311"])
        XCTAssertEqual(f.date, "2026-11-28")
        XCTAssertEqual(f.previous?.flightNo, "MU5100")
        XCTAssertEqual(f.previous?.phase, .arrived)
        XCTAssertEqual(f.previous?.origin.code, "PEK")
        // 08:00 北京时间 = 00:00 UTC
        XCTAssertEqual(f.departure.planned, Date(timeIntervalSince1970: 1_795_824_000))
    }

    func testPhaseMapping() {
        let t = FlightTimes()
        XCTAssertEqual(VariFlightProvider.phase(from: "取消", departure: t, arrival: t), .cancelled)
        XCTAssertEqual(VariFlightProvider.phase(from: "正在登机", departure: t, arrival: t), .boarding)
        XCTAssertEqual(VariFlightProvider.phase(from: "登机结束", departure: t, arrival: t), .boardingClosed)
        XCTAssertEqual(VariFlightProvider.phase(from: "起飞", departure: t, arrival: t), .departed)
        XCTAssertEqual(VariFlightProvider.phase(from: "到达", departure: t, arrival: t), .arrived)
        XCTAssertEqual(VariFlightProvider.phase(from: "备降", departure: t, arrival: t), .diverted)
    }

    func testPosition() {
        let p = VariFlightProvider.parsePosition(["lat": "35.1", "lng": "118.2", "alt": "10668", "heading": "350"])
        XCTAssertEqual(p?.latitude, 35.1)
        XCTAssertEqual(p?.longitude, 118.2)
        XCTAssertEqual(p?.heading, 350)
        XCTAssertNil(VariFlightProvider.parsePosition(["lat": "0", "lng": "0"]))
    }

    func testDiffDetectsGateBaggageAndPhase() {
        var a = DemoProvider.samples(now: Date())[1]   // NZ288 延误，无登机口
        var b = a
        b.boardingGate = "D12"
        b.phase = .boarding
        var changes = FlightStore.diff(old: a, new: b)
        XCTAssertTrue(changes.contains { $0.title.contains("登机口公布") && $0.body.contains("D12") })
        XCTAssertTrue(changes.contains { $0.title.contains("登机中") })

        a = b
        b.boardingGate = "D15"
        changes = FlightStore.diff(old: a, new: b)
        XCTAssertEqual(changes.count, 1)
        XCTAssertEqual(changes.first?.body, "D12 → D15")

        a = b
        b.baggageClaim = "7"
        XCTAssertEqual(FlightStore.diff(old: a, new: b).first?.body, "转盘 7")
        XCTAssertTrue(FlightStore.diff(old: b, new: b).isEmpty)
    }

    func testPollInterval() {
        let now = Date()
        var f = DemoProvider.samples(now: now)[3]          // 明天，26 小时后起飞
        XCTAssertEqual(FlightStore.pollInterval(for: f, minutes: 5, now: now), 6 * 3600)
        f.departure.planned = now.addingTimeInterval(10 * 3600)
        XCTAssertEqual(FlightStore.pollInterval(for: f, minutes: 5, now: now), 3600)
        f.departure.planned = now.addingTimeInterval(2 * 3600)
        XCTAssertEqual(FlightStore.pollInterval(for: f, minutes: 5, now: now), 300)
        f.phase = .cancelled
        XCTAssertNil(FlightStore.pollInterval(for: f, minutes: 5, now: now))
    }

    func testGreatCircle() {
        let pts = GreatCircle.points(from: AirportDB.coordinate(for: "PVG")!, to: AirportDB.coordinate(for: "AKL")!, count: 64)
        XCTAssertEqual(pts.count, 64)
        XCTAssertEqual(pts.first!.latitude, 31.144, accuracy: 0.001)
        XCTAssertEqual(pts.last!.longitude, 174.792, accuracy: 0.001)
    }
}

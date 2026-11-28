import XCTest
@testable import FlightDesk

/// 飞常准真实返回（MU5101，2026-11-28 实测）里的附加字段
final class ExtraFieldsTests: XCTestCase {
    let raw: [String: Any] = [
        "FlightNo": "MU5101", "FlightDepcode": "SHA", "FlightArrcode": "PEK", "FlightState": "计划",
        "FlightDeptimePlanDate": "2026-11-29 08:00:00", "FlightArrtimePlanDate": "2026-11-29 10:15:00",
        "org_timezone": "28800", "dst_timezone": "28800",
        "AircraftNumber": "B32RF", "generic": "Airbus A321-251N neo ACF", "FlightYear": "0.5",
        "distance": "1178", "FlightDuration": "119", "LastCheckinTime": "2026-11-29 07:30:00",
        "EstimateBoardingStartTime": "", "FirstClassCheckinTable": "F", "BusinessCheckinTable": "F",
        "CheckDoor": "6、7号门", "DepStandGate": "262", "ArrStandGate": "", "DelayReason": "",
        "DepWeather": "晴||||16/10", "ArrWeather": "晴||||10/-1", "airlinetel": "95530",
        "DepAirportLat": "31.19779", "DepAirportLon": "121.33347", "StopFlag": "0",
    ]

    func testExtraFromRealResponse() throws {
        let f = try XCTUnwrap(VariFlightProvider.parseFlight(raw, fallbackDate: "2026-11-29"))
        XCTAssertEqual(f.registration, "B32RF")
        XCTAssertEqual(f.origin.latitude, 31.19779)
        let e = try XCTUnwrap(f.extra)
        XCTAssertEqual(e.aircraftName, "Airbus A321-251N neo ACF")
        XCTAssertEqual(e.aircraftAgeYears, 0.5)
        XCTAssertEqual(e.distanceKm, 1178)
        XCTAssertEqual(e.durationMinutes, 119)
        XCTAssertEqual(e.checkInClose, Date(timeIntervalSince1970: 1_795_908_600))   // 2026-11-28 23:30Z = 07:30 北京
        XCTAssertNil(e.boardingStart)
        XCTAssertEqual(e.premiumCheckIn, "F")
        XCTAssertEqual(e.entrance, "6、7号门")
        XCTAssertEqual(e.departureStand, "262")
        XCTAssertNil(e.arrivalStand)
        XCTAssertNil(e.stopover)
        XCTAssertEqual(e.departureWeather, AirportWeather(summary: "晴", tempHigh: "16", tempLow: "10"))
        XCTAssertEqual(e.arrivalWeather?.text, "晴 -1~10°C")
        XCTAssertEqual(e.airlinePhone, "95530")
    }

    /// 云端返回的 JSON（ISO 日期）能解出 extra
    func testDecodeCloudJSON() throws {
        let json = #"{"flightNo":"MU5101","date":"2026-11-29","origin":{"code":"SHA","latitude":31.19779,"longitude":121.33347},"destination":{"code":"PEK"},"departure":{"planned":"2026-11-29T00:00:00Z"},"arrival":{},"phase":"scheduled","shareCodes":[],"lastUpdated":"2026-11-28T12:00:00Z","isDemo":false,"raw":{},"extra":{"checkInClose":"2026-11-28T23:30:00Z","distanceKm":1178,"departureWeather":{"summary":"晴","tempHigh":"16","tempLow":"10"}}}"#
        let f = try CloudClient.decoder.decode(Flight.self, from: Data(json.utf8))
        XCTAssertEqual(f.extra?.distanceKm, 1178)
        XCTAssertEqual(f.extra?.checkInClose, Date(timeIntervalSince1970: 1_795_908_600))
        XCTAssertNotNil(f.origin.coordinate)
    }
}

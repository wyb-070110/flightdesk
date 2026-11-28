import XCTest
@testable import FlightDesk

final class FlightVisualTests: XCTestCase {
    private func flight(_ from: String, _ to: String) -> Flight {
        Flight(flightNo: "T1", date: "2026-11-28", origin: AirportRef(code: from), destination: AirportRef(code: to),
               departure: FlightTimes(), arrival: FlightTimes(), phase: .scheduled)
    }

    func testCategories() {
        XCTAssertEqual(flight("PVG", "PEK").category, .domestic)
        XCTAssertEqual(flight("AKL", "ZQN").category, .domestic)
        XCTAssertEqual(flight("PVG", "HKG").category, .regional)
        XCTAssertEqual(flight("TPE", "HKG").category, .regional)
        XCTAssertEqual(flight("PVG", "NRT").category, .international)
        XCTAssertEqual(flight("AKL", "SYD").category, .international)
        XCTAssertEqual(flight("PVG", "AKL").category, .intercontinental)
        XCTAssertEqual(flight("PEK", "LHR").category, .intercontinental)
        XCTAssertEqual(flight("SIN", "DXB").category, .international)   // 同为亚洲，约 5800 km
    }

    func testDistance() {
        let km = flight("PVG", "AKL").distanceKm ?? 0
        XCTAssertTrue((9000...9600).contains(km), "PVG-AKL 大圆约 9300 km，实际 \(km)")
    }

    func testSceneTime() {
        let tz = TimeZone(identifier: "Asia/Shanghai")!
        var cal = Calendar(identifier: .gregorian); cal.timeZone = tz
        func at(_ h: Int) -> Date { cal.date(from: DateComponents(year: 2026, month: 11, day: 28, hour: h, minute: 40))! }
        XCTAssertEqual(SceneTime.at(at(6), in: tz), .dawn)
        XCTAssertEqual(SceneTime.at(at(12), in: tz), .day)
        XCTAssertEqual(SceneTime.at(at(18), in: tz), .dusk)
        XCTAssertEqual(SceneTime.at(at(22), in: tz), .night)
        XCTAssertEqual(SceneTime.at(at(2), in: tz), .night)
    }

    func testVisualUsesDepartureLocalTimeAndDuration() {
        let tz = TimeZone(identifier: "Asia/Shanghai")!
        var cal = Calendar(identifier: .gregorian); cal.timeZone = tz
        var f = flight("PVG", "AKL")
        f.departure.planned = cal.date(from: DateComponents(year: 2026, month: 11, day: 28, hour: 22, minute: 40))
        f.arrival.planned = f.departure.planned!.addingTimeInterval(11.5 * 3600)
        let v = f.visual(at: f.departure.planned!.addingTimeInterval(-3600))
        XCTAssertEqual(v.sceneTime, .night)
        XCTAssertEqual(v.category, .intercontinental)
        XCTAssertEqual(v.durationMinutes, 690)
    }
}

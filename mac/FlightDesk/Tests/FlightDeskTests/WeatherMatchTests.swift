import XCTest
@testable import FlightDesk

final class WeatherMatchTests: XCTestCase {
    let tz = TimeZone(identifier: "Asia/Shanghai")!

    func testMatchesByDateString() {
        let today = Date()
        let days = (0..<3).map { WeatherDay(date: FlightStore.dayString(today.addingTimeInterval(Double($0) * 86400), tz), summary: "D\($0)") }
        XCTAssertEqual(FlightDetailView.forecast(for: today.addingTimeInterval(86400), tz: tz, in: days)?.summary, "D1")
        XCTAssertNil(FlightDetailView.forecast(for: today.addingTimeInterval(5 * 86400), tz: tz, in: days), "超出 3 天应为 nil")
    }

    func testFallsBackToOffsetWhenDatesUnparseable() {
        let days = ["今天", "明天", "后天"].map { WeatherDay(date: $0, summary: $0) }
        XCTAssertEqual(FlightDetailView.forecast(for: Date(), tz: tz, in: days)?.summary, "今天")
        XCTAssertEqual(FlightDetailView.forecast(for: Date().addingTimeInterval(2 * 86400), tz: tz, in: days)?.summary, "后天")
    }
}

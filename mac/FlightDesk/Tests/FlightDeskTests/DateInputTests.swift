import XCTest
@testable import FlightDesk

final class DateInputTests: XCTestCase {
    let cal = Calendar(identifier: .gregorian)
    let now = Calendar(identifier: .gregorian).date(from: DateComponents(year: 2026, month: 11, day: 28))!

    private func ymd(_ s: String) -> [Int]? {
        DateInput.parse(s, now: now, calendar: cal).map { d in [.year, .month, .day].map { cal.component($0, from: d) } }
    }

    func testFormats() {
        XCTAssertEqual(ymd("20261205"), [2026, 12, 5])
        XCTAssertEqual(ymd(" 2027-01-09 "), [2027, 1, 9])
        XCTAssertEqual(ymd("2026/12/5"), [2026, 12, 5])
        XCTAssertEqual(ymd("2026.12.05"), [2026, 12, 5])
        XCTAssertEqual(ymd("2026年12月5日"), [2026, 12, 5])
        XCTAssertEqual(ymd("1205"), [2026, 12, 5])     // 今年
        XCTAssertEqual(ymd("12-05"), [2026, 12, 5])
    }

    func testRejects() {
        XCTAssertNil(ymd("20260230"))   // 2 月没有 30 日
        XCTAssertNil(ymd("20261305"))   // 没有 13 月
        XCTAssertNil(ymd("202612"))
        XCTAssertNil(ymd("abc"))
        XCTAssertNil(ymd(""))
    }
}

import AppKit
import SwiftUI
import XCTest
@testable import FlightDesk

@MainActor
final class UIInteractionTests: XCTestCase {
    private func collectScrollViews(in view: NSView) -> [NSScrollView] {
        var result: [NSScrollView] = []
        if let sv = view as? NSScrollView {
            result.append(sv)
        }
        for sub in view.subviews {
            result.append(contentsOf: collectScrollViews(in: sub))
        }
        return result
    }

    private func click(in window: NSWindow, at winPoint: NSPoint) {
        guard let down = NSEvent.mouseEvent(
            with: .leftMouseDown,
            location: winPoint,
            modifierFlags: [],
            timestamp: ProcessInfo.processInfo.systemUptime,
            windowNumber: window.windowNumber,
            context: nil,
            eventNumber: 1,
            clickCount: 1,
            pressure: 1.0
        ), let up = NSEvent.mouseEvent(
            with: .leftMouseUp,
            location: winPoint,
            modifierFlags: [],
            timestamp: ProcessInfo.processInfo.systemUptime + 0.02,
            windowNumber: window.windowNumber,
            context: nil,
            eventNumber: 1,
            clickCount: 1,
            pressure: 0.0
        ) else { return }

        window.sendEvent(down)
        RunLoop.current.run(until: Date().addingTimeInterval(0.04))
        window.sendEvent(up)
        RunLoop.current.run(until: Date().addingTimeInterval(0.12))
    }

    func testDetailScrollAndSidebarHitBoxes() throws {
        let store = FlightStore.shared
        try XCTSkipUnless(store.upcoming.count >= 2, "Requires at least 2 watched flights in local store")

        var observedSelection: String?
        let window = NSWindow(
            contentRect: NSRect(x: 100, y: 100, width: 1140, height: 780),
            styleMask: [.titled, .closable, .resizable, .fullSizeContentView],
            backing: .buffered,
            defer: false
        )
        window.toolbarStyle = .unified
        let hosting = NSHostingView(
            rootView: ContentView(onSelectionChange: { observedSelection = $0 })
                .environment(store)
        )
        window.contentView = hosting
        window.makeKeyAndOrderFront(nil)

        RunLoop.current.run(until: Date().addingTimeInterval(0.4))
        hosting.layoutSubtreeIfNeeded()
        RunLoop.current.run(until: Date().addingTimeInterval(0.2))

        let scrollViews = collectScrollViews(in: window.contentView!)
        let detailSV = try XCTUnwrap(scrollViews.first { $0.convert($0.bounds, to: nil).width > 500 })
        let sidebarSV = try XCTUnwrap(scrollViews.first { $0 !== detailSV })

        // 1. Verify right detail ScrollView is constrained to window height and scrolls to bottom
        let detailClipH = detailSV.contentView.bounds.height
        let detailDocH = try XCTUnwrap(detailSV.documentView?.frame.height)
        XCTAssertLessThanOrEqual(detailClipH, 785, "Detail ScrollView viewport must fit window")
        XCTAssertGreaterThan(detailDocH, detailClipH + 200, "Detail content must be scrollable")

        detailSV.contentView.scroll(to: NSPoint(x: 0, y: detailDocH - detailClipH))
        detailSV.reflectScrolledClipView(detailSV.contentView)
        XCTAssertGreaterThan(detailSV.contentView.bounds.origin.y, 200, "Detail ScrollView must scroll to bottom")

        // 2. Scan click y-positions in empty right-middle space of sidebar (x = 235) and verify exact hit-box alignment!
        let sideTopWinY = sidebarSV.convert(sidebarSV.bounds, to: nil).maxY
        print("sidebarSV maxY in window coords = \(sideTopWinY) (fromTop = \(780 - sideTopWinY))")

        var hitMap: [(fromTop: Int, selected: String?)] = []
        for offsetFromSidebarTop in stride(from: 35, through: 395, by: 20) {
            let winY = sideTopWinY - CGFloat(offsetFromSidebarTop)
            click(in: window, at: NSPoint(x: 235, y: winY))
            let flightNo = observedSelection?.components(separatedBy: "-").first
            print("Click x=235 offsetFromSidebarTop=\(offsetFromSidebarTop) (winY=\(winY)) -> selected=\(flightNo ?? "nil")")
            hitMap.append((offsetFromSidebarTop, observedSelection))
        }

        let upcomingIDs = store.upcoming.prefix(4).map(\.id)
        for expectedID in upcomingIDs {
            XCTAssertTrue(
                hitMap.contains { $0.selected == expectedID },
                "Expected clicking empty card space at x=235 to hit and select \(expectedID)"
            )
        }

        window.orderOut(nil)
    }
}

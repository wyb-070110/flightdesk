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

    /// Captures the live window via screencapture and returns the vertical range (in points from window top)
    /// of the blue selected card highlight inside the left sidebar.
    private func renderedSelectedCardPtRange(window: NSWindow, tag: String) throws -> ClosedRange<Double> {
        let capPath = "/tmp/fd_verify_\(tag).png"
        let proc = Process()
        proc.executableURL = URL(fileURLWithPath: "/usr/sbin/screencapture")
        proc.arguments = ["-x", "-o", "-l", "\(window.windowNumber)", capPath]
        try proc.run()
        proc.waitUntilExit()

        let img = try XCTUnwrap(NSImage(contentsOfFile: capPath))
        let tiff = try XCTUnwrap(img.tiffRepresentation)
        let rep = try XCTUnwrap(NSBitmapImageRep(data: tiff))
        let scale = Double(rep.pixelsHigh) / Double(window.frame.height)
        // Sample at x = 22pt: inside sidebarCard (12pt horizontal padding -> x = 12..300),
        // and outside TransferBridgeStrip (12 + 22 = 34pt horizontal inset -> x = 34..278) so blue transfer strip never pollutes scan!
        let pxX = Int(22.0 * scale)

        var blueYs: [Double] = []
        for py in Int(45.0 * scale)..<Int(520.0 * scale) {
            if let c = rep.colorAt(x: pxX, y: py)?.usingColorSpace(.deviceRGB) {
                if c.blueComponent > 0.34 && (c.blueComponent - c.redComponent) > 0.12 {
                    blueYs.append(Double(py) / scale)
                }
            }
        }
        let minPt = try XCTUnwrap(blueYs.min(), "Should find rendered blue highlight for \(tag)")
        let maxPt = try XCTUnwrap(blueYs.max(), "Should find rendered blue highlight for \(tag)")
        return minPt...maxPt
    }

    func testPixelExactSidebarHitBoxesAndDetailScroll() throws {
        let store = FlightStore.shared
        try XCTSkipUnless(store.upcoming.count >= 4, "Requires 4 watched flights in local store")

        // Simulate real connected cloud state (no orange demo banner at top of sidebar!)
        let prevCloudURL = UserDefaults.standard.string(forKey: "cloudURL")
        UserDefaults.standard.set("https://flightdesk.example.workers.dev", forKey: "cloudURL")
        store.cloudURL = "https://flightdesk.example.workers.dev"
        defer {
            if let prevCloudURL {
                UserDefaults.standard.set(prevCloudURL, forKey: "cloudURL")
            } else {
                UserDefaults.standard.removeObject(forKey: "cloudURL")
            }
        }

        var currentSelectedID: String? = store.upcoming.first?.id
        let window = NSWindow(
            contentRect: NSRect(x: 180, y: 140, width: 1100, height: 760),
            styleMask: [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView],
            backing: .buffered,
            defer: false
        )
        let toolbar = NSToolbar(identifier: "VerifyToolbar")
        toolbar.displayMode = .iconOnly
        window.toolbar = toolbar
        window.toolbarStyle = .unified
        window.titleVisibility = .hidden

        let hosting = NSHostingView(
            rootView: ContentView(onSelectionChange: { currentSelectedID = $0 })
                .environment(store)
        )
        window.contentView = hosting
        window.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)

        RunLoop.current.run(until: Date().addingTimeInterval(0.45))
        hosting.layoutSubtreeIfNeeded()
        RunLoop.current.run(until: Date().addingTimeInterval(0.2))

        print("isUsingDemo in test = \(store.isUsingDemo)")

        // 1. Verify right detail ScrollView scrolls smoothly
        let scrollViews = collectScrollViews(in: window.contentView!)
        let detailSV = try XCTUnwrap(scrollViews.first { $0.convert($0.bounds, to: nil).width > 500 })
        let detailClipH = detailSV.contentView.bounds.height
        let detailDocH = try XCTUnwrap(detailSV.documentView?.frame.height)
        XCTAssertLessThanOrEqual(detailClipH, 765)
        XCTAssertGreaterThan(detailDocH, detailClipH + 200)
        detailSV.contentView.scroll(to: NSPoint(x: 0, y: detailDocH - detailClipH))
        detailSV.reflectScrolledClipView(detailSV.contentView)
        XCTAssertGreaterThan(detailSV.contentView.bounds.origin.y, 200)

        // 2. Measure Card 0 rendered pixel range when initially selected
        let f0 = store.upcoming[0]
        let f1 = store.upcoming[1]
        let f2 = store.upcoming[2]
        let f3 = store.upcoming[3]
        XCTAssertEqual(currentSelectedID, f0.id)

        let card0VisualRange = try renderedSelectedCardPtRange(window: window, tag: "card0")
        print("Card 0 (\(f0.flight.flightNo)) rendered visual Y from top: \(card0VisualRange)")

        // Scan clicks every 15pt from top=50 to top=460 and log exact alignment!
        for ptFromTop in stride(from: 50, through: 460, by: 15) {
            let winY = window.frame.height - CGFloat(ptFromTop)
            click(in: window, at: NSPoint(x: 235, y: winY))
            let code = currentSelectedID?.components(separatedBy: "-").first ?? "nil"
            print(String(format: "Click ptFromTop=%3d (winY=%5.1f) -> nowSelected=%@", ptFromTop, winY, code))
        }

        // Now select another card first (whichever sits 400pt down; cards are taller since the boarding-pass redesign),
        // then click near BOTH top edge (+10pt) and bottom edge (-10pt) of Card 0's visual pixels!
        click(in: window, at: NSPoint(x: 235, y: window.frame.height - 400))
        XCTAssertNotEqual(currentSelectedID, f0.id)
        _ = f3

        // Click near BOTTOM of Card 0: previously this wrongly hit Card 1 when shifted upward!
        let card0BottomClickFromTop = card0VisualRange.upperBound - 10.0
        click(in: window, at: NSPoint(x: 235, y: window.frame.height - CGFloat(card0BottomClickFromTop)))
        XCTAssertEqual(
            currentSelectedID, f0.id,
            "Clicking bottom of visual Card 0 (\(card0BottomClickFromTop)pt from top) MUST select \(f0.flight.flightNo), never \(f1.flight.flightNo)!"
        )

        // Select Card 2 and measure Card 1 by clicking ~65pt below Card 0's bottom (past 34pt transfer strip)
        let card1MidFromTop = card0VisualRange.upperBound + 34.0 + 36.0
        click(in: window, at: NSPoint(x: 235, y: window.frame.height - CGFloat(card1MidFromTop)))
        XCTAssertEqual(currentSelectedID, f1.id)
        let card1VisualRange = try renderedSelectedCardPtRange(window: window, tag: "card1")
        print("Card 1 (\(f1.flight.flightNo)) rendered visual Y from top: \(card1VisualRange)")

        // Switch away to Card 2, then verify BOTH top (+10pt) and bottom (-10pt) of Card 1's visual box hit Card 1!
        let card2MidFromTop = card1VisualRange.upperBound + 14.0 + 36.0
        click(in: window, at: NSPoint(x: 235, y: window.frame.height - CGFloat(card2MidFromTop)))
        XCTAssertEqual(currentSelectedID, f2.id)

        click(in: window, at: NSPoint(x: 235, y: window.frame.height - CGFloat(card1VisualRange.lowerBound + 10.0)))
        XCTAssertEqual(currentSelectedID, f1.id, "Top edge of visual Card 1 must select \(f1.flight.flightNo)")

        click(in: window, at: NSPoint(x: 235, y: window.frame.height - CGFloat(card2MidFromTop)))
        XCTAssertEqual(currentSelectedID, f2.id)

        click(in: window, at: NSPoint(x: 235, y: window.frame.height - CGFloat(card1VisualRange.upperBound - 10.0)))
        XCTAssertEqual(currentSelectedID, f1.id, "Bottom edge of visual Card 1 must select \(f1.flight.flightNo)")

        window.orderOut(nil)
    }
}

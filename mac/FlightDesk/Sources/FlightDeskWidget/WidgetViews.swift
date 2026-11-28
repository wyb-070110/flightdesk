import Foundation
import SwiftUI
import WidgetKit

// MARK: - Design Tokens & Visual Mapping

private enum WidgetPalette {
    static let textPrimary = Color.white
    static let textSecondary = Color(hex: 0xE2E8F0, alpha: 0.88)
    static let textTertiary = Color(hex: 0xCBD5E1, alpha: 0.68)
    static let textStrikethrough = Color(hex: 0x94A3B8, alpha: 0.65)
    static let textDelayHighlight = Color(hex: 0xFCD34D)
    static let textNextDay = Color(hex: 0xFDE68A, alpha: 0.95)

    static let rowGlass = Color(hex: 0x0B1224, alpha: 0.48)
    static let borderSubtle = Color.white.opacity(0.18)
    static let cancelledVeil = Color(hex: 0x272E3B, alpha: 0.72)
    static let cancelledTint = Color(hex: 0x64748B, alpha: 0.28)

    static func statusForeground(for phase: FlightPhase) -> Color {
        switch phase {
        case .scheduled, .unknown:
            return Color(hex: 0xE2E8F0)
        case .checkIn, .boarding, .boardingClosed:
            return Color(hex: 0x38BDF8)
        case .departed:
            return Color(hex: 0x34D399)
        case .arrived:
            return Color(hex: 0x4ADE80)
        case .delayed, .diverted, .returned:
            return Color(hex: 0xFBBF24)
        case .cancelled:
            return Color(hex: 0xF87171)
        }
    }

    static func statusBackground(for phase: FlightPhase) -> Color {
        switch phase {
        case .scheduled, .unknown:
            return Color(hex: 0x1E293B, alpha: 0.78)
        case .checkIn, .boarding, .boardingClosed:
            return Color(hex: 0x0C4A6E, alpha: 0.85)
        case .departed:
            return Color(hex: 0x064E3B, alpha: 0.85)
        case .arrived:
            return Color(hex: 0x14532D, alpha: 0.85)
        case .delayed, .diverted, .returned:
            return Color(hex: 0x78350F, alpha: 0.88)
        case .cancelled:
            return Color(hex: 0x7F1D1D, alpha: 0.90)
        }
    }

    static func categoryFill(for category: FlightCategory) -> Color {
        switch category {
        case .domestic: return Color(hex: 0x38BDF8, alpha: 0.28)
        case .regional: return Color(hex: 0x2DD4BF, alpha: 0.28)
        case .international: return Color(hex: 0xA78BFA, alpha: 0.30)
        case .intercontinental: return Color(hex: 0xF59E0B, alpha: 0.32)
        }
    }

    static func categoryBorder(for category: FlightCategory) -> Color {
        switch category {
        case .domestic: return Color(hex: 0x7DD3FC, alpha: 0.58)
        case .regional: return Color(hex: 0x5EEAD4, alpha: 0.58)
        case .international: return Color(hex: 0xC4B5FD, alpha: 0.58)
        case .intercontinental: return Color(hex: 0xFCD34D, alpha: 0.62)
        }
    }
}

private enum WidgetVisualRules {
    static func sceneName(for visual: FlightVisual) -> String {
        let haul: String
        switch visual.category {
        case .domestic, .regional:
            haul = "short"
        case .international, .intercontinental:
            haul = "long"
        }
        return "scene-\(visual.sceneTime.rawValue)-\(haul)"
    }

    static func planeName(for category: FlightCategory) -> String {
        switch category {
        case .domestic, .regional:
            return "plane-narrow"
        case .international, .intercontinental:
            return "plane-wide"
        }
    }

    static func statusIconName(for phase: FlightPhase) -> String {
        switch phase {
        case .scheduled, .unknown:
            return "status-ontime"
        case .checkIn, .boarding, .boardingClosed:
            return "status-boarding"
        case .departed:
            return "status-airborne"
        case .arrived:
            return "status-landed"
        case .delayed, .diverted, .returned:
            return "status-delayed"
        case .cancelled:
            return "status-cancelled"
        }
    }

    static func statusDisplayText(for flight: Flight) -> String {
        if flight.phase == .departed {
            return "飞行中"
        }
        return flight.phase.label
    }

    static func effectiveDelayMinutes(for flight: Flight) -> Int? {
        if let depDelay = flight.departureDelayMinutes, depDelay > 0 {
            return depDelay
        }
        if let arrDelay = flight.arrivalDelayMinutes, arrDelay > 0 {
            return arrDelay
        }
        return nil
    }

    static func isDelayed(_ flight: Flight) -> Bool {
        if flight.phase == .delayed { return true }
        if let mins = flight.departureDelayMinutes, mins >= 15 { return true }
        return false
    }
}

// MARK: - Formatting Helpers

private enum WidgetFormatter {
    static func hhmm(_ date: Date?, in timeZone: TimeZone) -> String {
        guard let date else { return "--:--" }
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = timeZone
        formatter.dateFormat = "HH:mm"
        return formatter.string(from: date)
    }

    static func dayOffset(
        from base: Date?,
        baseTZ: TimeZone,
        to target: Date?,
        targetTZ: TimeZone
    ) -> Int {
        guard let base, let target else { return 0 }
        var baseCal = Calendar(identifier: .gregorian)
        baseCal.timeZone = baseTZ
        var targetCal = Calendar(identifier: .gregorian)
        targetCal.timeZone = targetTZ

        let b = baseCal.dateComponents([.year, .month, .day], from: base)
        let t = targetCal.dateComponents([.year, .month, .day], from: target)

        var utcCal = Calendar(identifier: .gregorian)
        utcCal.timeZone = TimeZone(secondsFromGMT: 0)!
        guard let bDay = utcCal.date(from: b), let tDay = utcCal.date(from: t) else {
            return 0
        }
        return utcCal.dateComponents([.day], from: bDay, to: tDay).day ?? 0
    }

    static func durationText(minutes: Int?) -> String? {
        guard let minutes, minutes > 0 else { return nil }
        let hours = minutes / 60
        let mins = minutes % 60
        if hours > 0 && mins > 0 {
            return "\(hours)h\(String(format: "%02d", mins))m"
        } else if hours > 0 {
            return "\(hours)h"
        } else {
            return "\(mins)m"
        }
    }

    static func timeZoneDiffText(origin: TimeZone, destination: TimeZone, at date: Date) -> String? {
        let diffSeconds = destination.secondsFromGMT(for: date) - origin.secondsFromGMT(for: date)
        guard diffSeconds != 0 else { return nil }
        let sign = diffSeconds > 0 ? "+" : "-"
        let absSeconds = abs(diffSeconds)
        let wholeHours = absSeconds / 3600
        let remainderMinutes = (absSeconds % 3600) / 60
        if remainderMinutes == 0 {
            return "\(sign)\(wholeHours)h"
        } else {
            let decimal = Double(absSeconds) / 3600.0
            return String(format: "%@%.1fh", sign, decimal)
        }
    }

    static func airportSublabel(_ airport: AirportRef) -> String {
        if let terminal = airport.terminal, !terminal.isEmpty {
            return "\(airport.displayName) \(terminal)"
        }
        return airport.displayName
    }
}

private extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(red: r, green: g, blue: b, opacity: alpha)
    }
}

// MARK: - SceneBackground (Required Contract)

struct SceneBackground: View {
    let entry: FlightEntry
    @Environment(\.widgetRenderingMode) private var renderingMode

    init(entry: FlightEntry) {
        self.entry = entry
    }

    var body: some View {
        if renderingMode == .fullColor {
            let flight = entry.next?.flight
            let sceneName: String = {
                guard let flight else { return "scene-night-short" }
                return WidgetVisualRules.sceneName(for: flight.visual(at: entry.date))
            }()
            let isCancelled = flight?.phase == .cancelled

            GeometryReader { geo in
                ZStack(alignment: .top) {
                    WidgetAsset.image(sceneName)
                        .scaledToFill()
                        .frame(width: geo.size.width, height: geo.size.height)
                        .clipped()
                        .saturation(isCancelled ? 0.12 : 1.0)

                    // Subtle top scrim so background stars/decorations never obscure header text
                    // 位图背景比矢量亮，顶部标题带和底部时间带各压一层暗色，保证白字对比度
                    LinearGradient(
                        colors: [
                            Color.black.opacity(0.45),
                            Color.black.opacity(0.18),
                            Color.clear
                        ],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .frame(height: 60)

                    VStack(spacing: 0) {
                        Spacer(minLength: 0)
                        LinearGradient(
                            colors: [Color.clear, Color.black.opacity(0.22), Color.black.opacity(0.5)],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .frame(height: min(80, geo.size.height * 0.45))
                    }

                    if isCancelled {
                        WidgetPalette.cancelledVeil
                        WidgetPalette.cancelledTint
                    }
                }
            }
        } else {
            Color.clear
        }
    }
}

// MARK: - SmallView (Required Contract: 170 x 170)

struct SmallView: View {
    let w: WatchedFlight
    let now: Date
    @Environment(\.widgetRenderingMode) private var renderingMode

    init(w: WatchedFlight, now: Date) {
        self.w = w
        self.now = now
    }

    private var isFullColor: Bool { renderingMode == .fullColor }

    var body: some View {
        let flight = w.flight
        let visual = flight.visual(at: now)
        let isDelayed = WidgetVisualRules.isDelayed(flight)
        let delayMins = WidgetVisualRules.effectiveDelayMinutes(for: flight)
        let isCancelled = flight.phase == .cancelled

        VStack(alignment: .leading, spacing: 0) {
            // Top bar: flight number + category pill
            HStack(alignment: .center, spacing: 4) {
                Text(flight.flightNo)
                    .font(.system(size: 12, weight: .bold, design: .rounded))
                    .monospacedDigit()
                    .foregroundStyle(WidgetPalette.textPrimary)
                    .strikethrough(isCancelled, color: WidgetPalette.statusForeground(for: .cancelled))
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                    .shadow(color: isFullColor ? .black.opacity(0.6) : .clear, radius: 2, x: 0, y: 1)

                Spacer(minLength: 2)

                CategoryCapsule(category: visual.category, isFullColor: isFullColor, compact: true)
                    .fixedSize(horizontal: true, vertical: false)
            }

            // Second row: status badge (+ delay minutes if delayed)
            HStack(spacing: 4) {
                StatusBadge(flight: flight, isFullColor: isFullColor, compact: true)
                    .fixedSize(horizontal: true, vertical: false)
                if isDelayed, let delayMins, delayMins > 0 {
                    Text("晚\(delayMins)分")
                        .font(.system(size: 10, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(WidgetPalette.textDelayHighlight)
                        .widgetAccentable()
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .shadow(color: isFullColor ? .black.opacity(0.6) : .clear, radius: 2, x: 0, y: 1)
                }
            }
            .padding(.top, 5)

            Spacer(minLength: 4)

            // Center focal route: ORG --plane-- DST
            HStack(alignment: .center, spacing: 4) {
                Text(flight.origin.code)
                    .font(.system(size: 18, weight: .bold, design: .rounded))
                    .foregroundStyle(WidgetPalette.textPrimary)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                    .shadow(color: isFullColor ? .black.opacity(0.5) : .clear, radius: 2, x: 0, y: 1)

                FlightRouteTrack(
                    flight: flight,
                    category: visual.category,
                    now: now,
                    compact: true,
                    isFullColor: isFullColor
                )

                Text(flight.destination.code)
                    .font(.system(size: 18, weight: .bold, design: .rounded))
                    .foregroundStyle(WidgetPalette.textPrimary)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                    .shadow(color: isFullColor ? .black.opacity(0.5) : .clear, radius: 2, x: 0, y: 1)
            }

            // Intercontinental quick tag (duration & tz diff) when applicable
            if visual.category == .intercontinental {
                IntercontinentalMetaLine(flight: flight, visual: visual, now: now, compact: true)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.top, 2)
            }

            Spacer(minLength: 4)

            // Bottom time block
            SmallTimeBlock(flight: flight, now: now, isDelayed: isDelayed)

            // Footer meta: gate / baggage / countdown
            SmallFooterLine(flight: flight, now: now)
                .padding(.top, 3)
        }
        .foregroundStyle(WidgetPalette.textPrimary)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

// MARK: - MediumView (Required Contract: 364 x 170)

struct MediumView: View {
    let w: WatchedFlight
    let now: Date
    @Environment(\.widgetRenderingMode) private var renderingMode

    init(w: WatchedFlight, now: Date) {
        self.w = w
        self.now = now
    }

    var body: some View {
        HeroFlightCard(
            flight: w.flight,
            now: now,
            isFullColor: renderingMode == .fullColor,
            showExtendedFooter: false
        )
    }
}

// MARK: - LargeView (Required Contract: 364 x 382)

struct LargeView: View {
    let flights: [WatchedFlight]
    let now: Date
    @Environment(\.widgetRenderingMode) private var renderingMode

    init(flights: [WatchedFlight], now: Date) {
        self.flights = flights
        self.now = now
    }

    private var isFullColor: Bool { renderingMode == .fullColor }

    var body: some View {
        if let primary = flights.first {
            let others = Array(flights.dropFirst().prefix(3))

            VStack(alignment: .leading, spacing: 10) {
                HeroFlightCard(
                    flight: primary.flight,
                    now: now,
                    isFullColor: isFullColor,
                    showExtendedFooter: true
                )
                .frame(maxHeight: others.isEmpty ? .infinity : 168)

                Rectangle()
                    .fill(WidgetPalette.borderSubtle)
                    .frame(height: 0.75)

                if others.isEmpty {
                    SingleFlightDetailPanel(flight: primary.flight, now: now, isFullColor: isFullColor)
                } else {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("其他关注航班")
                                .font(.system(size: 10, weight: .semibold))
                                .foregroundStyle(WidgetPalette.textTertiary)
                            Spacer()
                            Text("共 \(flights.count) 班")
                                .font(.system(size: 10, weight: .medium))
                                .monospacedDigit()
                                .foregroundStyle(WidgetPalette.textTertiary)
                        }

                        VStack(spacing: 6) {
                            ForEach(others) { item in
                                CompactFlightRow(
                                    flight: item.flight,
                                    now: now,
                                    isFullColor: isFullColor
                                )
                            }
                        }
                    }
                }
            }
            .foregroundStyle(WidgetPalette.textPrimary)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        } else {
            EmptyStateView(hasSnapshot: true)
        }
    }
}

// MARK: - EmptyStateView (Required Contract)

struct EmptyStateView: View {
    let hasSnapshot: Bool

    init(hasSnapshot: Bool) {
        self.hasSnapshot = hasSnapshot
    }

    var body: some View {
        VStack(spacing: 8) {
            WidgetAsset.image("plane-wide")
                .renderingMode(.template)
                .scaledToFit()
                .frame(height: 18)
                .foregroundStyle(WidgetPalette.textPrimary.opacity(0.9))
                .widgetAccentable()

            Text(hasSnapshot ? "暂无关注航班" : "正在同步航班")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(WidgetPalette.textPrimary)

            Text(hasSnapshot ? "在 FlightDesk 中添加航班" : "打开 FlightDesk 以刷新数据")
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(WidgetPalette.textSecondary)
                .multilineTextAlignment(.center)
                .lineLimit(2)
        }
        .padding(.horizontal, 8)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

// MARK: - Shared Hero Card (Used by MediumView & Top of LargeView)

private struct HeroFlightCard: View {
    let flight: Flight
    let now: Date
    let isFullColor: Bool
    let showExtendedFooter: Bool

    var body: some View {
        let visual = flight.visual(at: now)
        let isDelayed = WidgetVisualRules.isDelayed(flight)
        let delayMins = WidgetVisualRules.effectiveDelayMinutes(for: flight)
        let isCancelled = flight.phase == .cancelled

        VStack(alignment: .leading, spacing: 0) {
            // Row 1: FlightNo + Airline + Category | Status Badge (+ delay mins)
            HStack(alignment: .center, spacing: 6) {
                Text(flight.flightNo)
                    .font(.system(size: 13, weight: .bold, design: .rounded))
                    .monospacedDigit()
                    .foregroundStyle(WidgetPalette.textPrimary)
                    .strikethrough(isCancelled, color: WidgetPalette.statusForeground(for: .cancelled))
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                    .shadow(color: isFullColor ? .black.opacity(0.6) : .clear, radius: 2, x: 0, y: 1)

                if let airline = flight.airline, !airline.isEmpty {
                    Text(airline)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(WidgetPalette.textSecondary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                        .shadow(color: isFullColor ? .black.opacity(0.55) : .clear, radius: 2, x: 0, y: 1)
                }

                CategoryCapsule(category: visual.category, isFullColor: isFullColor, compact: false)
                    .fixedSize(horizontal: true, vertical: false)

                Spacer(minLength: 4)

                HStack(spacing: 5) {
                    if isDelayed, let delayMins, delayMins > 0 {
                        Text("晚 \(delayMins) 分")
                            .font(.system(size: 11, weight: .bold))
                            .monospacedDigit()
                            .foregroundStyle(WidgetPalette.textDelayHighlight)
                            .widgetAccentable()
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .shadow(color: isFullColor ? .black.opacity(0.6) : .clear, radius: 2, x: 0, y: 1)
                    }
                    StatusBadge(flight: flight, isFullColor: isFullColor, compact: false)
                        .fixedSize(horizontal: true, vertical: false)
                }
                .layoutPriority(1)
            }

            Spacer(minLength: 6)

            // Row 2: IATA codes & progress route track
            HStack(alignment: .center, spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(flight.origin.code)
                        .font(.system(size: 24, weight: .bold, design: .rounded))
                        .foregroundStyle(WidgetPalette.textPrimary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .shadow(color: isFullColor ? .black.opacity(0.5) : .clear, radius: 2, x: 0, y: 1)

                    Text(WidgetFormatter.airportSublabel(flight.origin))
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(WidgetPalette.textSecondary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.85)
                }
                .layoutPriority(1)

                VStack(spacing: 4) {
                    FlightRouteTrack(
                        flight: flight,
                        category: visual.category,
                        now: now,
                        compact: false,
                        isFullColor: isFullColor
                    )

                    if visual.category == .intercontinental {
                        IntercontinentalMetaLine(flight: flight, visual: visual, now: now, compact: false)
                    } else if flight.phase == .departed {
                        let pct = Int((flight.progress(at: now) * 100).rounded())
                        Text("已飞 \(pct)%")
                            .font(.system(size: 10, weight: .semibold))
                            .monospacedDigit()
                            .foregroundStyle(WidgetPalette.textSecondary)
                            .lineLimit(1)
                    } else if let duration = WidgetFormatter.durationText(minutes: visual.durationMinutes) {
                        Text(duration)
                            .font(.system(size: 10, weight: .medium))
                            .monospacedDigit()
                            .foregroundStyle(WidgetPalette.textTertiary)
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity)

                VStack(alignment: .trailing, spacing: 2) {
                    Text(flight.destination.code)
                        .font(.system(size: 24, weight: .bold, design: .rounded))
                        .foregroundStyle(WidgetPalette.textPrimary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .shadow(color: isFullColor ? .black.opacity(0.5) : .clear, radius: 2, x: 0, y: 1)

                    Text(WidgetFormatter.airportSublabel(flight.destination))
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(WidgetPalette.textSecondary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.85)
                }
                .layoutPriority(1)
            }

            Spacer(minLength: 6)

            // Row 3: Departure time | Center live meta/countdown | Arrival time
            HStack(alignment: .lastTextBaseline, spacing: 6) {
                TimeDisplayView(
                    times: flight.departure,
                    timeZone: flight.origin.timeZone,
                    referenceBase: flight.departure.planned,
                    referenceTZ: flight.origin.timeZone,
                    isDelayed: isDelayed,
                    showPlannedStrikethrough: isDelayed,
                    isCancelled: isCancelled,
                    alignment: .leading
                )
                .layoutPriority(2)

                Spacer(minLength: 4)

                CenterStatusMeta(
                    flight: flight,
                    now: now,
                    isDelayed: isDelayed,
                    showExtended: showExtendedFooter
                )
                .layoutPriority(1)

                Spacer(minLength: 4)

                TimeDisplayView(
                    times: flight.arrival,
                    timeZone: flight.destination.timeZone,
                    referenceBase: flight.departure.best ?? flight.departure.planned,
                    referenceTZ: flight.origin.timeZone,
                    isDelayed: isDelayed && flight.arrival.planned != flight.arrival.best,
                    showPlannedStrikethrough: false,
                    isCancelled: isCancelled,
                    alignment: .trailing
                )
                .layoutPriority(2)
            }
        }
        .foregroundStyle(WidgetPalette.textPrimary)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

// MARK: - Subcomponents

private struct CategoryCapsule: View {
    let category: FlightCategory
    let isFullColor: Bool
    let compact: Bool

    var body: some View {
        Text(category.label)
            .font(.system(size: compact ? 9.5 : 10, weight: .bold))
            .foregroundStyle(WidgetPalette.textPrimary)
            .padding(.horizontal, compact ? 5 : 6)
            .padding(.vertical, compact ? 1.5 : 2)
            .background(
                Capsule()
                    .fill(isFullColor ? WidgetPalette.categoryFill(for: category) : Color.white.opacity(0.08))
            )
            .overlay(
                Capsule()
                    .strokeBorder(
                        isFullColor ? WidgetPalette.categoryBorder(for: category) : Color.white.opacity(0.45),
                        lineWidth: 0.8
                    )
            )
            .widgetAccentable()
    }
}

private struct StatusBadge: View {
    let flight: Flight
    let isFullColor: Bool
    let compact: Bool

    var body: some View {
        let fg = WidgetPalette.statusForeground(for: flight.phase)
        let bg = WidgetPalette.statusBackground(for: flight.phase)
        let iconName = WidgetVisualRules.statusIconName(for: flight.phase)
        let label = WidgetVisualRules.statusDisplayText(for: flight)

        HStack(spacing: 3.5) {
            WidgetAsset.image(iconName)
                .renderingMode(.template)
                .scaledToFit()
                .frame(width: compact ? 10 : 11, height: compact ? 10 : 11)
                .foregroundStyle(isFullColor ? fg : WidgetPalette.textPrimary)

            Text(label)
                .font(.system(size: compact ? 10 : 10.5, weight: .semibold))
                .foregroundStyle(isFullColor ? fg : WidgetPalette.textPrimary)
                .lineLimit(1)
        }
        .padding(.horizontal, compact ? 6 : 7)
        .padding(.vertical, compact ? 2 : 2.5)
        .background(
            Capsule()
                .fill(isFullColor ? bg : Color.white.opacity(0.10))
        )
        .overlay(
            Capsule()
                .strokeBorder(
                    isFullColor ? fg.opacity(0.42) : Color.white.opacity(0.5),
                    lineWidth: 0.75
                )
        )
        .widgetAccentable()
    }
}

private struct FlightRouteTrack: View {
    let flight: Flight
    let category: FlightCategory
    let now: Date
    let compact: Bool
    let isFullColor: Bool

    private var normalizedPosition: Double {
        switch flight.phase {
        case .departed:
            return min(0.92, max(0.08, flight.progress(at: now)))
        case .arrived:
            return 0.92
        case .cancelled:
            return 0.50
        default:
            return 0.14
        }
    }

    var body: some View {
        let planeName = WidgetVisualRules.planeName(for: category)
        let planeWidth: CGFloat = compact ? 22 : (category == .international || category == .intercontinental ? 32 : 28)
        let planeHeight: CGFloat = compact ? 9 : 13
        let pos = normalizedPosition
        let isCancelled = flight.phase == .cancelled

        GeometryReader { geo in
            let w = max(geo.size.width, planeWidth)
            let cy = geo.size.height / 2
            let planeX = CGFloat(pos) * (w - planeWidth) + planeWidth / 2
            let accent = isFullColor ? WidgetPalette.statusForeground(for: flight.phase) : Color.white

            ZStack(alignment: .leading) {
                // Remaining dashed track
                Path { path in
                    path.move(to: CGPoint(x: 0, y: cy))
                    path.addLine(to: CGPoint(x: w, y: cy))
                }
                .stroke(
                    Color.white.opacity(isCancelled ? 0.22 : 0.35),
                    style: StrokeStyle(lineWidth: 1.3, lineCap: .round, dash: [3, 3])
                )

                // Completed solid track
                if !isCancelled && (flight.phase == .departed || flight.phase == .arrived) {
                    Path { path in
                        path.move(to: CGPoint(x: 0, y: cy))
                        path.addLine(to: CGPoint(x: planeX, y: cy))
                    }
                    .stroke(accent, style: StrokeStyle(lineWidth: 1.8, lineCap: .round))
                    .widgetAccentable()
                }

                // Origin & destination dots
                Circle()
                    .fill(Color.white.opacity(0.85))
                    .frame(width: 4, height: 4)
                    .position(x: 2, y: cy)

                Circle()
                    .fill(flight.phase == .arrived ? accent : Color.white.opacity(0.65))
                    .frame(width: 4, height: 4)
                    .position(x: w - 2, y: cy)

                // Aircraft silhouette
                WidgetAsset.image(planeName)
                    .renderingMode(.template)
                    .scaledToFit()
                    .frame(width: planeWidth, height: planeHeight)
                    .foregroundStyle(isCancelled ? Color.white.opacity(0.40) : Color.white)
                    .position(x: planeX, y: cy)
                    .widgetAccentable()
            }
        }
        .frame(height: compact ? 14 : 18)
    }
}

private struct IntercontinentalMetaLine: View {
    let flight: Flight
    let visual: FlightVisual
    let now: Date
    let compact: Bool

    var body: some View {
        let dur = WidgetFormatter.durationText(minutes: visual.durationMinutes)
        let ref = flight.departure.best ?? now
        let tzDiff = WidgetFormatter.timeZoneDiffText(
            origin: flight.origin.timeZone,
            destination: flight.destination.timeZone,
            at: ref
        )

        HStack(spacing: 4) {
            if let dur {
                Text(dur)
            }
            if dur != nil && tzDiff != nil {
                Text("·")
            }
            if let tzDiff {
                Text(tzDiff)
                    .foregroundStyle(WidgetPalette.textNextDay)
            }
        }
        .font(.system(size: compact ? 9.5 : 10.5, weight: .semibold))
        .monospacedDigit()
        .foregroundStyle(WidgetPalette.textSecondary)
        .lineLimit(1)
    }
}

private struct TimeDisplayView: View {
    let times: FlightTimes
    let timeZone: TimeZone
    let referenceBase: Date?
    let referenceTZ: TimeZone
    let isDelayed: Bool
    let showPlannedStrikethrough: Bool
    let isCancelled: Bool
    let alignment: HorizontalAlignment

    var body: some View {
        let best = times.best
        let planned = times.planned
        let hasPlannedChange = planned != nil && best != nil && planned != best
        let showStrikethrough = showPlannedStrikethrough && hasPlannedChange
        let highlightDelayed = isDelayed && hasPlannedChange
        let dayOff = WidgetFormatter.dayOffset(
            from: referenceBase,
            baseTZ: referenceTZ,
            to: best,
            targetTZ: timeZone
        )

        HStack(alignment: .firstTextBaseline, spacing: 4) {
            if showStrikethrough, alignment == .leading {
                Text(WidgetFormatter.hhmm(planned, in: timeZone))
                    .font(.system(size: 12, weight: .medium))
                    .monospacedDigit()
                    .strikethrough(true, color: WidgetPalette.textStrikethrough)
                    .foregroundStyle(WidgetPalette.textStrikethrough)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
            }

            HStack(alignment: .top, spacing: 1) {
                Text(WidgetFormatter.hhmm(best, in: timeZone))
                    .font(.system(size: 19, weight: .semibold))
                    .monospacedDigit()
                    .strikethrough(isCancelled, color: WidgetPalette.textStrikethrough)
                    .foregroundStyle(
                        highlightDelayed
                            ? WidgetPalette.textDelayHighlight
                            : (isCancelled ? WidgetPalette.textTertiary : WidgetPalette.textPrimary)
                    )
                    .widgetAccentable(highlightDelayed)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)

                if dayOff > 0 {
                    Text("+\(dayOff)")
                        .font(.system(size: 9.5, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(WidgetPalette.textNextDay)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }
            }
            .fixedSize(horizontal: true, vertical: false)

            if showStrikethrough, alignment == .trailing {
                Text(WidgetFormatter.hhmm(planned, in: timeZone))
                    .font(.system(size: 12, weight: .medium))
                    .monospacedDigit()
                    .strikethrough(true, color: WidgetPalette.textStrikethrough)
                    .foregroundStyle(WidgetPalette.textStrikethrough)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
            }
        }
        .fixedSize(horizontal: true, vertical: false)
    }
}

private struct SmallTimeBlock: View {
    let flight: Flight
    let now: Date
    let isDelayed: Bool

    var body: some View {
        let isCancelled = flight.phase == .cancelled
        let depPlanned = flight.departure.planned
        let depBest = flight.departure.best
        let arrBest = flight.arrival.best
        let showDepStrike = isDelayed && depPlanned != nil && depBest != nil && depPlanned != depBest
        let arrDayOff = WidgetFormatter.dayOffset(
            from: depBest ?? depPlanned,
            baseTZ: flight.origin.timeZone,
            to: arrBest,
            targetTZ: flight.destination.timeZone
        )

        if showDepStrike {
            HStack(alignment: .firstTextBaseline, spacing: 3) {
                Text(WidgetFormatter.hhmm(depPlanned, in: flight.origin.timeZone))
                    .font(.system(size: 10, weight: .medium))
                    .monospacedDigit()
                    .strikethrough(true, color: WidgetPalette.textStrikethrough)
                    .foregroundStyle(WidgetPalette.textStrikethrough)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)

                Text(WidgetFormatter.hhmm(depBest, in: flight.origin.timeZone))
                    .font(.system(size: 14, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(WidgetPalette.textDelayHighlight)
                    .widgetAccentable()
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)

                Spacer(minLength: 2)

                HStack(alignment: .top, spacing: 1) {
                    Text(WidgetFormatter.hhmm(arrBest, in: flight.destination.timeZone))
                        .font(.system(size: 12.5, weight: .medium))
                        .monospacedDigit()
                        .foregroundStyle(WidgetPalette.textSecondary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                    if arrDayOff > 0 {
                        Text("+\(arrDayOff)")
                            .font(.system(size: 8.5, weight: .bold))
                            .monospacedDigit()
                            .foregroundStyle(WidgetPalette.textNextDay)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                    }
                }
                .fixedSize(horizontal: true, vertical: false)
            }
        } else {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text(WidgetFormatter.hhmm(depBest, in: flight.origin.timeZone))
                    .font(.system(size: 15, weight: .semibold))
                    .monospacedDigit()
                    .strikethrough(isCancelled, color: WidgetPalette.textStrikethrough)
                    .foregroundStyle(isCancelled ? WidgetPalette.textTertiary : WidgetPalette.textPrimary)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)

                Text("→")
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(WidgetPalette.textTertiary)
                    .fixedSize(horizontal: true, vertical: false)

                HStack(alignment: .top, spacing: 1) {
                    Text(WidgetFormatter.hhmm(arrBest, in: flight.destination.timeZone))
                        .font(.system(size: 15, weight: .semibold))
                        .monospacedDigit()
                        .strikethrough(isCancelled, color: WidgetPalette.textStrikethrough)
                        .foregroundStyle(isCancelled ? WidgetPalette.textTertiary : WidgetPalette.textPrimary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                    if arrDayOff > 0 {
                        Text("+\(arrDayOff)")
                            .font(.system(size: 9, weight: .bold))
                            .monospacedDigit()
                            .foregroundStyle(WidgetPalette.textNextDay)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                    }
                }
                .fixedSize(horizontal: true, vertical: false)
            }
        }
    }
}

private struct SmallFooterLine: View {
    let flight: Flight
    let now: Date

    var body: some View {
        Group {
            if flight.phase == .cancelled {
                Text("航班已取消")
                    .foregroundStyle(WidgetPalette.statusForeground(for: .cancelled))
            } else if flight.phase == .arrived {
                if let bag = flight.baggageClaim, !bag.isEmpty {
                    Text("行李转盘 \(bag)")
                } else {
                    Text("已抵达 \(flight.destination.displayName)")
                }
            } else if flight.phase == .departed {
                if let arr = flight.arrival.best, arr > now {
                    HStack(spacing: 3) {
                        Text("距落地")
                        Text(arr, style: .relative)
                            .monospacedDigit()
                    }
                } else {
                    Text("正在飞往 \(flight.destination.displayName)")
                }
            } else {
                if let gate = flight.boardingGate, !gate.isEmpty {
                    HStack(spacing: 3) {
                        Text("登机口 \(gate)")
                        if let dep = flight.departure.best, dep > now {
                            Text("·")
                            Text(dep, style: .relative)
                                .monospacedDigit()
                        }
                    }
                } else if let dep = flight.departure.best, dep > now {
                    HStack(spacing: 3) {
                        Text("距起飞")
                        Text(dep, style: .relative)
                            .monospacedDigit()
                    }
                } else if let counters = flight.checkInCounters, !counters.isEmpty {
                    Text("值机 \(counters)")
                } else {
                    Text("\(flight.origin.displayName) → \(flight.destination.displayName)")
                }
            }
        }
        .font(.system(size: 10.5, weight: .medium))
        .foregroundStyle(WidgetPalette.textSecondary)
        .lineLimit(1)
        .minimumScaleFactor(0.8)
    }
}

private struct CenterStatusMeta: View {
    let flight: Flight
    let now: Date
    let isDelayed: Bool
    let showExtended: Bool

    var body: some View {
        Group {
            if flight.phase == .cancelled {
                Text("航班已取消")
                    .foregroundStyle(WidgetPalette.statusForeground(for: .cancelled))
            } else if flight.phase == .arrived {
                if let bag = flight.baggageClaim, !bag.isEmpty {
                    Text("行李转盘 \(bag)")
                        .foregroundStyle(WidgetPalette.statusForeground(for: .arrived))
                } else {
                    Text("已到达 \(flight.destination.displayName)")
                }
            } else if flight.phase == .departed {
                if let arr = flight.arrival.best, arr > now {
                    HStack(spacing: 3) {
                        Text("剩余")
                        Text(arr, style: .relative)
                            .monospacedDigit()
                    }
                } else {
                    Text("即将降落")
                }
            } else if isDelayed {
                // Delayed row already shows original + new departure time; omit check-in counters to prevent truncation
                if let dep = flight.departure.best, dep > now {
                    HStack(spacing: 3) {
                        Text("距起飞")
                        Text(dep, style: .relative)
                            .monospacedDigit()
                    }
                } else if let gate = flight.boardingGate, !gate.isEmpty {
                    Text("登机口 \(gate)")
                        .foregroundStyle(WidgetPalette.textPrimary)
                }
            } else {
                HStack(spacing: 4) {
                    if let gate = flight.boardingGate, !gate.isEmpty {
                        Text("登机口 \(gate)")
                            .foregroundStyle(WidgetPalette.textPrimary)
                    } else if let counters = flight.checkInCounters, !counters.isEmpty {
                        Text("值机 \(counters)")
                    }

                    if let dep = flight.departure.best, dep > now {
                        if (flight.boardingGate != nil && !(flight.boardingGate?.isEmpty ?? true))
                            || (flight.checkInCounters != nil && !(flight.checkInCounters?.isEmpty ?? true)) {
                            Text("·")
                        }
                        Text(dep, style: .relative)
                            .monospacedDigit()
                    }
                }
            }
        }
        .font(.system(size: showExtended ? 11.5 : 11, weight: .medium))
        .foregroundStyle(WidgetPalette.textSecondary)
        .lineLimit(1)
        .minimumScaleFactor(0.8)
    }
}

// MARK: - Large View Secondary Rows & Single-Flight Footer

private struct CompactFlightRow: View {
    let flight: Flight
    let now: Date
    let isFullColor: Bool

    var body: some View {
        let visual = flight.visual(at: now)
        let sceneName = WidgetVisualRules.sceneName(for: visual)
        let statusIcon = WidgetVisualRules.statusIconName(for: flight.phase)
        let statusColor = WidgetPalette.statusForeground(for: flight.phase)
        let isDelayed = WidgetVisualRules.isDelayed(flight)
        let delayMins = WidgetVisualRules.effectiveDelayMinutes(for: flight)
        let isCancelled = flight.phase == .cancelled
        let depTime = WidgetFormatter.hhmm(flight.departure.best, in: flight.origin.timeZone)
        let depDayOff = WidgetFormatter.dayOffset(
            from: flight.departure.planned,
            baseTZ: flight.origin.timeZone,
            to: flight.departure.best,
            targetTZ: flight.origin.timeZone
        )

        HStack(spacing: 9) {
            // Mini sky scene thumbnail
            ZStack {
                if isFullColor {
                    WidgetAsset.image(sceneName)
                        .scaledToFill()
                        .frame(width: 34, height: 34)
                        .clipped()
                        .saturation(isCancelled ? 0.12 : 1.0)
                    if isCancelled {
                        WidgetPalette.cancelledVeil
                    }
                } else {
                    Color.white.opacity(0.08)
                        .frame(width: 34, height: 34)
                }

                WidgetAsset.image(statusIcon)
                    .renderingMode(.template)
                    .scaledToFit()
                    .frame(width: 14, height: 14)
                    .foregroundStyle(isFullColor ? statusColor : WidgetPalette.textPrimary)
                    .widgetAccentable()
            }
            .frame(width: 34, height: 34)
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .strokeBorder(WidgetPalette.borderSubtle, lineWidth: 0.75)
            )

            // Flight number + route
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 5) {
                    Text(flight.flightNo)
                        .font(.system(size: 12, weight: .bold, design: .rounded))
                        .monospacedDigit()
                        .strikethrough(isCancelled, color: WidgetPalette.statusForeground(for: .cancelled))
                        .foregroundStyle(WidgetPalette.textPrimary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)

                    CategoryCapsule(category: visual.category, isFullColor: isFullColor, compact: true)
                        .fixedSize(horizontal: true, vertical: false)
                }

                HStack(spacing: 4) {
                    Text("\(flight.origin.code) → \(flight.destination.code)")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(WidgetPalette.textSecondary)

                    Text("·")
                        .foregroundStyle(WidgetPalette.textTertiary)

                    Text(WidgetVisualRules.statusDisplayText(for: flight))
                        .font(.system(size: 10.5, weight: .medium))
                        .foregroundStyle(isFullColor ? statusColor : WidgetPalette.textSecondary)
                }
                .lineLimit(1)
                .minimumScaleFactor(0.85)
            }

            Spacer(minLength: 4)

            // Right time & delay note
            VStack(alignment: .trailing, spacing: 2) {
                HStack(alignment: .top, spacing: 1) {
                    Text(depTime)
                        .font(.system(size: 14, weight: .semibold))
                        .monospacedDigit()
                        .strikethrough(isCancelled, color: WidgetPalette.textStrikethrough)
                        .foregroundStyle(
                            isDelayed
                                ? WidgetPalette.textDelayHighlight
                                : (isCancelled ? WidgetPalette.textTertiary : WidgetPalette.textPrimary)
                        )
                        .widgetAccentable(isDelayed)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)

                    if depDayOff > 0 {
                        Text("+\(depDayOff)")
                            .font(.system(size: 8.5, weight: .bold))
                            .foregroundStyle(WidgetPalette.textNextDay)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                    }
                }
                .fixedSize(horizontal: true, vertical: false)

                if isDelayed, let delayMins, delayMins > 0 {
                    Text("晚 \(delayMins) 分")
                        .font(.system(size: 10, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(WidgetPalette.textDelayHighlight)
                        .widgetAccentable()
                        .lineLimit(1)
                } else if let gate = flight.boardingGate, !gate.isEmpty {
                    Text("登机口 \(gate)")
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(WidgetPalette.textTertiary)
                        .lineLimit(1)
                } else if flight.phase == .arrived, let bag = flight.baggageClaim, !bag.isEmpty {
                    Text("转盘 \(bag)")
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(WidgetPalette.textTertiary)
                        .lineLimit(1)
                } else {
                    Text(visual.sceneTime.label)
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(WidgetPalette.textTertiary)
                        .lineLimit(1)
                }
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .background(
            RoundedRectangle(cornerRadius: 11, style: .continuous)
                .fill(isFullColor ? WidgetPalette.rowGlass : Color.white.opacity(0.06))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 11, style: .continuous)
                .strokeBorder(WidgetPalette.borderSubtle, lineWidth: 0.6)
        )
    }
}

private struct SingleFlightDetailPanel: View {
    let flight: Flight
    let now: Date
    let isFullColor: Bool

    var body: some View {
        let visual = flight.visual(at: now)
        VStack(alignment: .leading, spacing: 8) {
            Text("航班详情")
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(WidgetPalette.textTertiary)

            LazyVGrid(
                columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)],
                alignment: .leading,
                spacing: 8
            ) {
                DetailTile(
                    title: "值机柜台",
                    value: flight.checkInCounters ?? "待定",
                    isFullColor: isFullColor
                )
                DetailTile(
                    title: "登机口",
                    value: flight.boardingGate ?? "待定",
                    isFullColor: isFullColor
                )
                DetailTile(
                    title: "行李转盘",
                    value: flight.baggageClaim ?? "待定",
                    isFullColor: isFullColor
                )
                DetailTile(
                    title: "机型 / 航程",
                    value: flight.aircraftType ?? visual.category.label,
                    isFullColor: isFullColor
                )
            }
        }
    }
}

private struct DetailTile: View {
    let title: String
    let value: String
    let isFullColor: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
                .font(.system(size: 10, weight: .medium))
                .foregroundStyle(WidgetPalette.textTertiary)
            Text(value)
                .font(.system(size: 13, weight: .semibold))
                .monospacedDigit()
                .foregroundStyle(WidgetPalette.textPrimary)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(isFullColor ? WidgetPalette.rowGlass : Color.white.opacity(0.06))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(WidgetPalette.borderSubtle, lineWidth: 0.6)
        )
    }
}

import SwiftUI

/// 出发日期选择：昨天 / 今天 / 明天 三个快捷项 + 其他日期（中文月历弹层）。
/// 日期含义是"出发机场当地日期"，与飞常准接口的 date 参数一致。
struct DepartureDatePicker: View {
    @Binding var date: Date
    @State private var showCalendar = false

    private let cal: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.locale = Locale(identifier: "zh_CN")
        c.firstWeekday = 1 // 周日开头，与国内订票日历一致
        return c
    }()

    private var today: Date { cal.startOfDay(for: Date()) }

    private var quickDays: [(label: String, day: Date)] {
        [("昨天", -1), ("今天", 0), ("明天", 1)].map { ($0.0, cal.date(byAdding: .day, value: $0.1, to: today)!) }
    }

    private var isQuickDay: Bool { quickDays.contains { cal.isDate($0.day, inSameDayAs: date) } }

    var body: some View {
        HStack(spacing: 6) {
            ForEach(quickDays, id: \.label) { item in
                DayChip(title: item.label,
                        subtitle: Self.shortDate(item.day),
                        isSelected: cal.isDate(item.day, inSameDayAs: date)) {
                    date = item.day
                }
            }

            DayChip(title: isQuickDay ? "其他日期" : Self.relativeName(date, today: today, cal: cal),
                    subtitle: isQuickDay ? "选择日历" : Self.shortDate(date),
                    systemImage: "calendar",
                    isSelected: !isQuickDay) {
                showCalendar.toggle()
            }
            .popover(isPresented: $showCalendar, arrowEdge: .bottom) {
                MonthCalendar(selection: $date, calendar: cal) { showCalendar = false }
                    .padding(14)
            }
        }
    }

    /// "11/28 周六"
    static func shortDate(_ d: Date) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.dateFormat = "M/d EEE"
        return f.string(from: d)
    }

    /// 快捷项以外的日期：显示 "后天" / "3天后" / "5天前"
    static func relativeName(_ d: Date, today: Date, cal: Calendar) -> String {
        let n = cal.dateComponents([.day], from: today, to: cal.startOfDay(for: d)).day ?? 0
        switch n {
        case 2: return "后天"
        case -2: return "前天"
        case let x where x > 0: return "\(x) 天后"
        default: return "\(-n) 天前"
        }
    }
}

private struct DayChip: View {
    let title: String
    let subtitle: String
    var systemImage: String? = nil
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: 13, weight: .medium))
                }
                VStack(alignment: .leading, spacing: 1) {
                    Text(title)
                        .font(.subheadline.weight(.semibold))
                    Text(subtitle)
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(isSelected ? Color.accentColor : .secondary)
                }
            }
            .foregroundStyle(isSelected ? Color.accentColor : .primary)
            .padding(.horizontal, 11)
            .padding(.vertical, 6)
            .frame(minWidth: 74, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)
                    .fill(isSelected ? Color.accentColor.opacity(0.16) : Color.primary.opacity(0.05))
            )
            .overlay(
                RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)
                    .strokeBorder(isSelected ? Color.accentColor.opacity(0.55) : Color.primary.opacity(0.08), lineWidth: 1)
            )
            .contentShape(RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

// MARK: - 日期文字输入

/// 解析手输日期：20261205 / 2026-12-05 / 2026/12/5 / 2026.12.05 / 1205 / 12-05（后两种用今年）
enum DateInput {
    static func parse(_ raw: String, now: Date = Date(), calendar: Calendar = Calendar(identifier: .gregorian)) -> Date? {
        let s = raw.trimmingCharacters(in: .whitespaces)
        guard !s.isEmpty else { return nil }
        let year = calendar.component(.year, from: now)
        var y = year, m = 0, d = 0
        if s.allSatisfy(\.isNumber) {
            switch s.count {
            case 8:
                y = Int(s.prefix(4))!; m = Int(s.dropFirst(4).prefix(2))!; d = Int(s.suffix(2))!
            case 4:
                m = Int(s.prefix(2))!; d = Int(s.suffix(2))!
            default:
                return nil
            }
        } else {
            let parts = s.split(whereSeparator: { "-/.年月日 ".contains($0) }).compactMap { Int($0) }
            switch parts.count {
            case 3: (y, m, d) = (parts[0], parts[1], parts[2])
            case 2: (m, d) = (parts[0], parts[1])
            default: return nil
            }
        }
        guard (1900...2100).contains(y), (1...12).contains(m), (1...31).contains(d),
              let date = calendar.date(from: DateComponents(year: y, month: m, day: d)),
              calendar.component(.day, from: date) == d else { return nil }  // 拒绝 2 月 30 日这类
        return date
    }
}

// MARK: - 日历弹层：输入框 + 月份滚轮 + 日期格

/// 左边竖向月份滚轮（滚动吸附，居中即选中），右边当月日期格；顶部可直接输入 yyyymmdd。
private struct MonthCalendar: View {
    @Binding var selection: Date
    let calendar: Calendar
    let onPick: () -> Void

    /// 滚轮里的月份：从 12 个月前到 24 个月后
    private let monthRange = -12...24
    @State private var monthIndex: Int?
    @State private var typed = ""
    @State private var inputError = false
    @FocusState private var inputFocused: Bool

    private let weekdays = ["日", "一", "二", "三", "四", "五", "六"]
    private let cell: CGFloat = 36
    private let rowH: CGFloat = 34
    private let wheelH: CGFloat = 6 * 40 + 22

    private var baseMonth: Date { startOfMonth(Date()) }
    private func month(at i: Int) -> Date { calendar.date(byAdding: .month, value: i, to: baseMonth)! }
    private var shownMonth: Date { month(at: monthIndex ?? 0) }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                TextField("输入日期，如 20261205", text: $typed)
                    .textFieldStyle(.roundedBorder)
                    .font(.body.monospacedDigit())
                    .frame(width: 190)
                    .focused($inputFocused)
                    .onSubmit(applyTyped)
                    .onChange(of: typed) { inputError = false }
                if inputError {
                    Text("格式：yyyymmdd")
                        .font(.caption)
                        .foregroundStyle(.red)
                }
                Spacer()
                Button("今天") { pick(Date()) }
                    .buttonStyle(.borderless)
            }

            HStack(alignment: .top, spacing: 12) {
                monthWheel
                Divider().frame(height: wheelH)
                dayGrid
            }
        }
        .onAppear {
            monthIndex = index(of: selection)
            inputFocused = true
        }
    }

    // MARK: 月份滚轮

    private var monthWheel: some View {
        ScrollView(.vertical) {
            LazyVStack(spacing: 0) {
                ForEach(Array(monthRange), id: \.self) { i in
                    wheelRow(i)
                        .frame(height: rowH)
                        .contentShape(Rectangle())
                        .onTapGesture { withAnimation(.easeOut(duration: 0.2)) { monthIndex = i } }
                }
            }
            .scrollTargetLayout()
        }
        .scrollIndicators(.hidden)
        .scrollTargetBehavior(.viewAligned)
        .scrollPosition(id: $monthIndex, anchor: .center)
        .contentMargins(.vertical, (wheelH - rowH) / 2, for: .scrollContent)
        .frame(width: 108, height: wheelH)
        .background(alignment: .center) {
            // 中间选中框
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .fill(Color.accentColor.opacity(0.14))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .strokeBorder(Color.accentColor.opacity(0.45), lineWidth: 1))
                .frame(height: rowH)
        }
        .mask(LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .black, location: 0.28),
                                     .init(color: .black, location: 0.72), .init(color: .clear, location: 1)],
                             startPoint: .top, endPoint: .bottom))
        .accessibilityLabel("月份滚轮")
    }

    private func wheelRow(_ i: Int) -> some View {
        let m = month(at: i)
        let dist = abs(i - (monthIndex ?? 0))
        let isCurrent = dist == 0
        return HStack(spacing: 4) {
            Text(String(calendar.component(.year, from: m)))
                .font(.caption.monospacedDigit())
                .foregroundStyle(.secondary)
            Text("\(calendar.component(.month, from: m))月")
                .font(.system(size: isCurrent ? 16 : 14, weight: isCurrent ? .semibold : .regular).monospacedDigit())
                .foregroundStyle(isCurrent ? Color.accentColor : .primary)
        }
        .opacity(isCurrent ? 1 : max(0.35, 1 - Double(dist) * 0.22))
        .frame(maxWidth: .infinity)
    }

    // MARK: 日期格

    private var dayGrid: some View {
        VStack(spacing: 6) {
            HStack(spacing: 0) {
                ForEach(Array(weekdays.enumerated()), id: \.offset) { i, w in
                    Text(w)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(i == 0 || i == 6 ? Color.orange.opacity(0.85) : .secondary)
                        .frame(width: cell)
                }
            }
            .frame(height: 16)
            LazyVGrid(columns: Array(repeating: GridItem(.fixed(cell), spacing: 0), count: 7), spacing: 0) {
                ForEach(Array(days.enumerated()), id: \.offset) { _, day in
                    if let day { dayCell(day) } else { Color.clear.frame(width: cell, height: 40) }
                }
            }
            Spacer(minLength: 0)
        }
        .frame(width: cell * 7, height: wheelH, alignment: .top)
    }

    private func dayCell(_ day: Date) -> some View {
        let selected = calendar.isDate(day, inSameDayAs: selection)
        let isToday = calendar.isDateInToday(day)
        let weekday = calendar.component(.weekday, from: day)
        let weekend = weekday == 1 || weekday == 7
        return Button { pick(day) } label: {
            VStack(spacing: 0) {
                Text("\(calendar.component(.day, from: day))")
                    .font(.system(size: 13, weight: selected || isToday ? .semibold : .regular).monospacedDigit())
                    .foregroundStyle(selected ? Color.white : isToday ? Color.accentColor : weekend ? Color.orange.opacity(0.9) : Color.primary)
                    .frame(width: 28, height: 28)
                    .background(Circle().fill(selected ? Color.accentColor : Color.clear))
                Text(isToday ? "今天" : " ")
                    .font(.system(size: 9, weight: .medium))
                    .foregroundStyle(Color.accentColor)
                    .frame(height: 10)
            }
            .frame(width: cell, height: 40)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(DepartureDatePicker.shortDate(day))
    }

    /// 当前滚轮月份的所有日期，前面用 nil 补齐到正确的星期列
    private var days: [Date?] {
        let first = shownMonth
        guard let range = calendar.range(of: .day, in: .month, for: first) else { return [] }
        let lead = (calendar.component(.weekday, from: first) - calendar.firstWeekday + 7) % 7
        let dates = range.compactMap { calendar.date(byAdding: .day, value: $0 - 1, to: first) }
        return Array(repeating: nil, count: lead) + dates.map { Optional($0) }
    }

    // MARK: 动作

    private func startOfMonth(_ d: Date) -> Date {
        calendar.date(from: calendar.dateComponents([.year, .month], from: d)) ?? d
    }

    private func index(of d: Date) -> Int {
        let n = calendar.dateComponents([.month], from: baseMonth, to: startOfMonth(d)).month ?? 0
        return min(max(n, monthRange.lowerBound), monthRange.upperBound)
    }

    private func applyTyped() {
        guard let d = DateInput.parse(typed, calendar: calendar) else { inputError = true; return }
        pick(d)
    }

    private func pick(_ d: Date) {
        selection = calendar.startOfDay(for: d)
        monthIndex = index(of: d)
        onPick()
    }
}

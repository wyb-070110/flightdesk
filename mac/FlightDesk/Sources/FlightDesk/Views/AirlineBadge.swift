import SwiftUI

/// 航司名后面的小标志 + 所属联盟。标志放在白色小圆角底上：深色航司标志（如东航深蓝）在深色背景上也看得清。
/// 没有标志 / 不属于联盟时对应部分不显示。
struct AirlineBadge: View {
    let flightNo: String
    /// 是否在联盟图标后写出中文联盟名（详情页写，列表只放图标）
    var showAllianceName = false
    var size: CGFloat = 16

    private var brands: AirlineBrands { AirlineBrands.shared }

    var body: some View {
        let code = AirlineBrands.code(of: flightNo)
        let airline = brands.airline(for: flightNo)
        let alliance = brands.alliance(for: flightNo)
        HStack(spacing: 5) {
            if airline != nil, let logo = brands.image("airline", code) {
                tile(logo).help(airline?.name ?? code)
            }
            if let alliance, let icon = brands.image("alliance", alliance.slug) {
                tile(icon).help(alliance.info.zh)
                if showAllianceName {
                    Text(alliance.info.zh)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            } else if let alliance, showAllianceName {
                Text(alliance.info.zh)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private func tile(_ img: NSImage) -> some View {
        Image(nsImage: img)
            .resizable()
            .interpolation(.high)
            .aspectRatio(contentMode: .fit)
            .padding(size * 0.14)
            .frame(width: size, height: size)
            .background(Color.white, in: RoundedRectangle(cornerRadius: size * 0.26, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: size * 0.26, style: .continuous).strokeBorder(Color.black.opacity(0.08), lineWidth: 0.5))
    }
}

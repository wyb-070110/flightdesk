import AppKit
import CoreLocation
import MapKit
import SwiftUI

struct FlightMapView: View {
    let flight: Flight
    let track: [TrackPoint]

    @State private var cameraPosition: MapCameraPosition = .automatic

    private var originCoordinate: CLLocationCoordinate2D? {
        AirportDB.coordinate(for: flight.origin.code)
    }

    private var destinationCoordinate: CLLocationCoordinate2D? {
        AirportDB.coordinate(for: flight.destination.code)
    }

    private var greatCircleCoordinates: [CLLocationCoordinate2D] {
        guard let start = originCoordinate, let end = destinationCoordinate else {
            return []
        }
        return Self.greatCirclePoints(from: start, to: end, intermediateCount: 64)
    }

    private var trackCoordinates: [CLLocationCoordinate2D] {
        guard track.count >= 2 else { return [] }
        return track.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
    }

    private var hasAnyMapData: Bool {
        originCoordinate != nil || destinationCoordinate != nil || flight.position != nil || track.count >= 2
    }

    var body: some View {
        Group {
            if hasAnyMapData {
                ZStack(alignment: .bottomLeading) {
                    Map(position: $cameraPosition) {
                        if greatCircleCoordinates.count >= 2 {
                            MapPolyline(coordinates: greatCircleCoordinates)
                                .stroke(
                                    Color.gray.opacity(0.75),
                                    style: StrokeStyle(lineWidth: 2, lineCap: .round, dash: [6, 5])
                                )
                        }

                        if trackCoordinates.count >= 2 {
                            MapPolyline(coordinates: trackCoordinates)
                                .stroke(Color.blue, lineWidth: 3)
                        }

                        if let originCoord = originCoordinate {
                            Marker(flight.origin.code, systemImage: "airplane.departure", coordinate: originCoord)
                                .tint(.blue)
                        }

                        if let destCoord = destinationCoordinate {
                            Marker(flight.destination.code, systemImage: "airplane.arrival", coordinate: destCoord)
                                .tint(.indigo)
                        }

                        if let pos = flight.position {
                            let coord = CLLocationCoordinate2D(latitude: pos.latitude, longitude: pos.longitude)
                            let heading = pos.heading ?? 90
                            Annotation(flight.flightNo, coordinate: coord) {
                                ZStack {
                                    Circle()
                                        .fill(Color.accentColor)
                                        .frame(width: 28, height: 28)
                                        .shadow(color: .black.opacity(0.25), radius: 3, y: 1)
                                    Image(systemName: "airplane")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundStyle(.white)
                                        .rotationEffect(.degrees(heading - 90))
                                }
                            }
                        }
                    }

                    if let pos = flight.position {
                        telemetryOverlay(pos)
                            .padding(10)
                    }
                }
            } else {
                ContentUnavailableView(
                    "暂无地图数据",
                    systemImage: "map",
                    description: Text("未获取到起降机场坐标或实时位置")
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color(nsColor: .controlBackgroundColor))
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.08), lineWidth: 1)
        )
        .onChange(of: flight.id) { _, _ in
            cameraPosition = .automatic
        }
    }

    @ViewBuilder
    private func telemetryOverlay(_ pos: TrackPoint) -> some View {
        let items: [String] = [
            pos.altitudeMeters.map { "高度 \(Int($0.rounded())) m" },
            pos.speedKmh.map { "地速 \(Int($0.rounded())) km/h" },
            pos.heading.map { "航向 \(Int($0.rounded()))°" }
        ].compactMap { $0 }

        if !items.isEmpty {
            HStack(spacing: 10) {
                ForEach(items, id: \.self) { text in
                    Text(text)
                        .font(.caption2.monospacedDigit())
                }
            }
            .foregroundStyle(.primary)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(.ultraThinMaterial, in: Capsule())
        }
    }

    /// 计算两点间的大圆航线点（含起终点及指定数量的中间点）
    private static func greatCirclePoints(
        from start: CLLocationCoordinate2D,
        to end: CLLocationCoordinate2D,
        intermediateCount: Int
    ) -> [CLLocationCoordinate2D] {
        let lat1 = start.latitude * .pi / 180
        let lon1 = start.longitude * .pi / 180
        let lat2 = end.latitude * .pi / 180
        let lon2 = end.longitude * .pi / 180

        let x1 = cos(lat1) * cos(lon1)
        let y1 = cos(lat1) * sin(lon1)
        let z1 = sin(lat1)

        let x2 = cos(lat2) * cos(lon2)
        let y2 = cos(lat2) * sin(lon2)
        let z2 = sin(lat2)

        let dot = max(-1.0, min(1.0, x1 * x2 + y1 * y2 + z1 * z2))
        let omega = acos(dot)
        if omega < 1e-6 {
            return [start, end]
        }

        let sinOmega = sin(omega)
        let segments = intermediateCount + 1
        var points: [CLLocationCoordinate2D] = []
        points.reserveCapacity(segments + 1)

        for i in 0...segments {
            let t = Double(i) / Double(segments)
            let a = sin((1.0 - t) * omega) / sinOmega
            let b = sin(t * omega) / sinOmega

            let x = a * x1 + b * x2
            let y = a * y1 + b * y2
            let z = a * z1 + b * z2

            let lat = atan2(z, sqrt(x * x + y * y)) * 180 / .pi
            let lon = atan2(y, x) * 180 / .pi
            points.append(CLLocationCoordinate2D(latitude: lat, longitude: lon))
        }
        return points
    }
}

// swift-tools-version:6.0
import PackageDescription

let package = Package(
    name: "FlightDesk",
    platforms: [.macOS(.v14)],
    targets: [
        .executableTarget(
            name: "FlightDesk",
            path: "Sources/FlightDesk",
            resources: [.process("Resources")],
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
        .testTarget(
            name: "FlightDeskTests",
            dependencies: ["FlightDesk"],
            path: "Tests/FlightDeskTests",
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
    ]
)

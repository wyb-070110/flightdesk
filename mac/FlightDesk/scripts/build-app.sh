#!/bin/bash
# 编译主 app + 桌面小组件扩展，打包成 FlightDesk.app（v2.0.0，ad-hoc 签名，本机自用）
set -euo pipefail
cd "$(dirname "$0")/.."
swift build -c release
BIN_DIR="$(swift build -c release --show-bin-path)"
BIN="$BIN_DIR/FlightDesk"
APP="dist/FlightDesk.app"
rm -rf "$APP"; mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources" "$APP/Contents/PlugIns"
cp "$BIN" "$APP/Contents/MacOS/FlightDesk"

# 复制应用图标、全球机场离线库、双模式氛围背景及 SwiftPM 资源包
if [ -f "Support/AppIcon.icns" ]; then
  cp "Support/AppIcon.icns" "$APP/Contents/Resources/AppIcon.icns"
fi
cp Sources/FlightDesk/Resources/airports.json Sources/FlightDesk/Resources/bg_app_light.jpg Sources/FlightDesk/Resources/bg_app_dark.jpg "$APP/Contents/Resources/" 2>/dev/null || true
if [ -d "$BIN_DIR/FlightDesk_FlightDesk.bundle" ]; then
  cp -R "$BIN_DIR/FlightDesk_FlightDesk.bundle" "$APP/Contents/Resources/"
fi

cat > "$APP/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>CFBundleName</key><string>FlightDesk</string>
  <key>CFBundleDisplayName</key><string>FlightDesk</string>
  <key>CFBundleIdentifier</key><string>local.flightdesk.app</string>
  <key>CFBundleExecutable</key><string>FlightDesk</string>
  <key>CFBundleIconFile</key><string>AppIcon</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleShortVersionString</key><string>2.0.0</string>
  <key>CFBundleVersion</key><string>200</string>
  <key>LSMinimumSystemVersion</key><string>14.0</string>
  <key>NSHighResolutionCapable</key><true/>
  <key>LSApplicationCategoryType</key><string>public.app-category.travel</string>
</dict></plist>
PLIST

# ---- 桌面小组件扩展 ----
WX="$APP/Contents/PlugIns/FlightDeskWidget.appex"
mkdir -p "$WX/Contents/MacOS" "$WX/Contents/Resources"
swiftc -parse-as-library -application-extension -O \
  -target "$(uname -m)-apple-macos14.0" -module-name FlightDeskWidget -swift-version 5 \
  Sources/FlightDesk/Core/Models.swift Sources/FlightDesk/Core/AirportDB.swift Sources/FlightDesk/Core/FlightVisual.swift \
  Sources/FlightDeskWidget/*.swift \
  -Xlinker -e -Xlinker _NSExtensionMain \
  -o "$WX/Contents/MacOS/FlightDeskWidget"
cat > "$WX/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>CFBundleName</key><string>FlightDeskWidget</string>
  <key>CFBundleDisplayName</key><string>FlightDesk</string>
  <key>CFBundleIdentifier</key><string>local.flightdesk.app.widget</string>
  <key>CFBundleExecutable</key><string>FlightDeskWidget</string>
  <key>CFBundlePackageType</key><string>XPC!</string>
  <key>CFBundleInfoDictionaryVersion</key><string>6.0</string>
  <key>CFBundleDevelopmentRegion</key><string>zh_CN</string>
  <key>CFBundleSupportedPlatforms</key><array><string>MacOSX</string></array>
  <key>CFBundleShortVersionString</key><string>2.0.0</string>
  <key>CFBundleVersion</key><string>200</string>
  <key>LSMinimumSystemVersion</key><string>14.0</string>
  <key>NSExtension</key><dict>
    <key>NSExtensionPointIdentifier</key><string>com.apple.widgetkit-extension</string>
  </dict>
</dict></plist>
PLIST

# 配图素材与全球机场离线库（供小组件直接判断 7,918 座机场的国内/地区/国际/洲际与天色）
cp design/widget/assets/*.svg design/widget/assets/*.jpg "$WX/Contents/Resources/" 2>/dev/null || echo "警告：design/widget/assets 素材不全"
if [ -f "Sources/FlightDesk/Resources/airports.json" ]; then
  cp "Sources/FlightDesk/Resources/airports.json" "$WX/Contents/Resources/airports.json"
fi

# 先签扩展（带沙盒权限），再签外层 app；不能用 --deep，否则会覆盖扩展的权限
codesign --force -s - --entitlements Support/Widget.entitlements "$WX"
codesign --force -s - "$APP"
echo "打包完成：$(pwd)/$APP (v2.0.0)"

#!/bin/bash
# 把小组件各场景渲染成一张对照图（不需要 WidgetKit），用于设计验收
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p dist/.render
# 小组件源码里的 @main 换成普通类型，避免和渲染工具的入口冲突
sed 's/^@main$//' Sources/FlightDeskWidget/FlightDeskWidget.swift > dist/.render/FlightDeskWidget.swift
swiftc -O -parse-as-library -target "$(uname -m)-apple-macos14.0" -swift-version 5 -module-name RenderWidgets \
  Sources/FlightDesk/Core/Models.swift Sources/FlightDesk/Core/AirportDB.swift Sources/FlightDesk/Core/FlightVisual.swift \
  dist/.render/FlightDeskWidget.swift Sources/FlightDeskWidget/WidgetViews.swift scripts/render-widgets/main.swift \
  -o dist/.render/render 2>&1 | grep -E "error" || true
WIDGET_ASSETS_DIR="$PWD/design/widget/assets" dist/.render/render "${1:-dist/widget-matrix.png}"

#!/usr/bin/env python3
"""检查 SVG 是否只用了安卓 VectorDrawable 能导入的子集，并报告大小。用法：check-svg.py 目录"""
import sys, pathlib, xml.etree.ElementTree as ET
ALLOWED = {"svg", "g", "path", "rect", "circle", "ellipse", "line", "polygon", "polyline",
           "defs", "linearGradient", "radialGradient", "stop", "title", "desc"}
BANNED_ATTR = {"filter", "mask", "clip-path", "style", "class"}
bad = 0
for f in sorted(pathlib.Path(sys.argv[1]).glob("*.svg")):
    problems = []
    size = f.stat().st_size
    if size > 12 * 1024: problems.append(f"太大 {size//1024}KB")
    try:
        root = ET.parse(f).getroot()
    except ET.ParseError as e:
        print(f"✗ {f.name}: XML 解析失败 {e}"); bad += 1; continue
    for el in root.iter():
        tag = el.tag.split("}")[-1]
        if tag not in ALLOWED: problems.append(f"不允许的元素 <{tag}>")
        for a in el.attrib:
            if a.split("}")[-1] in BANNED_ATTR: problems.append(f"不允许的属性 {a} 在 <{tag}>")
            if "href" in a: problems.append(f"外部引用 {a}")
    problems = sorted(set(problems))
    print(("✗ " if problems else "✓ ") + f"{f.name} ({size}B)" + (": " + "; ".join(problems) if problems else ""))
    bad += bool(problems)
sys.exit(1 if bad else 0)

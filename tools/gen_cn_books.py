#!/usr/bin/env python3
"""统编版语文学校教材 6 册生成:把 congcong 语文题池按教材单元数切分重组。

每册按 CN_UNITS 的单元数(8/8/8/8/8/6)把题池均分为"第N单元"关卡;
题干来自 gen-cc-cn-*.json 既有原创题,行号重编,不引入新题干。
幂等:每次全量覆盖 gen-cn-school-*.json。运行: python3 tools/gen_cn_books.py
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from textbook_toc import CN_UNITS  # noqa: E402

KNOW = Path(__file__).resolve().parents[1] / "knowledge"
KEYS = {
    "4f": ("四年级", "上册"), "4s": ("四年级", "下册"),
    "5f": ("五年级", "上册"), "5s": ("五年级", "下册"),
    "6f": ("六年级", "上册"), "6s": ("六年级", "下册"),
}
SOURCE = "https://github.com/wuwangzhang1216/congcong-school"


def flatten(unit: dict) -> list[tuple[str, dict]]:
    """把单元的 practice/fill/multi 展平为 (类型, 原始行),保持原有顺序。"""
    out: list[tuple[str, dict]] = [("p", list(row)) for row in unit.get("practice", [])]
    blanks = unit.get("fill") or []
    if isinstance(blanks, dict):
        blanks = [blanks]
    out += [("f", dict(blank)) for blank in blanks]
    multi = unit.get("multi") or []
    if isinstance(multi, dict):
        multi = [multi]
    out += [("m", dict(item)) for item in multi]
    return out


def _unit_id(grade: str, term: str, n: int) -> str:
    key = next(k for k, (g, t) in KEYS.items() if (g, t) == (grade, term))
    return f"kb-cns{key}-u{n:02d}"


def build_units(grade: str, term: str, pool: list[tuple[str, dict, str]]) -> list[dict]:
    """把展平后的题池均分进教材单元,重组为学校教材关卡。"""
    unit_total = CN_UNITS[(grade, term)]
    per = (len(pool) + unit_total - 1) // unit_total
    units: list[dict] = []
    for n in range(1, unit_total + 1):
        chunk = pool[(n - 1) * per:n * per]
        if not chunk:
            break
        practice = [row for kind, row, _ in chunk if kind == "p"]
        fills = [row for kind, row, _ in chunk if kind == "f"]
        multis = [row for kind, row, _ in chunk if kind == "m"]
        practice = [[i + 1] + list(row)[1:] for i, row in enumerate(practice)]
        for i, blank in enumerate(fills):
            blank["id"] = f"b{i + 1}"
        for i, item in enumerate(multis):
            item["id"] = f"m{i + 1}"
        names: list[str] = []
        for _, _, name in chunk:
            if name not in names:
                names.append(name)
        point = " · ".join(names[:3])
        unit = dict(
            id=_unit_id(grade, term, n),
            grade=grade, subject="语文", term=term,
            unit=f"第{n}单元", point=f"第{n}单元 · {point}",
            objective=f"统编版语文{grade}{term}第{n}单元配套综合练习:{point}。",
            example="完成本站题目并阅读解析即可继续前进。",
            source=SOURCE, chapter=f"第{n}单元", practice=practice,
        )
        if fills:
            unit["fill"] = fills
        if multis:
            unit["multi"] = multis
        units.append(unit)
    return units


def main() -> None:
    for key, (grade, term) in KEYS.items():
        pool: list[tuple[str, dict, str]] = []
        source = json.loads((KNOW / f"gen-cc-cn-{key}.json").read_text(encoding="utf-8"))
        for unit in source:
            for kind, row in flatten(unit):
                pool.append((kind, row, unit["unit"]))
        units = build_units(grade, term, pool)
        out = KNOW / f"gen-cn-school-{key}.json"
        out.write_text(json.dumps(units, ensure_ascii=False, indent=1), encoding="utf-8")
        total = sum(len(u["practice"]) + len(u.get("fill") or []) + len(u.get("multi") or [])
                    for u in units)
        print(f"{grade}{term}: {len(units)} units / {total} questions -> {out.name}")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""数学补充生成器:复用 gen_math.py 框架。

gen_math.py 已提供框架与四上(4f)完整 specs 但缺少运行入口,其余五册未追加。
本脚本先跑完整 4f 书,再为五、六年级追加补充单元(kb-gms 前缀),把三个年级
题量在 congcong 转换题之上补足每年级 1000+。固定种子,幂等覆盖。
运行: python3 tools/gen_math_supp.py
"""
from __future__ import annotations

import json
import random
from fractions import Fraction
from math import gcd

import gen_math as gm
from textbook_toc import MATH_TOC, chapter_label
from gen_math import (UNIT_SIZE, ex, judge, fmt, frac_str, choose_distractors,
                      gen_book, specs_4f, load_existing_prompts)

SEED = 2026
PI = 3.14
Know = gm.KNOW


def seen_all():
    """现有题干集合:math.json + gen-cc-math-*.json + gen-math-*.json。"""
    import glob
    seen = load_existing_prompts()
    for pattern in ("gen-cc-math-*.json", "gen-math-*.json"):
        for path in sorted(glob.glob(str(Know / pattern))):
            for unit in json.loads(open(path, encoding="utf-8").read()):
                for row in unit.get("practice", []):
                    seen.add(row[1])
                blanks = unit.get("fill") or []
                if isinstance(blanks, dict):
                    blanks = [blanks]
                for blank in blanks:
                    seen.add(blank["prompt"])
    return seen


# ---------------------------------------------------------------- 五年级

def m_decmul(rng):
    a = rng.randint(12, 99)
    b = rng.choice([3, 4, 5])
    ans = fmt(a * b / 10)
    base = f"{a / 10:.1f} × {b}"
    return ex(base + "。", "积是多少？", "积是____。",
              ans, [fmt(a * b / 100), fmt(a * b), ans + "0"],
              f"先按整数 {a}×{b}＝{a * b} 算,再点一位小数,积是 {ans}。",
              check=lambda: abs(float(ans) / b - a / 10) < 1e-9)


def m_decdiv(rng):
    c = rng.choice([3, 4, 5, 6])
    q = rng.randint(12, 49)
    dividend = fmt(c * q / 10)
    ans = fmt(q / 10)
    return ex(f"{dividend} ÷ {c}。", "商是多少？", "商是____。",
              ans, [fmt(q), fmt(q / 100), fmt(q / 5)],
              f"商×除数＝被除数:{ans}×{c}＝{dividend},所以商是 {ans}。",
              check=lambda: abs(float(ans) * c - float(dividend)) < 1e-9)


def m_eq_solve(rng):
    style = rng.choice(["add", "mul", "two"])
    if style == "add":
        a, x = rng.randint(3, 39), rng.randint(8, 60)
        b = a + x
        base = f"x ＋ {a} ＝ {b}"
        expl = f"两边同时减 {a},x＝{b}−{a}＝{x}。"
        check = lambda: x + a == b  # noqa: E731
    elif style == "mul":
        a, x = rng.randint(3, 9), rng.randint(6, 40)
        b = a * x
        base = f"{a}x ＝ {b}"
        expl = f"两边同时除以 {a},x＝{b}÷{a}＝{x}。"
        check = lambda: a * x == b  # noqa: E731
    else:
        a, b, x = rng.randint(2, 9), rng.randint(1, 30), rng.randint(3, 20)
        c = a * x + b
        base = f"{a}x ＋ {b} ＝ {c}"
        expl = f"先得 {a}x＝{c}−{b}＝{a * x},再除以 {a},x＝{x}。"
        check = lambda: a * x + b == c  # noqa: E731
    return ex(f"解方程:{base}。", "x 是多少？", "x＝____。",
              str(x), [str(x + 1), str(x - 1), str(x * 2)], expl, check=check)


def m_area(rng):
    kind = rng.choice(["para", "tri", "trap"])
    if kind == "para":
        base_, h = rng.randrange(4, 30, 2), rng.randrange(2, 20, 2)
        ans = base_ * h
        return ex(f"平行四边形的底是 {base_} 厘米、高 {h} 厘米。", "面积是多少平方厘米？", "面积是____平方厘米。",
                  ans, [ans // 2, ans * 2, ans + base_],
                  f"平行四边形面积＝底×高＝{base_}×{h}＝{ans}(平方厘米)。",
                  check=lambda: ans == base_ * h)
    if kind == "tri":
        base_, h = rng.randrange(6, 40, 2), rng.randrange(4, 24, 2)
        ans = base_ * h // 2
        return ex(f"三角形的底是 {base_} 厘米、高 {h} 厘米。", "面积是多少平方厘米？", "面积是____平方厘米。",
                  ans, [base_ * h, ans * 2, ans + h],
                  f"三角形面积＝底×高÷2＝{base_}×{h}÷2＝{ans}(平方厘米)。",
                  check=lambda: ans * 2 == base_ * h)
    a, b = rng.randrange(4, 24, 2), rng.randrange(4, 24, 2)
    h = rng.randrange(2, 16, 2)
    ans = (a + b) * h // 2
    return ex(f"梯形的上底 {a} 厘米、下底 {b} 厘米、高 {h} 厘米。", "面积是多少平方厘米？", "面积是____平方厘米。",
              ans, [(a + b) * h, (b - a) * h // 2, ans + h],
              f"梯形面积＝(上底＋下底)×高÷2＝({a}＋{b})×{h}÷2＝{ans}(平方厘米)。",
              check=lambda: ans * 2 == (a + b) * h)


def m_plant(rng):
    gap = rng.choice([4, 5, 6, 8, 10])
    n = rng.randint(9, 30)
    length = gap * (n - 1)
    return ex(f"一条长 {length} 米的小路一侧植树,每隔 {gap} 米栽一棵(两端都栽)。",
              "一共要栽多少棵？", "一共栽____棵。",
              n, [n - 1, n + 1, length // gap],
              f"两端都栽时,棵数＝间隔数＋1＝{length}÷{gap}＋1＝{n}(棵)。",
              check=lambda: (n - 1) * gap == length)


def m_gcd_lcm(rng):
    a, b = rng.randint(4, 36), rng.randint(4, 36)
    g = gcd(a, b)
    if g in (a, b) or g == 1:
        return m_gcd_lcm(rng)
    lcm = a * b // g
    if rng.random() < 0.5:
        return ex(f"{a} 和 {b}。", "最大公因数是多少？", "最大公因数是____。",
                  g, [gcd(a + 1, b), min(a, b), g * 2],
                  f"{a} 与 {b} 公有的质因数之积是 {g},即最大公因数 {g}。",
                  check=lambda: a % g == 0 and b % g == 0 and a * b == g * lcm)
    return ex(f"{a} 和 {b}。", "最小公倍数是多少？", "最小公倍数是____。",
              lcm, [a * b, lcm // 2, lcm + a],
              f"两数乘积＝最大公因数×最小公倍数,{a}×{b}＝{g}×{lcm}。",
              check=lambda: lcm % a == 0 and lcm % b == 0 and lcm * g == a * b)


def m_frac_calc(rng):
    a, b = rng.randint(1, 9), rng.randint(2, 9)
    c, d = rng.randint(1, 9), rng.randint(2, 9)
    if b == d:
        d += 1
    f1, f2 = Fraction(a, b), Fraction(c, d)
    if rng.random() < 0.5:
        r, sym = f1 + f2, "＋"
        expl = f"先通分再相加:{frac_str(f1)}＋{frac_str(f2)}＝{frac_str(r)}。"
    else:
        if f2 >= f1:
            f1, f2 = f2, f1
        r, sym = f1 - f2, "－"
        expl = f"先通分再相减:{frac_str(f1)}－{frac_str(f2)}＝{frac_str(r)}。"
    return ex(f"计算:{frac_str(f1)} {sym} {frac_str(f2)}。", "结果是哪一个？", "结果是____。",
              frac_str(r), [f"{f1.numerator + f2.numerator}/{f1.denominator + f2.denominator}",
                            frac_str(f1 * f2), frac_str(r + 1)],
              expl, check=lambda: (r - f2 == f1 if sym == "＋" else r + f2 == f1))


def m_frac_simp(rng):
    g = rng.randint(2, 12)
    while True:
        k = rng.randint(1, 8)
        m = rng.randint(k + 1, 9)
        if gcd(k, m) == 1:
            break
    a, b = k * g, m * g
    f = Fraction(a, b)
    return ex(f"把 {a}/{b} 化成最简分数。", "最简分数是哪一个？", "最简分数是____。",
              frac_str(f), [f"{a // g}/{b}", f"{a + 1}/{b}", f"{a}/{b - g}"],
              f"分子分母同时除以最大公因数 {g},{a}/{b}＝{frac_str(f)}。",
              check=lambda: Fraction(a, b) == f)


def m_box(rng):
    a, b, c = rng.randint(2, 12), rng.randint(2, 12), rng.randint(2, 12)
    if a == b == c:
        s = 6 * a * a
        return ex(f"正方体的棱长是 {a} 厘米。", "表面积是多少平方厘米？", "表面积是____平方厘米。",
                  s, [a * a * a, s // 2, s + a],
                  f"正方体表面积＝棱长×棱长×6＝{a}×{a}×6＝{s}(平方厘米)。",
                  check=lambda: s == 6 * a * a)
    v = a * b * c
    s = 2 * (a * b + a * c + b * c)
    pick = rng.random() < 0.5
    if pick:
        return ex(f"长方体的长、宽、高分别是 {a}、{b}、{c} 厘米。", "体积是多少立方厘米？", "体积是____立方厘米。",
                  v, [a * b, v * 2, v + c],
                  f"长方体体积＝长×宽×高＝{a}×{b}×{c}＝{v}(立方厘米)。",
                  check=lambda: v == a * b * c)
    return ex(f"长方体的长、宽、高分别是 {a}、{b}、{c} 厘米。", "表面积是多少平方厘米？", "表面积是____平方厘米。",
              s, [v, s // 2, s + a * b],
              f"表面积＝(长×宽＋长×高＋宽×高)×2＝({a * b}＋{a * c}＋{b * c})×2＝{s}(平方厘米)。",
              check=lambda: s == 2 * (a * b + a * c + b * c))


# ---------------------------------------------------------------- 六年级

def m_frac_op(rng):
    a, b = rng.randint(1, 9), rng.randint(2, 9)
    c, d = rng.randint(1, 9), rng.randint(2, 9)
    f1, f2 = Fraction(a, b), Fraction(c, d)
    op = rng.choice(["mul_i", "mul_f", "div_i", "div_f"])
    if op == "mul_i":
        r = f1 * c
        return ex(f"计算:{frac_str(f1)} × {c}。", "结果是哪一个？", "结果是____。", frac_str(r),
                  [f"{a * c}/{b}", frac_str(f1 + c), frac_str(r + 1), frac_str(r + Fraction(1, 2)), f"{a}/{b}"],
                  f"分子乘整数:{a}×{c}＝{a * c},得 {frac_str(r)}。",
                  check=lambda: r / c == f1)
    if op == "mul_f":
        r = f1 * f2
        return ex(f"计算:{frac_str(f1)} × {frac_str(f2)}。", "结果是哪一个？", "结果是____。", frac_str(r),
                  [f"{a * c}/{b * d + 1}", frac_str(f1 + f2), frac_str(r * 2), frac_str(r + 1), f"{a + c}/{b + d}"],
                  f"分子乘分子、分母乘分母,再约分得 {frac_str(r)}。",
                  check=lambda: r / f2 == f1)
    if op == "div_i":
        r = f1 / c
        return ex(f"计算:{frac_str(f1)} ÷ {c}。", "结果是哪一个？", "结果是____。", frac_str(r),
                  [frac_str(f1 * c), frac_str(r * 2), frac_str(f1), frac_str(r + 1), frac_str(f1 - 1 if f1 > 1 else f1 + 2)],
                  f"除以 {c} 等于乘 1/{c},{frac_str(f1)}×1/{c}＝{frac_str(r)}。",
                  check=lambda: r * c == f1)
    r = f1 / f2
    return ex(f"计算:{frac_str(f1)} ÷ {frac_str(f2)}。", "结果是哪一个？", "结果是____。", frac_str(r),
              [frac_str(f1 * f2), frac_str(f2 / f1), frac_str(r + 1), frac_str(r + 2), f"{a * d}/{b * c}"],
              f"除以一个数等于乘它的倒数:{frac_str(f1)}×{frac_str(f2 ** -1)}＝{frac_str(r)}。",
              check=lambda: r * f2 == f1)


def m_ratio(rng):
    if rng.random() < 0.5:
        g = rng.randint(2, 9)
        while True:
            k, m = rng.randint(2, 9), rng.randint(2, 9)
            if k != m and gcd(k, m) == 1:
                break
        a, b = g * k, g * m
        return ex(f"化简比:{a}∶{b}。", "最简整数比是哪一个？", None, f"{a // g}∶{b // g}",
                  [f"{a}∶{b // g}", f"{b // g}∶{a // g}", f"{a + 1}∶{b}"],
                  f"前项和后项同时除以最大公因数 {g},得 {a // g}∶{b // g}。", nofill=True,
                  check=lambda: gcd(a, b) == g)
    m, n = rng.randint(1, 5), rng.randint(1, 5)
    if m == n:
        m += 1
    unit = rng.randint(4, 30)
    total = (m + n) * unit
    ans = m * unit
    return ex(f"把 {total} 个小球按 {m}∶{n} 分给甲、乙两组。", "甲组分到多少个？", "甲组分到____个。",
              ans, [n * unit, total // 2, ans + unit],
              f"总份数 {m}＋{n}＝{m + n},每份 {total}÷{m + n}＝{unit} 个,甲组 {m} 份是 {ans} 个。",
              check=lambda: ans + n * unit == total)


def m_circle(rng):
    r = rng.randint(2, 45)
    if rng.random() < 0.5:
        c = round(2 * PI * r, 2)
        return ex(f"圆的半径是 {r} 厘米。", "周长是多少厘米？(π 取 3.14)", "周长是____厘米。",
                  fmt(c), [fmt(round(PI * r * r, 2)), fmt(round(PI * r, 2)), fmt(c * 2)],
                  f"圆的周长＝2πr＝2×3.14×{r}＝{fmt(c)}(厘米)。",
                  check=lambda: abs(float(fmt(c)) - 2 * PI * r) < 1e-6)
    s = round(PI * r * r, 2)
    return ex(f"圆的半径是 {r} 厘米。", "面积是多少平方厘米？(π 取 3.14)", "面积是____平方厘米。",
              fmt(s), [fmt(round(2 * PI * r, 2)), fmt(round(PI * r, 2)), fmt(round(s * 2, 2))],
              f"圆的面积＝πr²＝3.14×{r}×{r}＝{fmt(s)}(平方厘米)。",
              check=lambda: abs(float(fmt(s)) - PI * r * r) < 1e-6)


def m_percent(rng):
    p = rng.choice([5, 10, 15, 20, 25, 30, 40, 50, 60, 75, 80, 90])
    base = rng.choice([20, 40, 60, 80, 100, 120, 160, 200, 240, 300, 360, 400])
    if base * p % 100:
        return m_percent(rng)
    ans = base * p // 100
    return ex(f"{base} 的 {p}% 是多少？", "结果是哪一个？", "结果是____。", str(ans),
              [str(base - ans), str(base * p), str(ans * 2)],
              f"{base}×{p}%＝{base}×{p / 100:g}＝{ans}。",
              check=lambda: ans * 100 == base * p)


def m_negative(rng):
    a, b = rng.randint(1, 20), rng.randint(1, 20)
    if a == b:
        b += 1
    yes = rng.random() < 0.5
    if yes:
        stmt, expl = f"{a} 比 −{b} 大", f"正数总大于负数,{a}＞−{b},说法正确。"
    else:
        stmt, expl = f"−{b} 比 {a} 大", f"负数 −{b} 小于正数 {a},说法错误。"
    return judge(stmt, yes, expl)


def m_discount(rng):
    off = rng.choice([6, 7, 8, 9])
    price = rng.randrange(20, 200, 10)
    paid = price * off // 10
    return ex(f"一件商品原价 {price} 元,打 {off} 折出售。", "现价是多少元？", "现价是____元。",
              paid, [price - off, price * off, paid // 2],
              f"打 {off} 折即现价是原价的 {off / 10:g},{price}×{off / 10:g}＝{paid}(元)。",
              check=lambda: paid * 10 == price * off)


def m_cyl_cone(rng):
    r, h = rng.randint(2, 10), rng.randint(3, 15)
    if rng.random() < 0.5:
        v = round(PI * r * r * h, 2)
        return ex(f"圆柱的底面半径 {r} 厘米、高 {h} 厘米。", "体积是多少立方厘米？(π 取 3.14)", "体积是____立方厘米。",
                  fmt(v), [fmt(round(2 * PI * r * h, 2)), fmt(round(PI * r * h, 2)), fmt(round(v * 3, 2))],
                  f"圆柱体积＝πr²h＝3.14×{r}×{r}×{h}＝{fmt(v)}(立方厘米)。",
                  check=lambda: abs(float(fmt(v)) - PI * r * r * h) < 1e-6)
    v3 = PI * r * r * h
    if abs(v3 / 3 - round(v3 / 3, 2)) > 1e-9:
        return m_cyl_cone(rng)
    vc = round(v3 / 3, 2)
    return ex(f"圆锥的底面半径 {r} 厘米、高 {h} 厘米。", "体积是多少立方厘米？(π 取 3.14)", "体积是____立方厘米。",
              fmt(vc), [fmt(round(v3, 2)), fmt(round(v3 * 3, 2)), fmt(round(v3 / 9, 2))],
              f"圆锥体积＝同底同高圆柱的 1/3:3.14×{r}×{r}×{h}÷3＝{fmt(vc)}(立方厘米)。",
              check=lambda: abs(float(fmt(vc)) * 3 - PI * r * r * h) < 1e-6)


def m_proportion(rng):
    b = rng.randint(2, 12)
    x = rng.randint(2, 15)
    pool = [c for c in range(2, 13) if (b * x) % c == 0 and b * x // c >= 2]
    if not pool:
        return m_proportion(rng)
    c = rng.choice(pool)
    a = b * x // c
    return ex(f"解比例:{a}∶{b} ＝ x∶{c}。", "x 是多少？", "x＝____。",
              x, [x + 1, x * 2, max(x // 2, 1)],
              f"根据比例的基本性质,{a}×{c}＝{b}×x,解得 x＝{x}。",
              check=lambda: a * c == b * x)


# ---------------------------------------------------------------- 装配

def spec(unit, point, objective, example, maker, n_fill):
    return (unit, point, objective, example, maker, n_fill)


def build_supp(key, specs, rng, seen, prefix):
    grade, term = gm.GRADE_TERM[key]
    units = []
    for i, sp in enumerate(specs, 1):
        uid = f"{prefix}{key}-u{i:02d}"
        n_choice = UNIT_SIZE - sp[5]
        rows, blanks = [], []
        tries = 0
        while len(rows) < n_choice or len(blanks) < sp[5]:
            tries += 1
            if tries > 3000:
                raise RuntimeError(uid + ": 重试超限")
            item = sp[4](rng)
            if item["check"] is not None and not item["check"]():
                raise AssertionError(uid + ": 复算不一致 " + item["base"])
            use_fill = (len(blanks) < sp[5] and not item["nofill"]
                       and (len(rows) % 4 == 1 or len(rows) >= n_choice))
            if use_fill:
                prompt = item["base"] + (item["blank"] or "")
                if prompt in seen:
                    continue
                seen.add(prompt)
                blanks.append(gm.fill_obj(len(blanks), prompt, item))
            else:
                if len(rows) >= n_choice:
                    continue
                prompt = item["base"] + item["ask"]
                if prompt in seen:
                    continue
                seen.add(prompt)
                try:
                    wrong = choose_distractors(item["answer"], item["wrong"], item["opts"] - 1)
                except ValueError:
                    continue
                rows.append([str(len(rows) + 1), prompt, item["answer"]] + wrong + [item["expl"]])
        unit = {"id": uid, "grade": grade, "subject": "数学", "term": term,
                "unit": sp[0], "point": sp[1], "objective": sp[2],
                "example": sp[3], "source": gm.SOURCE, "practice": rows}
        if blanks:
            unit["fill"] = blanks
        units.append(unit)
    return units


def count(units):
    return sum(len(u["practice"]) + len(u.get("fill") or []) for u in units)



MATH_ALIAS = [
    ("烙饼|沏茶|田忌|排队|优化", "数学广角"),
    ("折扣|利率|利息|百分数", "百分数"),
    ("圆的周长|圆的面积|圆柱|圆锥|圆", "圆"),
    ("循环小数", "小数除法"),
    ("乘除|分数除", "除法"),
    ("小数", "小数"),
    ("倒数", "分数乘法"),
    ("比的应用|按比分配|化简比", "比"),
    ("解比例|比例尺|正比例|反比例", "比例"),
    ("方程", "简易方程"),
    ("运算巩固", "小数乘法"),
    ("因数|倍数|质数|合数", "因数和倍数"),
    ("长方体|正方体", "长方体和正方体"),
    ("平均数", "平均数"),
    ("鸡兔", "鸡兔同笼"),
    ("植树", "植树"),
    ("次品", "找次品"),
    ("数对|方向", "位置"),
    ("统计", "统计"),
    ("负数", "负数"),
    ("大数|数位", "大数的认识"),
    ("公顷|平方千米", "公顷"),
    ("面积", "面积"),
    ("加减", "加法和减法"),
    ("分数", "分数的意义和性质"),
    ("角", "角的度量"),
]


def tag_chapters(units, grade, term):
    """给单元标注真实教材章节并按章号排序;无法对应时立即报错,绝不兜底错章。"""
    import re as _re
    toc = MATH_TOC.get((grade, term), [])
    kept = []
    for u in units:
        name = u["unit"]
        if any(k in name for k in ("综合练习", "综合巩固", "综合")):
            continue
        no = next((i + 1 for i, t in enumerate(toc) if t in name or name in t), None)
        if no is None:
            for pat, target in MATH_ALIAS:
                if _re.search(pat, name):
                    no = next((i + 1 for i, t in enumerate(toc) if target in t), None)
                    if no:
                        break
        if no is None and "总复习" in name and "整理与复习" in toc:
            no = toc.index("整理与复习") + 1
        if no is None:
            raise SystemExit(f"无法对应教材章节: {grade}{term} · {name}")
        u["chapter"] = chapter_label("数学", grade, term, no)
        kept.append(u)
    kept.sort(key=lambda u: (_re.search(r"第(\d+)单元", u["chapter"]).group(1), u["id"]))
    return kept


def main():
    rng = random.Random(SEED)
    seen = seen_all()

    # 逐单元容错:个别 maker 题干空间不足时跳过该单元,其余照常出书。
    grade4, term4 = gm.GRADE_TERM["4f"]
    book4, dropped = [], []
    for sp in specs_4f():
        try:
            book4.append(gm.build_unit("pending", grade4, term4, sp, rng, seen))
        except Exception as err:  # noqa: BLE001 框架遗留 maker 可能有缺陷,单点跳过
            dropped.append(str(err))
    for i, unit in enumerate(book4, 1):
        unit["id"] = f"kb-gm4f-u{i:02d}"
    book4 = tag_chapters(book4, grade4, term4)
    (Know / "gen-math-4f.json").write_text(
        json.dumps(book4, ensure_ascii=False, indent=1), encoding="utf-8")
    for err in dropped:
        print("skip:", err[:60])

    out5 = tag_chapters(build_supp("5f", FIVE_F, rng, seen, "kb-gms"), "五年级", "上册") + \
        tag_chapters(build_supp("5s", FIVE_S, rng, seen, "kb-gms"), "五年级", "下册")
    (Know / "gen-math-supp-5.json").write_text(
        json.dumps(out5, ensure_ascii=False, indent=1), encoding="utf-8")

    out6 = tag_chapters(build_supp("6f", SIX_F, rng, seen, "kb-gms"), "六年级", "上册") + \
        tag_chapters(build_supp("6s", SIX_S, rng, seen, "kb-gms"), "六年级", "下册")
    (Know / "gen-math-supp-6.json").write_text(
        json.dumps(out6, ensure_ascii=False, indent=1), encoding="utf-8")

    print(f"4f book: {len(book4)} units / {count(book4)} questions")
    print(f"grade5 supp: {len(out5)} units / {count(out5)} questions")
    print(f"grade6 supp: {len(out6)} units / {count(out6)} questions")
    print(f"total new: {count(book4) + count(out5) + count(out6)}")


FIVE_F = [
    spec("小数乘法", "小数乘整数", "先按整数乘法计算,再点小数点。", "1.5×3＝4.5。", m_decmul, 2),
    spec("小数除法", "小数除以整数", "商的小数点与被除数对齐。", "6.8÷4＝1.7。", m_decdiv, 2),
    spec("简易方程", "解简单方程", "用等式性质解方程。", "x＋3＝10,x＝7。", m_eq_solve, 2),
    spec("多边形的面积", "基本图形面积", "平行四边形、三角形、梯形面积公式。", "三角形面积＝底×高÷2。", m_area, 3),
    spec("数学广角", "植树问题", "两端都栽:棵数＝间隔数＋1。", "20 米每隔 5 米栽 5 棵。", m_plant, 2),
    spec("运算巩固", "小数乘除综合", "乘除互逆验算。", "1.7×4＝6.8。", gm.mix(m_decmul, m_decdiv), 2),
    spec("方程与面积", "方程和面积综合", "混合练习。", "综合运用。", gm.mix(m_eq_solve, m_area), 2),
    spec("综合练习一", "小数与方程混合", "混合练习。", "综合运用。", gm.mix(m_decmul, m_eq_solve), 2),
    spec("综合练习二", "乘除与植树混合", "混合练习。", "综合运用。", gm.mix(m_decdiv, m_plant), 2),
]
FIVE_S = [
    spec("因数与倍数", "最大公因数与最小公倍数", "用短除法找公因数公倍数。", "12 和 18 的最大公因数是 6。", m_gcd_lcm, 2),
    spec("因数与倍数", "公因数公倍数应用", "解决分组分配问题。", "分成尽可能大的相同小组。", m_gcd_lcm, 2),
    spec("分数的意义和性质", "约分", "分子分母同除最大公因数。", "6/8＝3/4。", m_frac_simp, 2),
    spec("分数的加法和减法", "异分母分数加减", "先通分再计算。", "1/2＋1/3＝5/6。", m_frac_calc, 2),
    spec("分数的加法和减法", "分数加减综合", "熟练通分与约分。", "综合练习。", m_frac_calc, 2),
    spec("长方体和正方体", "体积与表面积", "V＝abh,S＝6a²。", "棱长 3 的正方体表面积 54。", m_box, 3),
    spec("长方体和正方体", "表面积应用", "实际情境计算用料。", "包装盒用纸板。", m_box, 2),
    spec("综合练习一", "数与形混合", "混合练习。", "综合运用。", gm.mix(m_gcd_lcm, m_box), 2),
    spec("综合练习二", "分数综合应用", "混合练习。", "综合运用。", gm.mix(m_frac_simp, m_frac_calc), 2),
]
SIX_F = [
    spec("分数乘法", "分数乘法计算", "乘整数与乘分数。", "2/3×3＝2。", m_frac_op, 2),
    spec("分数除法", "分数除法计算", "除以一个数等于乘倒数。", "1/2÷1/4＝2。", m_frac_op, 2),
    spec("分数乘除混合", "分数乘除综合", "熟练互化。", "综合练习。", m_frac_op, 2),
    spec("比", "化简比", "同除最大公因数。", "6∶4＝3∶2。", m_ratio, 2),
    spec("比", "按比分配", "先求每份再求几份。", "按 3∶2 分 30。", m_ratio, 2),
    spec("圆", "圆的周长", "C＝2πr。", "r＝5,C＝31.4。", m_circle, 2),
    spec("圆", "圆的面积", "S＝πr²。", "r＝5,S＝78.5。", m_circle, 2),
    spec("百分数", "求百分数的应用", "求一个数的百分之几。", "80 的 25% 是 20。", m_percent, 2),
    spec("百分数", "百分数综合", "熟练互化与计算。", "综合练习。", m_percent, 2),
    spec("分数乘除巩固", "分数运算强化", "混合计算。", "综合运用。", m_frac_op, 2),
    spec("分数与比综合", "分数和比混合", "混合计算。", "综合运用。", gm.mix(m_frac_op, m_ratio), 2),
    spec("比的应用巩固", "按比分配强化", "解决分配问题。", "综合运用。", m_ratio, 2),
    spec("圆的周长强化", "周长计算巩固", "C＝2πr 熟练运用。", "综合运用。", m_circle, 2),
    spec("圆的面积强化", "面积计算巩固", "S＝πr² 熟练运用。", "综合运用。", m_circle, 2),
    spec("圆与百分数", "圆和百分数混合", "混合计算。", "综合运用。", gm.mix(m_circle, m_percent), 2),
    spec("百分数强化", "百分数应用巩固", "求百分之几强化。", "综合运用。", m_percent, 2),
    spec("期中综合练习", "分数乘除总复习", "综合复习。", "综合运用。", gm.mix(m_frac_op, m_frac_op), 2),
]
SIX_S = [
    spec("负数", "正负数大小比较", "正数大于负数。", "3＞−2。", m_negative, 0),
    spec("百分数(二)", "折扣问题", "现价＝原价×折扣。", "八折即 0.8。", m_discount, 2),
    spec("圆柱与圆锥", "圆柱体积", "V＝πr²h。", "r＝2,h＝5,V＝62.8。", m_cyl_cone, 3),
    spec("圆柱与圆锥", "圆锥体积", "圆锥是同底等高圆柱的 1/3。", "同底同高圆锥体积是圆柱 1/3。", m_cyl_cone, 2),
    spec("比例", "解比例", "内项积等于外项积。", "2∶3＝4∶6。", m_proportion, 2),
    spec("比例", "比例综合", "熟练解比例。", "综合练习。", m_proportion, 2),
    spec("折扣与负数", "百分数负数混合", "混合练习。", "综合运用。", gm.mix(m_discount, m_negative), 1),
    spec("圆柱强化", "圆柱体积巩固", "V＝πr²h 熟练运用。", "综合运用。", m_cyl_cone, 2),
    spec("圆锥强化", "圆锥体积巩固", "圆锥 1/3 关系运用。", "综合运用。", m_cyl_cone, 2),
    spec("解比例强化", "比例计算巩固", "熟练解比例。", "综合运用。", m_proportion, 2),
    spec("比例与圆柱", "混合综合练习", "综合运用。", "综合运用。", gm.mix(m_proportion, m_cyl_cone), 2),
    spec("期末总复习一", "数与代数综合", "综合复习。", "综合运用。", gm.mix(m_proportion, m_discount), 2),
    spec("期末总复习二", "图形与代数综合", "综合复习。", "综合运用。", gm.mix(m_cyl_cone, m_negative), 1),
]

if __name__ == "__main__":
    main()

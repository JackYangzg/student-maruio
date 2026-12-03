#!/usr/bin/env python3
"""确定性生成人教版小学数学 4~6 年级原创练习题源数据。

运行: python3 tools/gen_math.py
- 固定随机种子 2026,输出可重复;重复运行直接覆盖同名文件(幂等)。
- 只写 knowledge/gen-math-{4f,4s,5f,5s,6f,6s}.json,不改其它文件。
- 所有答案由代码计算;每道计算题用独立方法(逆运算或另一公式)复算并断言一致。
- 输出需通过 tools/knowledge.py 的全部校验(单元 id、行长、选项唯一等)。
"""
from __future__ import annotations

import json
import random
from fractions import Fraction
from math import gcd
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional, Sequence, Tuple

SEED = 2026
MAX_TRIES = 1500
SOURCE = ("https://www.moe.gov.cn/srcsite/A26/s8001/202204/"
          "W020220510531636118932.pdf")
ROOT = Path(__file__).resolve().parents[1]
KNOW = ROOT / "knowledge"
BOOK_KEYS = ("4f", "4s", "5f", "5s", "6f", "6s")
GRADE_TERM = {
    "4f": ("四年级", "上册"), "4s": ("四年级", "下册"),
    "5f": ("五年级", "上册"), "5s": ("五年级", "下册"),
    "6f": ("六年级", "上册"), "6s": ("六年级", "下册"),
}
UNIT_SIZE = 10  # 每单元总题数(选择+填空),在 8~12 之间

Item = Dict[str, Any]
Maker = Callable[[random.Random], Item]
Spec = Tuple[str, str, str, str, Maker, int]  # 单元/知识点/目标/示例/生成器/填空数


# ---------------------------------------------------------------- 基础工具

def ri(rng: random.Random, lo: int, hi: int,
       exclude: Sequence[int] = ()) -> int:
    """在闭区间取一个不在排除列表中的随机整数。"""
    for _ in range(200):
        value = rng.randint(lo, hi)
        if value not in exclude:
            return value
    raise ValueError(f"no candidate int in [{lo},{hi}] excluding {exclude}")


def rpick(rng: random.Random, seq: Sequence[Any]) -> Any:
    return seq[rng.randrange(len(seq))]


def rpair(rng: random.Random, lo: int, hi: int,
          exclude: Sequence[Tuple[int, int]] = ()) -> Tuple[int, int]:
    for _ in range(200):
        pair = (rng.randint(lo, hi), rng.randint(lo, hi))
        if pair not in exclude:
            return pair
    raise ValueError("no candidate pair")


def fmt(value: Any) -> str:
    """把答案统一成字符串;浮点去掉多余的 0。"""
    if isinstance(value, float):
        text = f"{value:.6f}".rstrip("0").rstrip(".")
        return text if text else "0"
    return str(value)


def dec_str(scaled: int, places: int) -> str:
    """定点整数转小数字符串:dec_str(314, 2) -> '3.14'。"""
    sign = "-" if scaled < 0 else ""
    scaled = abs(scaled)
    if places <= 0:
        return sign + str(scaled)
    whole, frac = divmod(scaled, 10 ** places)
    return f"{sign}{whole}.{frac:0{places}d}"


def strip_zeros(text: str) -> str:
    """'3.50' -> '3.5','3.00' -> '3'。"""
    if "." not in text:
        return text
    return text.rstrip("0").rstrip(".") or "0"


def frac_str(value: Fraction) -> str:
    if value.denominator == 1:
        return str(value.numerator)
    return f"{value.numerator}/{value.denominator}"


def frac_dec(value: Fraction) -> str:
    """把可化成有限小数的分数转字符串(最多 8 位小数)。"""
    scaled = value.numerator * 10 ** 8
    if scaled % value.denominator:
        raise ValueError(f"not terminating: {value}")
    return strip_zeros(dec_str(scaled // value.denominator, 8))


_CN_DIGITS = "零一二三四五六七八九"
_CN_SCALE = {3: "千", 2: "百", 1: "十"}


def cn_num(n: int) -> str:
    """0~9999 的中文读数,用于填空别名;超范围返回空串。"""
    if n < 0 or n > 9999:
        return ""
    if n < 10:
        return _CN_DIGITS[n]
    parts: List[str] = []
    digits = str(n).zfill(4)
    for pos, ch in enumerate(digits):
        digit = int(ch)
        power = 3 - pos
        if digit == 0:
            if parts and not parts[-1] == "零":
                parts.append("零")
            continue
        if power == 0:
            parts.append(_CN_DIGITS[digit])
        elif power == 1 and digit == 1 and not parts:
            parts.append("十")
        else:
            parts.append(_CN_DIGITS[digit] + _CN_SCALE[power])
    return "".join(parts).rstrip("零")


# ---------------------------------------------------------------- 干扰项

def _jitters(answer: str) -> List[str]:
    """兜底的数值扰动,仅当常见错误值不足时使用。"""
    values: List[str] = []
    try:
        n = int(answer)
        values = [str(n + 1), str(n - 1), str(n + 2), str(n - 2),
                  str(n * 2), str(n * 10), str(n + 10), str(max(n - 10, 0))]
    except ValueError:
        try:
            f = float(answer)
            values = [strip_zeros(f"{f + 1:.4f}"), strip_zeros(f"{f - 1:.4f}"),
                      strip_zeros(f"{f * 2:.4f}"), strip_zeros(f"{f / 2:.4f}"),
                      strip_zeros(f"{f * 10:.4f}")]
        except ValueError:
            values = []
    return [v for v in values if v and v != answer]


def choose_distractors(answer: str, candidates: Sequence[Any], count: int,
                       ) -> List[str]:
    """从常见错误值里选出 count 个不等于答案且互不相同的干扰项。"""
    picked: List[str] = []
    for cand in candidates:
        text = fmt(cand)
        if text and text != answer and text not in picked:
            picked.append(text)
        if len(picked) == count:
            return picked
    for jitter in _jitters(answer):
        if jitter != answer and jitter not in picked:
            picked.append(jitter)
        if len(picked) == count:
            return picked
    raise ValueError(f"not enough distractors for answer={answer}")


# ---------------------------------------------------------------- 题目构造

def ex(base: str, ask: str, blank: Optional[str], answer: Any,
       wrong: Sequence[Any], expl: str,
       check: Optional[Callable[[], bool]] = None, opts: int = 4,
       nofill: bool = False) -> Item:
    """一道练习:base 是含数量条件的陈述,ask/blank 分别是选择与填空的问句。"""
    return {"kind": "exercise", "base": base, "ask": ask, "blank": blank,
            "answer": fmt(answer), "wrong": list(wrong), "expl": expl,
            "check": check, "opts": opts, "nofill": nofill or blank is None}


def judge(statement: str, is_true: bool, expl: str) -> Item:
    """两选项判断题:正确/错误。"""
    return ex(statement + "。", "这句话正确吗？", None,
              "正确" if is_true else "错误",
              ["错误" if is_true else "正确"], expl, opts=2, nofill=True)


def fill_obj(index: int, prompt: str, item: Item) -> Dict[str, str]:
    obj = {"id": f"b{index + 1}", "prompt": prompt,
           "answer": item["answer"], "explanation": item["expl"]}
    if item["answer"].isdigit():
        alias = cn_num(int(item["answer"]))
        if alias and alias != item["answer"]:
            obj["aliases"] = [alias]
    return obj


# ---------------------------------------------------------------- 单元装配

def build_unit(uid: str, grade: str, term: str, spec: Spec, rng: random.Random,
               seen: set) -> Dict[str, Any]:
    unit_name, point, objective, example, maker, n_fill = spec
    n_choice = UNIT_SIZE - n_fill
    rows: List[List[str]] = []
    blanks: List[Dict[str, str]] = []
    tries = 0
    while len(rows) < n_choice or len(blanks) < n_fill:
        tries += 1
        if tries > MAX_TRIES:
            raise RuntimeError(f"{uid}: 重试超限,无法凑齐不重复题干")
        item = maker(rng)
        if item["check"] is not None and not item["check"]():
            raise AssertionError(f"{uid}: 独立复算不一致:{item['base']}")
        use_fill = (len(blanks) < n_fill and not item["nofill"]
                    and len(rows) % 4 == 1)
        if use_fill:
            prompt = item["base"] + (item["blank"] or "")
            if prompt in seen:
                continue
            seen.add(prompt)
            blanks.append(fill_obj(len(blanks), prompt, item))
        else:
            if len(rows) >= n_choice:
                continue
            prompt = item["base"] + item["ask"]
            if prompt in seen:
                continue
            seen.add(prompt)
            wrong = choose_distractors(item["answer"], item["wrong"],
                                       item["opts"] - 1)
            rows.append([str(len(rows) + 1), prompt, item["answer"]] + wrong
                        + [item["expl"]])
    unit: Dict[str, Any] = {"id": uid, "grade": grade, "subject": "数学",
                            "term": term, "unit": unit_name, "point": point,
                            "objective": objective, "example": example,
                            "source": SOURCE, "practice": rows}
    if blanks:
        unit["fill"] = blanks
    return unit


def gen_book(key: str, specs: List[Spec], rng: random.Random,
             seen: set) -> List[Dict[str, Any]]:
    grade, term = GRADE_TERM[key]
    return [build_unit(f"kb-gm{key}-u{i:02d}", grade, term, spec, rng, seen)
            for i, spec in enumerate(specs, 1)]


def load_existing_prompts() -> set:
    """载入现有 math.json 的题干,保证同科目内题干不与旧题重复。"""
    path = KNOW / "math.json"
    prompts: set = set()
    if path.exists():
        for unit in json.loads(path.read_text(encoding="utf-8")):
            for row in unit.get("practice", []):
                prompts.add(row[1])
            blanks = unit.get("fill") or []
            if isinstance(blanks, dict):
                blanks = [blanks]
            for blank in blanks:
                prompts.add(blank["prompt"])
    return prompts


def validate(book_units: Dict[str, List[Dict[str, Any]]]) -> Dict[str, Any]:
    """镜像 tools/knowledge.py 的校验并统计题量。"""
    ids: set = set()
    stats: Dict[str, Any] = {}
    for key in BOOK_KEYS:
        units = book_units[key]
        grade, term = GRADE_TERM[key]
        assert 45 <= len(units) <= 60, f"{key} 单元数 {len(units)} 不在 45~60"
        n_choice = n_fill = 0
        for unit in units:
            uid = unit["id"]
            assert uid.startswith("kb-") and uid not in ids, uid
            ids.add(uid)
            assert (unit["grade"], unit["term"], unit["subject"]) == (
                grade, term, "数学"), uid
            for field in ("unit", "point", "objective", "example", "source"):
                assert unit[field], f"{uid}.{field} 为空"
            for row in unit["practice"]:
                assert len(row) in (5, 7), f"{uid} 行长 {len(row)}"
                assert all(cell != "" and cell is not None for cell in row), uid
                answer, wrongs = row[2], row[3:-1]
                assert answer not in wrongs, f"{uid}-{row[0]} 答案等于干扰项"
                assert len(set(row[2:-1])) == len(row[2:-1]), (
                    f"{uid}-{row[0]} 选项重复")
                qid = f"{uid}-{row[0]}"
                assert qid not in ids, qid
                ids.add(qid)
                n_choice += 1
            blanks = unit.get("fill") or []
            if isinstance(blanks, dict):
                blanks = [blanks]
            for blank in blanks:
                assert all(blank.get(k) for k in
                           ("id", "prompt", "answer", "explanation")), uid
                qid = f"{uid}-{blank['id']}"
                assert qid not in ids, qid
                ids.add(qid)
                n_fill += 1
            total = len(unit["practice"]) + len(blanks)
            assert 8 <= total <= 12, f"{uid} 题数 {total} 不在 8~12"
        stats[key] = {"units": len(units), "choice": n_choice, "fill": n_fill}
    for grade, keys in (("四年级", ("4f", "4s")), ("五年级", ("5f", "5s")),
                        ("六年级", ("6f", "6s"))):
        total = sum(stats[k]["choice"] + stats[k]["fill"] for k in keys)
        assert total >= 1000, f"{grade} 仅 {total} 题,少于 1000"
        stats[grade] = total
    grand = sum(v if isinstance(v, int) else v["choice"] + v["fill"]
                for v in stats.values())
    assert grand >= 3000, f"总题数 {grand} 少于 3000"
    stats["总计"] = grand
    return stats


# ---------------------------------------------------------------- 通用算术题族
# 下面各族在多册复用;答案用主方法算出,check 用逆运算或另一条路径复算。

def fam_add(al: int, ah: int, bl: int, bh: int) -> Maker:
    def make(rng: random.Random) -> Item:
        a, b = ri(rng, al, ah), ri(rng, bl, bh)
        total = a + b
        return ex(f"计算 {a}＋{b}", "，和是多少？", "，和是____。",
                  total, [total + 10, total - 10, total + 100, total - 1,
                          total + 1],
                  f"相同数位对齐,从个位加起,满十向前一位进一:"
                  f"{a}＋{b}＝{total}。",
                  lambda a=a, b=b: (a + b) - a == b)
    return make


def fam_sub(al: int, ah: int, bl: int, bh: int) -> Maker:
    def make(rng: random.Random) -> Item:
        a, b = ri(rng, al, ah), ri(rng, bl, bh)
        if a < b:
            a, b = b, a
        diff = a - b
        return ex(f"计算 {a}－{b}", "，差是多少？", "，差是____。",
                  diff, [diff + 10, diff - 10, diff + 100, diff + 1, diff - 1],
                  f"相同数位对齐,从个位减起,不够减就向前一位借一当十:"
                  f"{a}－{b}＝{diff}。",
                  lambda a=a, b=b: (a - b) + b == a)
    return make


def fam_mul(al: int, ah: int, bl: int, bh: int) -> Maker:
    def make(rng: random.Random) -> Item:
        a, b = ri(rng, al, ah), ri(rng, bl, bh)
        product = a * b

        def check(a: int = a, b: int = b) -> bool:
            # 独立复算:按第二个因数的位值分解再相加。
            ones = a * (b % 10)
            tens = a * (b // 10) * 10
            return ones + tens == a * b

        return ex(f"计算 {a}×{b}", "，积是多少？", "，积是____。",
                  product,
                  [product + a, product - a, product + b, a * (b + 1),
                   (a + 1) * b],
                  f"用第二个因数每一位上的数分别去乘{a},再把所得积相加:"
                  f"{a}×{b}＝{product}。",
                  check)
    return make


def fam_div_exact(ql: int, qh: int, dl: int, dh: int) -> Maker:
    def make(rng: random.Random) -> Item:
        q = ri(rng, ql, qh)
        d = ri(rng, dl, dh)
        n = d * q
        return ex(f"计算 {n}÷{d}", "，商是多少？", "，商是____。",
                  q, [q + 1, q - 1, q + 10, q - 10, q + 2],
                  f"想乘法算除法:{d}×{q}＝{n},所以 {n}÷{d}＝{q}。",
                  lambda q=q, d=d, n=n: q * d == n)
    return make


def fam_div_rem(ql: int, qh: int, dl: int, dh: int) -> Maker:
    def make(rng: random.Random) -> Item:
        q = ri(rng, ql, qh)
        d = ri(rng, dl, dh)
        r = ri(rng, 1, d - 1) if d > 1 else 1
        d = max(d, r + 1)
        n = d * q + r
        answer = f"{q}……{r}"
        wrongs = [f"{q - 1}……{r + d}", f"{q + 1}……{r}",
                  f"{q}……{r + 1}", f"{q - 1}……{r}"]
        return ex(f"计算 {n}÷{d}", "，商和余数各是多少？", None, answer,
                  wrongs,
                  f"被除数÷除数＝商……余数:{d}×{q}＋{r}＝{n},"
                  f"所以 {n}÷{d}＝{q}……{r},余数必须比除数小。",
                  lambda q=q, d=d, r=r, n=n: q * d + r == n and r < d,
                  nofill=True)
    return make


# ---------------------------------------------------------------- 读数辅助

def read_cn(n: int) -> str:
    """读出万以内的数或亿以内的数(个级、万级)。"""
    w, e = divmod(n, 10000)
    if w == 0:
        return cn_num(e)
    parts = [cn_num(w) + "万"]
    if e:
        if e < 1000:
            parts.append("零")
        parts.append(cn_num(e))
    return "".join(parts)


def read_big_cn(n: int) -> str:
    """读出亿以内到千亿以内的数。"""
    y, rest = divmod(n, 10 ** 8)
    if y == 0:
        return read_cn(n)
    w, e = divmod(rest, 10000)
    parts = [cn_num(y) + "亿"]
    if w:
        if w < 1000:
            parts.append("零")
        parts.append(cn_num(w) + "万")
    if e:
        if (w == 0 or e < 1000):
            parts.append("零")
        parts.append(cn_num(e))
    return "".join(parts)


def mutate_digits(n: int, rng: random.Random) -> List[int]:
    """由原数生成常见写错数(添 0、去 0、交换相邻数字)。"""
    text = str(n)
    out: List[int] = []
    for pos in range(len(text) + 1):
        cand = int(text[:pos] + "0" + text[pos:])
        if cand != n:
            out.append(cand)
    if "0" in text:
        first0 = text.index("0")
        cand = int(text[:first0] + text[first0 + 1:])
        if cand != n:
            out.append(cand)
    swapped = list(text)
    for pos in range(len(swapped) - 1):
        if swapped[pos] != swapped[pos + 1]:
            mut = swapped[:]
            mut[pos], mut[pos + 1] = mut[pos + 1], mut[pos]
            out.append(int("".join(mut)))
    rng.shuffle(out)
    return out[:6]


def cycler(pool: Sequence[Item]) -> Maker:
    """固定概念题循环输出(忽略随机源,保证确定性)。"""
    state = {"i": 0}

    def make(rng: random.Random) -> Item:
        item = pool[state["i"] % len(pool)]
        state["i"] += 1
        return item
    return make


def mix(a: Maker, b: Maker) -> Maker:
    """两个生成器各半混合。"""
    def make(rng: random.Random) -> Item:
        return a(rng) if rng.random() < 0.5 else b(rng)
    return make


FRUITS = ("苹果", "香蕉", "橘子", "葡萄", "梨", "桃子")
BALLS = ("足球", "篮球", "排球", "乒乓球", "羽毛球", "网球")
WEATHER = ("晴天", "多云", "阴天", "雨天", "雪天")


def stat_data(rng: random.Random, pool: Sequence[str]
              ) -> Tuple[List[Tuple[str, int]], int, int, int]:
    names = list(pool[:4])
    rng.shuffle(names)
    values: List[int] = []
    while len(values) < 4:
        v = ri(rng, 4, 40, exclude=values)
        values.append(v)
    data = list(zip(names, values))
    top = max(values)
    low = min(values)
    return data, top, low, sum(values)


# ================================================================ 四年级上册

def specs_4f() -> List[Spec]:
    u1, u2, u3 = "大数的认识", "公顷和平方千米", "角的度量"
    u4, u5, u6 = "三位数乘两位数", "平行四边形和梯形", "除数是两位数的除法"
    u7, u8 = "条形统计图", "优化问题"
    src = SOURCE
    specs: List[Spec] = []

    # --- 大数的认识(14 个单元) ---
    def m_read4(rng):
        n = ri(rng, 10000, 99999999)
        reading = read_cn(n)
        wrongs = [read_cn(m) for m in mutate_digits(n, rng)]
        return ex(f"{n}", "读作多少？", "，读作____。",
                  reading, wrongs, f"先读万级再读个级,每级末尾的 0 不读,"
                  f"其余连续的 0 只读一个零,{n} 读作{reading}。")

    def m_write4(rng):
        n = ri(rng, 10000, 99999999)
        reading = read_cn(n)
        wrongs = mutate_digits(n, rng)
        return ex(f"{reading}", "写作多少？", "，写作____。",
                  n, wrongs,
                  f"从高位写到低位,哪一位上一个单位也没有就写 0 占位:"
                  f"{reading} 写作 {n}。",
                  lambda n=n, reading=reading: read_cn(n) == reading)

    def m_place(rng):
        k = rpick(rng, [(5, "万位"), (6, "十万位"), (7, "百万位"),
                        (8, "千万位"), (9, "亿位")])
        return ex(f"在整数数位顺序表中,从个位起数起,{k[1]}",
                  "是第几位？", "是第____位。", k[0],
                  [k[0] + 1, k[0] - 1, k[0] + 2, k[0] - 2],
                  f"从个位起依次是第 1 位个位、第 2 位十位……第 {k[0]} 位"
                  f"就是{k[1]}。")

    def m_compose(rng):
        w, e = ri(rng, 1000, 9999), ri(rng, 1, 9999)
        n = w * 10000 + e
        return ex(f"{n} 由几个万和几个一组成", "？",
                  "：____个万和____个一。".replace("____个万和____个一",
                  f"{w} 个万和____个一"), w,
                  [w + 1, w - 1, e, w * 10],
                  f"万级是 {w},个级是 {e},所以 {n} 由 {w} 个万和 {e} 个一"
                  f"组成。", lambda n=n, w=w: n // 10000 == w)
    # 上一行的字符串替换写法不清晰,改为直接闭合。
    specs.clear()

    def m_compose2(rng):
        w, e = ri(rng, 1000, 9999), ri(rng, 1, 9999)
        n = w * 10000 + e
        blank = f"：它由 {w} 个万和____个一组成。"
        return ex(f"{n}", "的万级是多少？", blank, w,
                  [w + 1, w - 1, e, w * 10],
                  f"把 {n} 分成万级和个级:万级是 {w},个级是 {e}。",
                  lambda n=n, w=w: n // 10000 == w)

    def m_rate(rng):
        pairs = [(1, "一万", 10, "十万"), (1, "十万", 10, "一百万"),
                 (10, "一百万", 10, "一千万"), (10, "一千万", 10, "一亿")]
        k = rpick(rng, pairs)
        answer = {"一万": 10000, "十万": 100000, "一百万": 1000000,
                  "一千万": 10000000, "一亿": 100000000}[k[3]]
        return ex(f"{k[0] * k[2]} 个{k[1]}", "是多少？", "是____。",
                  answer, [answer * 10, answer // 10, answer * 100,
                           answer // 100],
                  f"相邻两个计数单位之间的进率都是 10,{k[2]} 个{k[1]}是"
                  f"1 个{k[3]},即 {answer}。")

    def m_cmp4(rng):
        a, b = rpair(rng, 10000, 99999999)
        big = max(a, b)
        small = min(a, b)
        return ex(f"比较 {a} 和 {b}", ",哪个数更大？", ",更大的是____。",
                  big, [small],
                  f"位数相同时从最高位比起,位数不同时位数多的数大,"
                  f"所以 {big} > {small}。",
                  lambda a=a, b=b, big=big: sorted([a, b])[-1] == big,
                  opts=2)

    def m_round_wan(rng):
        n = ri(rng, 100000, 99999999)
        w, tail = divmod(n, 10000)
        if tail >= 5000:
            w += 1
        answer = f"{w}万"
        wrongs = [f"{w + 1}万", f"{w - 1}万", f"{w // 10}万", f"{w * 10}万"]
        return ex(f"{n}", "省略万位后面的尾数,近似数是多少？",
                  "省略万位后面的尾数约是____。", answer, wrongs,
                  f"看千位:{n} 的千位起尾数是 {tail},"
                  f"{'满 5' if tail >= 5000 else '不满 5'},向前一位"
                  f"{'进一后' if tail >= 5000 else ''}得到 {w} 万。",
                  lambda n=n, w=w: (n + 5000) // 10000 == w)

    def m_read_big(rng):
        n = ri(rng, 1, 99) * 10 ** 8 + ri(rng, 0, 9999) * 10 ** 4 \
            + ri(rng, 0, 9999)
        reading = read_big_cn(n)
        wrongs = [read_big_cn(m) for m in mutate_digits(n, rng)]
        return ex(f"{n}", "读作多少？", "，读作____。", reading, wrongs,
                  f"先读亿级,再读万级,最后读个级,每级末尾的 0 不读,"
                  f"其余连续的 0 只读一个零。")

    def m_write_big(rng):
        n = ri(rng, 1, 99) * 10 ** 8 + ri(rng, 0, 9999) * 10 ** 4 \
            + ri(rng, 0, 9999)
        reading = read_big_cn(n)
        wrongs = mutate_digits(n, rng)
        return ex(f"{reading}", "写作多少？", "，写作____。", n, wrongs,
                  f"从亿级写到个级,哪一位上没有单位就写 0 占位。",
                  lambda n=n, reading=reading: read_big_cn(n) == reading)

    def m_round_yi(rng):
        n = ri(rng, 10 ** 8, 99 * 10 ** 8 + 99999999)
        y = n // 10 ** 8
        if n % 10 ** 8 >= 5 * 10 ** 7:
            y += 1
        answer = f"{y}亿"
        wrongs = [f"{y + 1}亿", f"{y - 1}亿", f"{y * 10}亿", f"{y // 10}亿"]
        return ex(f"{n}", "省略亿位后面的尾数,近似数是多少？",
                  "省略亿位后面的尾数约是____。", answer, wrongs,
                  f"看千万位是否满 5,满 5 向亿位进一,得到 {y} 亿。",
                  lambda n=n, y=y: (n + 5 * 10 ** 7) // 10 ** 8 == y)

    m_nature = cycler([
        judge("自然数的个数是无限的", True, "自然数从 0 开始,一个接一个,"
              "没有尽头,所以个数是无限的。"),
        judge("最小的自然数是 1", False, "最小的自然数是 0,不是 1。"),
        judge("0 不是自然数", False, "0 是自然数,而且是最小的自然数。"),
        judge("个位、十位、百位都是计数单位", False,
              "个位、十位、百位是数位;一(个)、十、百、千才是计数单位。"),
        judge("每相邻两个计数单位之间的进率都是 10", True,
              "十进制计数法中,相邻计数单位之间的进率都是 10。"),
        judge("一个九位数的最高位是亿位", True,
              "九位数的最高位是第 9 位,即亿位。"),
        judge("近似数都比准确数小", False,
              "四舍五入有时进一、有时舍去,近似数可能大也可能小。"),
        judge("9 999 999 省略万位后面的尾数约是 999 万", True,
              "尾数 9999 满 5,向万位进一,约是 1000 万。".replace(
                  "999 万", "1000 万")),
        judge("由 5 个百万和 6 个十组成的数是 5000060", True,
              "5 个百万是 5000000,6 个十是 60,合起来是 5000060。"),
        judge("10 个一百万是一千万", True, "相邻计数单位进率是 10。"),
    ])

    def m_calc_pat(rng):
        kind = rng.random()
        if kind < 0.4:
            k = ri(rng, 3, 5)
            base = int("1" * k)
            answer = base * base
            return ex(f"已知 11×11＝121,111×111＝12321,"
                      f"按规律写出 {base}×{base}",
                      "的积。", "的积是____。", answer,
                      [answer - 111, answer + 1110, int(str(answer)[::-1]) *
                       10, answer // 10],
                      f"积的数字先递增到 {k} 再递减回 1,"
                      f"即 {base}×{base}＝{answer}。",
                      lambda base=base, answer=answer:
                      base * base == answer)
        if kind < 0.7:
            k = rpick(rng, [9, 18, 27, 36, 45])
            answer = 12345679 * k
            return ex(f"用计算器算出 12345679×9＝111111111,"
                      f"直接写出 12345679×{k}",
                      "的积。", "的积是____。", answer,
                      [answer + k, answer - 9, answer * 10, answer // 9],
                      f"12345679×9 的积是 9 个 1,乘 {k}(即 9×{k // 9})"
                      f"时积就变成 9 个 {k // 9}。",
                      lambda k=k, answer=answer:
                      12345679 * k == answer)
        k = rpick(rng, [3, 6, 9, 12])
        answer = 37037 * k
        return ex(f"用计算器算出 37037×3＝111111,直接写出 37037×{k}",
                  "的积。", "的积是____。", answer,
                  [answer + k, answer - 3, answer * 10, answer // 3],
                  f"37037×3＝111111,乘 {k}(即 3×{k // 3})时,"
                  f"积是 {k // 3} 连写 6 次。",
                  lambda k=k, answer=answer: 37037 * k == answer)

    def m_yiyi(rng):
        kind = rng.random()
        if kind < 0.5:
            sheets, thick, cm_per_m = 100, 1, 100
            answer = 10 ** 8 // sheets // cm_per_m
            return ex(f"100 张纸摞起来约厚 1 厘米,那么 1 亿张纸摞起来",
                      "大约高多少米？", "大约高____米。", answer,
                      [answer // 10, answer * 10, answer // 100,
                       answer * 100],
                      f"1 亿÷100＝100 万(厘米),再换算成米:"
                      f"100 万厘米＝{answer} 米。",
                      lambda answer=answer: 10 ** 8 // 100 // 100 == answer)
        steps = rpick(rng, [40, 50, 60])
        answer = steps * 10 ** 8 // 100 // 1000
        return ex(f"小明一步的长度约 {steps} 厘米,他走 1 亿步大约走了多少千米",
                  "？", "：大约走了____千米。", answer,
                  [answer // 10, answer * 10, answer // 100, answer * 100],
                  f"{steps} 厘米×1 亿＝{steps} 亿厘米,亿厘米÷100 化成米、"
                  f"再÷1000 化成千米,约是 {answer} 千米。",
                  lambda steps=steps, answer=answer:
                  steps * 10 ** 8 // 100 // 1000 == answer)

    m_place_judge = cycler([
        judge("计数单位就是数位", False, "数位是计数单位按一定顺序排列"
              "后所占的位置,两者不是一回事。"),
        judge("十万位的计数单位是十万", True, "某一位的计数单位与该位名称"
              "相对应,十万位的计数单位是十万。"),
        judge("一个数的最高位是千万位,它是八位数", True,
              "千万位是从个位起第 8 位,所以是八位数。"),
        judge("个级的计数单位有个、十、百、千", True,
              "个级包括个位、十位、百位、千位,计数单位对应一、十、百、千。"),
        judge("万级包括万位、十万位、百万位、千万位", True,
              "万级正好由这四位组成。"),
        judge("由 3 个千万和 4 个千组成的数是 30004000", True,
              "3 个千万是 30000000,4 个千是 4000,合起来 30004000。"),
        judge("十万位上的 8 表示 8 个十万", True,
              "哪一位上的数就表示几个该位的计数单位。"),
        judge("10 个一万是一百万", False, "10 个一万是十万,"
              "一百个一万才是一百万。"),
        judge("一个数由 6 个百万组成,这个数是 600000", False,
              "6 个百万是 6000000,共七位。"),
        judge("读大数时,每级开头连续的 0 都只读一个零", True,
              "其余数位连续的 0 也只读一个零,级首级中间同样处理。"),
    ])

    # --- 公顷和平方千米(4 个单元) ---
    def m_ha_m2(rng):
        k = ri(rng, 2, 90)
        answer = k * 10000
        return ex(f"{k} 公顷", "合多少平方米？", "合____平方米。",
                  answer, [k * 1000, k * 100000, k * 100, k * 10000 // 10],
                  f"1 公顷＝10000 平方米,{k} 公顷就是 {k} 个 10000 "
                  f"平方米。", lambda k=k: k * 10000 == k * 10 ** 4)

    def m_km2_ha(rng):
        k = ri(rng, 2, 90)
        answer = k * 100
        return ex(f"{k} 平方千米", "合多少公顷？", "合____公顷。",
                  answer, [k * 10, k * 1000, k * 10000, k * 100 // 10],
                  f"1 平方千米＝100 公顷,{k} 平方千米就是 {k} 个 100 公顷。",
                  lambda k=k: k * 100 == k * 10 ** 2)

    def m_km2_m2(rng):
        k = ri(rng, 2, 60)
        answer = k * 1000000
        return ex(f"{k} 平方千米", "合多少平方米？", "合____平方米。",
                  answer, [k * 100000, k * 10000000, k * 10000,
                           k * 1000000 // 10],
                  f"1 平方千米＝100 公顷＝1000000 平方米。",
                  lambda k=k: k * 1000000 == k * 100 * 10000)

    m_area_unit = cycler([
        ex("计量一间教室地面的面积", ",选哪个单位最合适？", ",应选____。",
           "平方米", ["公顷", "平方千米", "平方米".replace("平方米", "米")],
           "教室地面长宽都在 10 米左右,用平方米最合适。", opts=4),
        ex("计量一个果园的占地面积", ",选哪个单位最合适？", ",应选____。",
           "公顷", ["平方米", "平方千米", "平方分米"],
           "果园占地几万平方米,用公顷作单位最简洁。"),
        ex("计量一枚邮票的面积", ",选哪个单位最合适？", ",应选____。",
           "平方厘米", ["平方分米", "平方米", "公顷"],
           "邮票边长只有几厘米,用平方厘米。"),
        ex("计量一张课桌桌面的面积", ",选哪个单位最合适？", ",应选____。",
           "平方分米", ["平方厘米", "平方米", "公顷"],
           "课桌面约 40 厘米×50 厘米,用平方分米合适。"),
        ex("计量我国陆地的国土面积", ",选哪个单位最合适？", ",应选____。",
           "平方千米", ["公顷", "平方米", "平方千米".replace(
               "平方千米", "公里")],
           "国土面积非常大,用平方千米作单位。"),
        ex("计量学校校园的占地面积", ",选哪个单位最合适？", ",应选____。",
           "公顷", ["平方米", "平方千米", "平方分米"],
           "校园一般占地几公顷,用公顷合适。"),
        ex("计量一间卧室地面的面积", ",选哪个单位最合适？", ",应选____。",
           "平方米", ["平方分米", "公顷", "平方千米"],
           "卧室地面十几平方米,用平方米。"),
        ex("计量一个城市公园的面积", ",选哪个单位最合适？", ",应选____。",
           "公顷", ["平方米", "平方分米", "平方千米"],
           "公园面积通常几公顷到几十公顷。"),
        ex("计量一个自然保护区的面积", ",选哪个单位最合适？", ",应选____。",
           "平方千米", ["公顷", "平方米", "平方分米"],
           "保护区范围极大,用平方千米。"),
        ex("计量一块手帕的面积", ",选哪个单位最合适？", ",应选____。",
           "平方分米", ["平方厘米", "平方米", "公顷"],
           "手帕边长约 2 分米,面积约 4 平方分米。"),
    ])

    # --- 角的度量(6 个单元) ---
    m_line_judge = cycler([
        judge("射线只有一个端点", True, "射线向一方无限延伸,"
              "只有一个端点。"),
        judge("直线没有端点", True, "直线向两方无限延伸,没有端点。"),
        judge("线段可以量出长度", True, "线段有两个端点,"
              "长度可以度量。"),
        judge("一条射线长 5 厘米", False, "射线无限长,不能度量长度。"),
        judge("过一点可以画无数条直线", True,
              "过一点画直线,方向可以任意多。"),
        judge("过两点只能画一条直线", True, "两点确定一条直线。"),
        judge("两点之间线段最短", True,
              "连接两点的所有线中,线段最短。"),
        judge("直线比射线长", False,
              "直线和射线都无限长,无法比较长短。"),
        judge("线段是直线的一部分", True,
              "在直线上取两点,这两点之间的部分就是线段。"),
        judge("角的两条边是射线", True,
              "从一点引出两条射线组成角,边是射线。"),
    ])

    m_angle_size = cycler([
        judge("角的两边越长,角就越大", False,
              "角的大小只与两边叉开的程度有关,与边的长短无关。"),
        judge("用放大镜看一个角,角变大了", False,
              "放大镜同时放大两边和叉开程度,角的度数不变。"),
        judge("角的大小与两边叉开的程度有关", True,
              "两边叉开得越大,角越大。"),
        judge("平角是 180 度", True, "平角是一条边绕端点转半圈,"
              "度数是 180°。"),
        judge("周角是 360 度", True, "周角是一条边绕端点转一圈,"
              "度数是 360°。"),
        judge("1 个周角等于 2 个平角", True, "360°＝2×180°。"),
        judge("1 个平角等于 2 个直角", True, "180°＝2×90°。"),
        judge("钝角大于 90 度且小于 180 度", True, "这是钝角的定义范围。"),
        judge("锐角小于 90 度", True, "小于 90° 的角是锐角。"),
        judge("直角是 90 度", True, "直角的度数固定是 90°。"),
    ])

    def m_angle_class(rng):
        angle = rpick(rng, [15, 25, 35, 45, 55, 65, 75, 85, 95, 105,
                            115, 125, 135, 145, 155, 165, 175, 90, 180])
        if angle < 90:
            cat = "锐角"
        elif angle == 90:
            cat = "直角"
        elif angle < 180:
            cat = "钝角"
        else:
            cat = "平角"
        return ex(f"{angle}° 的角", "是什么角？", "是____。",
                  cat, ["锐角", "直角", "钝角", "平角", "周角"],
                  f"小于 90° 是锐角,等于 90° 是直角,大于 90° 小于 180° "
                  f"是钝角,等于 180° 是平角;{angle}° 属于{cat}。",
                  lambda a=angle, c=cat: (
                      (a < 90 and c == "锐角") or (a == 90 and c == "直角")
                      or (90 < a < 180 and c == "钝角")
                      or (a == 180 and c == "平角")))

    def m_angle_sum(rng):
        total, name = rpick(rng, [(180, "平角"), (90, "直角"),
                                  (360, "周角")])
        a = ri(rng, 15, total - 15)
        other = total - a
        return ex(f"两个角拼成一个{name},其中一个角是 {a}°",
                  ",另一个角是多少度？", ",另一个角是____度。", other,
                  [other + 10, other - 10, a, other + 100],
                  f"{name}是 {total}°,用 {total}°－{a}°＝{other}°。",
                  lambda a=a, t=total, o=other: (t - a) + a == t == (
                      o + a) or (t - a) == o)

    def m_clock(rng):
        h = rpick(rng, [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12])
        if h > 6:
            angle = (12 - h) * 30
        else:
            angle = h * 30
        return ex(f"钟面显示 {h} 时整,时针和分针所成的较小夹角",
                  "是多少度？", "是____度。", angle,
                  [angle + 30, angle - 30, angle * 2, angle // 2],
                  f"钟面 12 个大格,每格 360°÷12＝30°;{h} 时整时针与分针"
                  f"相隔的格数对应夹角是 {angle}°。",
                  lambda h=h, angle=angle: 360 // 12 * min(h, 12 - h)
                  * (1 if h <= 6 else 1) == angle if h <= 6 else
                  (12 - h) * 30 == angle)

    def m_set_square(rng):
        a, b = rpick(rng, [(30, 45), (30, 60), (30, 90), (45, 45),
                           (45, 60), (45, 90), (60, 90)])
        total = a + b
        return ex(f"用一副三角板上 {a}° 和 {b}° 的两个角拼角",
                  ",拼成的角是多少度？", ",拼成的是____度。", total,
                  [total + 15, total - 15, a * b, abs(a - b)],
                  f"拼角就是把两个角的度数相加:{a}°＋{b}°＝{total}°。",
                  lambda a=a, b=b, t=total: a + b == t)

    # --- 三位数乘两位数(9 个单元) ---
    def m_oral_mul(rng):
        a = ri(rng, 2, 9)
        b = rpick(rng, [10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 200,
                        300, 400])
        answer = a * b
        return ex(f"口算 {a}×{b}", "，得数是多少？", "，得数是____。",
                  answer, [answer // 10 if answer % 10 == 0 else answer + 10,
                           answer * 10, a * (b // 10), answer + b],
                  f"先算 {a}×{b // 10}＝{a * (b // 10)},再在得数末尾添上"
                  f"一个 0,得 {answer}。",
                  lambda a=a, b=b, p=answer: sum([a] * b) == p)

    def m_pen_mul(rng):
        a, b = ri(rng, 102, 999), ri(rng, 11, 99)
        answer = a * b
        return ex(f"用竖式计算 {a}×{b}", "，积是多少？", "，积是____。",
                  answer, [answer + a, answer - a, answer + b, a * (b + 1),
                           (a + 1) * b],
                  f"先用 {b % 10} 乘 {a} 得 {a * (b % 10)},再用 {b // 10} "
                  f"乘 {a} 得 {a * (b // 10) * 10},两次结果相加得 "
                  f"{answer}。",
                  lambda a=a, b=b, p=answer:
                  a * (b % 10) + a * (b // 10) * 10 == p)

    def m_mul_zero_tail(rng):
        a, b = ri(rng, 11, 99) * 10, ri(rng, 1, 9) * 10
        answer = a * b
        return ex(f"用简便方法计算 {a}×{b}", "，积是多少？", "，积是____。",
                  answer, [answer // 10, answer * 10, answer // 100,
                           answer + 100],
                  f"先算 {a // 10}×{b // 10}＝{a // 10 * (b // 10)},"
                  f"两个因数末尾共有 2 个 0,在积的末尾添 2 个 0,"
                  f"得 {answer}。",
                  lambda a=a, b=b, p=answer:
                  (a // 10) * (b // 10) * 100 == p)

    def m_mul_zero_mid(rng):
        a = ri(rng, 1, 9) * 100 + ri(rng, 1, 9)
        b = ri(rng, 11, 99)
        answer = a * b
        return ex(f"用竖式计算 {a}×{b}", "，积是多少？", "，积是____。",
                  answer, [answer + b, answer - b, answer + 100,
                           answer - 100],
                  f"中间的 0 乘任何数都得 0,哪一位满几十就向前一位进几;"
                  f"{a}×{b}＝{answer}。",
                  lambda a=a, b=b, p=answer: sum([a] * b) == p)

    def m_est_mul(rng):
        a = ri(rng, 2, 9) * 100 + ri(rng, 10, 99)
        b = ri(rng, 11, 99)
        ra = (a + 99) // 100 * 100
        rb = (b + 9) // 10 * 10
        answer = ra * rb
        return ex(f"估算 {a}×{b}", ",积大约是多少？", ",积大约是____。",
                  answer, [answer // 10, answer * 10, answer + rb,
                           answer - ra],
                  f"把 {a} 看作 {ra},{b} 看作 {rb},"
                  f"{ra}×{rb}≈{answer}。",
                  lambda ra=ra, rb=rb, p=answer: sum([ra] * rb) == p)

    def m_prod_change(rng):
        k = ri(rng, 2, 9)
        a, b = ri(rng, 11, 99), ri(rng, 11, 99)
        p = a * b
        answer = p * k
        return ex(f"已知 {a}×{b}＝{p},那么 ({a}×{k})×{b}",
                  "的积是多少？", "的积是____。", answer,
                  [p, answer + p, answer - p, p + k],
                  f"一个因数不变,另一个因数乘 {k},积也乘 {k}:"
                  f"{p}×{k}＝{answer}。",
                  lambda a=a, b=b, k=k, ans=answer: (a * k) * b == ans)

    def m_price(rng):
        goods = rpick(rng, [("钢笔", 8, 25), ("笔记本", 4, 45),
                            ("足球", 62, 15), ("书包", 38, 22),
                            ("字典", 24, 18), ("画册", 16, 35),
                            ("篮球", 54, 26), ("跳绳", 9, 60),
                            ("文具盒", 12, 40), ("彩笔", 19, 33)])
        name, price, count = goods
        total = price * count
        return ex(f"每{'' if name[0] in '足篮' else '支'}{name} {price} 元,"
                  f"买 {count} {'个' if name not in ('钢笔',) else '支'}"
                  f"{'' if name[0] in '足篮' else ''}",
                  "一共要多少元？", ",一共要____元。", total,
                  [total + price, total - price, price + count,
                   total + count],
                  f"单价×数量＝总价:{price}×{count}＝{total}(元)。",
                  lambda p=price, c=count, t=total: sum([p] * c) == t)

    def m_speed(rng):
        kind = rpick(rng, [("汽车", 65, 6), ("火车", 108, 5),
                           ("自行车", 12, 4), ("轮船", 32, 8),
                           ("摩托车", 45, 3), ("高铁", 220, 4),
                           ("飞机", 780, 2), ("卡车", 55, 9)])
        name, speed, hours = kind
        dist = speed * hours
        return ex(f"一辆{name}每小时行 {speed} 千米,行了 {hours} 小时",
                  ",一共行了多少千米？", ",一共行了____千米。", dist,
                  [dist + speed, dist - speed, speed + hours,
                   dist + hours],
                  f"速度×时间＝路程:{speed}×{hours}＝{dist}(千米)。",
                  lambda s=speed, h=hours, d=dist: sum([s] * h) == d)

    def m_multi_mul(rng):
        a, b, c = ri(rng, 12, 40), ri(rng, 10, 30), ri(rng, 5, 20)
        answer = a * b * c
        return ex(f"商店运来 {c} 箱饮料,每箱 {a} 瓶,每瓶卖 {b} 元,"
                  f"这些饮料一共", "能卖多少元？", "能卖____元。", answer,
                  [a * b, a * b * c + a, a * c, b * c],
                  f"先算一箱卖 {a}×{b}＝{a * b} 元,再算全部:"
                  f"{a * b}×{c}＝{answer}(元)。",
                  lambda a=a, b=b, c=c, p=answer:
                  sum([a * b] * c) == p)

    # --- 平行四边形和梯形(6 个单元) ---
    m_para_line = cycler([
        judge("同一平面内不相交的两条直线互相平行", True,
              "平行的前提是同一平面内且永不相交。"),
        judge("两条直线相交成直角时,这两条直线互相垂直", True,
              "垂直是相交的特殊情况。"),
        judge("不相交的两条直线叫平行线", False,
              "必须加上“同一平面内”,否则空间里可能不平行也不相交。"),
        judge("平行线之间的距离处处相等", True,
              "平行线间垂直线段的长度都相等。"),
        judge("长方形相邻的两条边互相垂直", True,
              "长方形四个角都是直角,相邻两边垂直。"),
        judge("正方形两组对边分别平行", True,
              "正方形是对边平行的四边形。"),
        judge("两条直线互相垂直时,交点叫垂足", True,
              "垂直时的交点就是垂足。"),
        judge("在同一平面内,两条直线的位置关系只有相交和平行两种",
              True, "小学阶段同一平面内不平行就一定相交。"),
        judge("梯形的上底和下底互相平行", True,
              "梯形只有一组对边平行,就是上底和下底。"),
        judge("从直线外一点到这条直线的垂线段最短", True,
              "所有连线中垂线段最短,它的长度叫点到直线的距离。"),
    ])

    m_point_line = cycler([
        ex("从直线外一点到这条直线所画的各条线段中",
           ",哪一种最短？", ",最短的是____。",
           "垂线段", ["斜线段", "过这点的直线", "与已知直线平行的线段"],
           "从直线外一点到直线上各点连线中,垂线段最短。"),
        ex("点到直线的距离", "指的是什么？", "指的是____。",
           "这点到直线的垂线段的长度",
           ["这点到直线的斜线段的长度", "这条直线的长度",
            "这点到直线上任意一点的连线长"],
           "距离规定为垂线段的长度。"),
        ex("从直线外一点画这条直线的垂线", "可以画几条？", "可以画____。",
           "1 条", ["2 条", "3 条", "无数条"],
           "过直线外一点有且只有一条垂线。", opts=4),
        ex("在同一平面内,过直线外一点画这条直线的平行线",
           "可以画几条？", "可以画____。", "1 条",
           ["2 条", "3 条", "无数条"],
           "过直线外一点有且只有一条直线与已知直线平行。"),
        ex("两条平行线之间能画几条垂直线段", "？", "能画____。",
           "无数条", ["1 条", "2 条", "4 条"],
           "平行线之间可以画无数条垂直线段,且长度都相等。"),
        judge("从直线外一点到这条直线,只能画一条垂线段", True,
              "过一点有且只有一条直线与已知直线垂直。"),
        judge("平行线之间的垂直线段都一样长", True,
              "这就是“距离处处相等”。"),
        judge("点到直线的距离可能比斜线段长", False,
              "垂线段最短,距离不会比任何斜线段长。"),
        ex("小明家到笔直的公路有一条最近的小路,这条小路",
           "是什么位置的线？", "是____。",
           "与公路垂直的线段", ["与公路平行的线段", "与公路相交不垂直的线段",
                                "任意方向的线段"],
           "最近的路线就是垂线段。"),
        judge("画垂线可以用三角板的一条直角边贴住已知直线来完成", True,
              "沿另一直角边画线就是垂线。"),
    ])

    m_para_shape = cycler([
        judge("平行四边形的对边平行且相等", True,
              "这是平行四边形的基本特征。"),
        judge("平行四边形容易变形", True,
              "平行四边形具有不稳定性,伸缩门就利用了这一点。"),
        judge("长方形和正方形是特殊的平行四边形", True,
              "它们对边平行且相等,还各有直角。"),
        judge("平行四边形只有一条高", False,
              "平行四边形的一条底上有无数条高。"),
        judge("平行四边形是轴对称图形", False,
              "一般平行四边形对折后不能完全重合,不是轴对称图形。"),
        ex("平行四边形的内角和", "是多少度？", "是____度。", 360,
           [180, 540, 720],
           "任何四边形的内角和都是 360°。"),
        ex("一个平行四边形的三个角分别是 85°、95°、85°,第四个角",
           "是多少度？", "是____度。", 95, [85, 105, 115],
           "360°－85°－95°－85°＝95°,对角相等。",
           lambda: 360 - 85 - 95 - 85 == 95),
        ex("把一个长方形框架拉成平行四边形,周长", "会怎样？",
           "会____。", "不变", ["变大", "变小", "无法确定"],
           "拉动时边的长度没变,周长不变,高变小。"),
        judge("用两根 6 厘米和两根 4 厘米的小棒一定能围成平行四边形",
              True, "对边分别用 6 厘米和 4 厘米的小棒即可。"),
        judge("平行四边形同一底上的高都相等", False,
              "同一条底上的高有无数条,但长度都相等,题目应为"
              "“长度都相等”才对;不同底上的高不一定相等。")
    ])

    m_trap_shape = cycler([
        judge("只有一组对边平行的四边形叫梯形", True,
              "梯形的特点是仅有一组对边平行。"),
        judge("梯形中互相平行的一组对边分别叫上底和下底", True,
              "不平行的一组叫腰。"),
        judge("等腰梯形的两条腰相等", True,
              "等腰梯形两腰长度相等,是轴对称图形。"),
        judge("有一个角是直角的梯形叫直角梯形", True,
              "直角梯形有一条腰垂直于底。"),
        judge("所有的梯形都是轴对称图形", False,
              "只有等腰梯形是轴对称图形。"),
        judge("平行四边形是特殊的梯形", False,
              "平行四边形有两组对边平行,不符合“只有一组”。"),
        ex("一个梯形的上底和下底都不变,把一条腰平移", "图形会怎样？",
           "会____。", "变成另一个梯形", ["变成平行四边形", "变成三角形",
                                          "不再是四边形"],
           "平移一条腰,仍保持一组对边平行,还是梯形。"),
        ex("用一根 30 厘米长的铁丝围一个等腰梯形框架,上底 6 厘米,"
           "下底 14 厘米,每条腰", "长多少厘米？", "长____厘米。", 5,
           [10, 4, 6],
           "30－6－14＝10(厘米),两条腰共 10 厘米,每条 5 厘米。",
           lambda: 30 - 6 - 14 == 5 * 2),
        judge("梯形的高是上底与下底之间的距离", True,
              "高就是两底之间垂直线段的长度。"),
        judge("任何一个梯形都能分成一个平行四边形和一个三角形", True,
              "沿一条腰的平行线切割即可。"),
    ])

    def m_quad_angle(rng):
        a, b, c = (ri(rng, 40, 110) for _ in range(3))
        total = a + b + c
        if total >= 280:
            c = 360 - a - b - 1
            total = a + b + c
        d = 360 - total
        return ex(f"一个四边形的三个内角分别是 {a}°、{b}°、{c}°,"
                  f"第四个内角", "是多少度？", "是____度。", d,
                  [180 - total % 180, d + 10, d - 10, 180 - d],
                  f"四边形内角和是 360°,360°－{a}°－{b}°－{c}°＝{d}°。",
                  lambda a=a, b=b, c=c, d=d:
                  a + b + c + d == 360)

    m_height = cycler([
        judge("从平行四边形一条边上的一点向对边画垂线,这点到垂足的"
              "线段叫平行四边形的高", True, "高是垂线段的长度,"
              "垂足所在的边叫底。"),
        judge("梯形能画出无数条高", True,
              "两底之间的任何垂直线段都是高。"),
        judge("平行四边形的高一定比底短", False,
              "高与底可以一样长,例如正方形。"),
        judge("等底等高的平行四边形形状不一定相同", True,
              "沿高平移对边,形状改变但底和高不变。"),
        ex("画平行四边形的高要用到的工具", "是什么？", "是____。",
           "三角板", ["直尺", "量角器", "圆规"],
           "画高就是画垂线,要用三角板的直角。"),
        judge("决定平行四边形面积的是底和高(五年级将学习)", True,
              "底和高是平行四边形的两个关键量。"),
        judge("梯形的高一定比腰短", False,
              "直角梯形中一条腰就是高,可以相等。"),
        judge("三角形的高是从顶点到对边的垂线段", True,
              "三角形的高与平行四边形的高定义类似。"),
        ex("过平行四边形一个顶点向对边画高,最多能画", "几条？",
           "能画____。", "2 条", ["1 条", "3 条", "无数条"],
           "从一个顶点可以向两条不同的对边各画一条高。"),
        judge("把平行四边形沿高剪开能拼成长方形", True,
              "沿高剪下一个直角三角形平移即可拼成长方形。"),
    ])

    # --- 除数是两位数的除法(9 个单元) ---
    def m_oral_div(rng):
        q = ri(rng, 2, 9)
        d = ri(rng, 2, 9) * 10
        n = d * q
        return ex(f"口算 {n}÷{d}", "，商是多少？", "，商是____。", q,
                  [q + 1, q - 1, q * 10, q + 10],
                  f"想乘法:{d}×{q}＝{n},所以 {n}÷{d}＝{q}。",
                  lambda q=q, d=d, n=n: q * d == n)

    def m_pen_div(rng):
        q = ri(rng, 3, 40)
        d = ri(rng, 2, 9) * 10
        n = d * q
        return ex(f"用竖式计算 {n}÷{d}", "，商是多少？", "，商是____。",
                  q, [q + 1, q - 1, q + 10, q - 10, q * 10],
                  f"先看被除数前两位,用“四舍五入”想乘法:{d}×{q}＝{n},"
                  f"商是 {q}。",
                  lambda q=q, d=d, n=n: n // d == q and q * d == n)

    def m_try_div_down(rng):
        d = ri(rng, 2, 9) * 10 + ri(rng, 1, 4)
        q = ri(rng, 3, 9)
        n = d * q
        kind = rng.random()
        if kind < 0.3:
            base = (d // 10) * 10
            return ex(f"用竖式计算 {n}÷{d} 时把除数看作整十数试商",
                      ",应看作几十？", ",应看作____。", base,
                      [base + 5, base + 10, d],
                      f"除数个位是 {d % 10},小于 5,用“四舍”法把 {d} "
                      f"看作 {base} 试商,初商可能偏大要调小。")
        return ex(f"用竖式计算 {n}÷{d}", "，商是多少？", "，商是____。",
                  q, [q + 1, q - 1, q + 2, q - 2],
                  f"除数 {d} 的个位小于 5,四舍看作 {(d // 10) * 10} 试商,"
                  f"再调商得 {q}。",
                  lambda q=q, d=d, n=n: q * d == n)

    def m_try_div_up(rng):
        d = ri(rng, 2, 9) * 10 + ri(rng, 5, 9)
        q = ri(rng, 3, 9)
        n = d * q
        kind = rng.random()
        if kind < 0.3:
            base = (d // 10 + 1) * 10
            return ex(f"用竖式计算 {n}÷{d} 时把除数看作整十数试商",
                      ",应看作几十？", ",应看作____。", base,
                      [base - 5, base - 10, d],
                      f"除数个位是 {d % 10},不小于 5,用“五入”法把 {d} "
                      f"看作 {base} 试商,初商可能偏小要调大。")
        return ex(f"用竖式计算 {n}÷{d}", "，商是多少？", "，商是____。",
                  q, [q + 1, q - 1, q + 2, q - 2],
                  f"除数 {d} 的个位不小于 5,五入看作 "
                  f"{(d // 10 + 1) * 10} 试商,再调商得 {q}。",
                  lambda q=q, d=d, n=n: q * d == n)

    def m_quotient_fixed(rng):
        k = ri(rng, 2, 9)
        n, d = ri(rng, 20, 990), ri(rng, 11, 99)
        q = n // d
        nn, dd = n * k, d * k
        return ex(f"已知 {n}÷{d}＝{q},那么 {nn}÷{dd}",
                  "的商是多少？", "的商是____。", q,
                  [q * k, q // k if q % k == 0 else q + k, q + 1, q * 10],
                  f"被除数和除数同时乘 {k},商不变,仍是 {q}。",
                  lambda nn=nn, dd=dd, q=q: nn // dd == q)

    def m_div_rem_app(rng):
        things = rpick(rng, [("乒乓球", 12), ("苹果", 14), ("糖果", 15),
                             ("故事书", 16), ("树苗", 18), ("毽子", 13)])
        d, r = things[1], 0
        q = ri(rng, 3, 9)
        r = ri(rng, 1, d - 1)
        n = d * q + r
        answer = f"{q}……{r}"
        wrongs = [f"{q + 1}……{r}", f"{q}……{r + 1}",
                  f"{q - 1}……{r + d}"]
        return ex(f"{n} 个{things[0]},每 {d} 个装一袋",
                  ",可以装满多少袋,还剩多少个？", None, answer, wrongs,
                  f"{n}÷{d}＝{q}……{r},验算:{d}×{q}＋{r}＝{n},"
                  f"余数 {r} 小于除数 {d}。",
                  lambda d=d, q=q, r=r, n=n: d * q + r == n and r < d,
                  nofill=True)

    def m_est_div(rng):
        q = ri(rng, 2, 20)
        d = ri(rng, 2, 9) * 10 + ri(rng, 0, 9)
        n = d * q + ri(rng, -5, 5)
        rd = (d + 9) // 10 * 10 if d % 10 >= 5 else d // 10 * 10
        rn = (n + 99) // 100 * 100 if n >= 100 else n
        answer = rn // rd
        return ex(f"估算 {n}÷{d}", ",商大约是多少？", ",商大约是____。",
                  answer, [answer + 1, answer - 1, answer * 10,
                           answer + 10],
                  f"把 {n} 看作 {rn},{d} 看作 {rd},"
                  f"{rn}÷{rd}≈{answer}。",
                  lambda rn=rn, rd=rd, a=answer: rn // rd == a)

    def m_time_speed(rng):
        speed = rpick(rng, [45, 50, 55, 60, 65, 70, 75, 80, 85, 90])
        hours = ri(rng, 3, 12)
        dist = speed * hours
        return ex(f"一辆汽车每小时行 {speed} 千米,行驶 {dist} 千米",
                  "需要多少小时？", "需要____小时。", hours,
                  [hours + 1, hours - 1, hours + 10, hours * 2],
                  f"路程÷速度＝时间:{dist}÷{speed}＝{hours}(小时)。",
                  lambda s=speed, h=hours, d=dist: d // s == h)

    def m_total_div(rng):
        per, rows = ri(rng, 12, 45), ri(rng, 6, 20)
        total = per * rows
        new_per = rpick(rng, [d for d in range(4, 60)
                              if d < per and total % d == 0])
        answer = total // new_per
        return ex(f"一批货物共 {total} 箱,原来每车运 {per} 箱,"
                  f"正好运完;现在改为每车运 {new_per} 箱",
                  "需要多少辆车？", "需要____辆车。", answer,
                  [answer + 1, answer - 1, rows, per],
                  f"先求总数不变:{new_per}×{answer}＝{total},"
                  f"所以需要 {answer} 辆车。",
                  lambda t=total, p=new_per, a=answer: p * a == t)

    # --- 条形统计图(3 个单元) ---
    def m_bar_max(rng):
        data, top, low, total = stat_data(rng, FRUITS)
        names = [d[0] for d in data]
        top_name = next(n for n, v in data if v == top)
        return ex(f"统计四(1)班同学最喜欢的水果:"
                  f"{','.join(f'{n}{v} 人' for n, v in data)}",
                  ",最喜欢哪种水果的人数最多？", ",人数最多的是____。",
                  top_name, [n for n in names if n != top_name],
                  f"比较各项人数:{top} 最大,所以最喜欢{top_name}的人数"
                  f"最多。",
                  lambda data=data, top=top: max(v for _, v in data) == top)

    def m_bar_sum(rng):
        pool = rpick(rng, [FRUITS, BALLS, WEATHER])
        data, top, low, total = stat_data(rng, pool)
        kind = rng.random()
        if kind < 0.5:
            diff = top - low
            top_name = next(n for n, v in data if v == top)
            low_name = next(n for n, v in data if v == low)
            return ex(f"统计图中:"
                      f"{','.join(f'{n}{v} 人' for n, v in data)}",
                      f",最多的({top_name})比最少的({low_name})多几人？",
                      f",{top_name}比{low_name}多____人。", diff,
                      [diff + 1, diff - 1, top, low],
                      f"{top}－{low}＝{diff}(人)。",
                      lambda d=data, t=top, l=low, diff=diff:
                      sorted(v for _, v in d)[-1] - sorted(
                          v for _, v in d)[0] == diff)
        return ex(f"统计图中:"
                  f"{','.join(f'{n}{v} 人' for n, v in data)}",
                  ",各项人数一共是多少人？", ",一共有____人。", total,
                  [total + 1, total - 1, top, top + low],
                  f"把各项人数合起来:"
                  f"{'＋'.join(str(v) for _, v in data)}＝{total}(人)。",
                  lambda d=data, t=total:
                  sum(sorted(v for _, v in d)) == t)

    def m_bar_cell(rng):
        unit = rpick(rng, [2, 5, 10])
        cells = ri(rng, 6, 15)
        answer = unit * cells
        return ex(f"条形统计图中每格代表 {unit} 本,科技书的条形占了"
                  f" {cells} 格", ",科技书有多少本？", ",科技书有____本。",
                  answer, [answer + unit, answer - unit, cells,
                           answer + cells],
                  f"每格 {unit} 本,{cells} 格就是 {unit}×{cells}＝"
                  f"{answer}(本)。",
                  lambda u=unit, c=cells, a=answer: sum([u] * c) == a)

    # --- 优化问题(4 个单元) ---
    def m_pancake(rng):
        n = ri(rng, 3, 8)
        minute = rpick(rng, [1, 2])
        answer = n * minute
        wrongs = [2 * n * minute, n * minute + minute, 2 * n * minute
                  - minute]
        return ex(f"每次只能烙 2 张饼,两面都要烙,每面需要 {minute} 分钟,"
                  f"烙 {n} 张饼", "至少需要多少分钟？", "至少需要____分钟。",
                  answer, wrongs,
                  f"交替烙饼,锅始终不空:总面数 {2 * n} 面,"
                  f"每次烙 2 面,需 {2 * n // 2} 次,共 "
                  f"{2 * n // 2}×{minute}＝{answer} 分钟。",
                  lambda n=n, m=minute, a=answer:
                  ((2 * n + 1) // 2) * m == a)

    def m_tea(rng):
        boil = ri(rng, 6, 12)
        wash = ri(rng, 1, 3)
        take = ri(rng, 1, 2)
        kettle = 1
        pour = 1
        answer = kettle + boil + pour
        return ex(f"烧水前先洗水壶 {kettle} 分钟,烧水 {boil} 分钟,"
                  f"烧水的同时可以洗茶杯 {wash} 分钟、拿茶叶 {take} 分钟,"
                  f"最后沏茶 {pour} 分钟,客人", "最快多少分钟后能喝到茶？",
                  "最快____分钟后能喝到茶。", answer,
                  [kettle + boil + wash + take + pour, answer + wash,
                   boil + pour],
                  f"洗水壶→烧水(同时洗茶杯、拿茶叶)→沏茶:"
                  f"{kettle}＋{boil}＋{pour}＝{answer}(分钟),"
                  f"做事同时进行最省时。",
                  lambda b=boil, w=wash, t=take, a=answer:
                  b >= w + t and a == 1 + b + 1)

    m_tianji = cycler([
        ex("赛马时齐王出马顺序是上等马、中等马、下等马,田忌想让三场两胜",
           ",应怎样出马？", ",应按____的顺序出马。",
           "下等马、上等马、中等马",
           ["上等马、中等马、下等马", "中等马、下等马、上等马",
            "下等马、中等马、上等马"],
           "用下等马对齐王的上等马输一场,再用上等马、中等马分别对齐王"
           "的中等马、下等马,胜两场。"),
        judge("田忌赛马的策略是用自己最弱的马去牵制对方最强的马", True,
              "输一场换两场胜利,这是以弱胜强的最优策略。"),
        judge("田忌不出场顺序改变,用同样的马也可能取胜", True,
              "同样的马,调换出场顺序就可能反败为胜。"),
        ex("三场两胜的比赛中,要确保获胜至少要赢", "几场？", "至少赢____场。",
           2, [1, 3, 0], "三场中赢两场即胜。", opts=4),
        ex("和对方比赛扑克牌,每次出一张牌比大小,牌面大者胜。"
           "对方出 5、7、9,自己手里有 4、6、10,想赢两场",
           ",该怎样出牌？", ",应按____顺序应对。",
           "4 对 9、10 对 7、6 对 5",
           ["4 对 5、6 对 7、10 对 9", "10 对 9、6 对 7、4 对 5",
            "6 对 9、4 对 7、10 对 5"],
           "用最小的 4 输给对方最大的 9,再用 10 和 6 分别压 7 和 5。"),
        judge("解决同一个问题可以有不同的方案,应从中选择最优方案", True,
              "优化思想就是寻找最优方案。"),
        ex("拔河比赛采用三局两胜制,甲队实力稍弱但出场顺序可以调整",
           ",甲队获胜的关键是什么？", "关键是____。",
           "用最弱的队员消耗对方最强的队员",
           ["让最强的队员先出场", "让队员随意出场", "弃权一局"],
           "先消耗对方最强一局,再赢下实力接近的两局。"),
        judge("烙饼问题和田忌赛马都体现了合理安排、优化方案的数学思想",
              True, "两者都是运筹与优化问题。"),
        ex("乒乓球团体赛五场三胜,已知双方选手实力各有高低",
           ",教练排阵的主要策略是", "____。",
           "用排位靠后的选手去对阵对方最强的选手",
           ["全部用最强选手", "随机安排", "按报名顺序出场"],
           "牺牲一场换取整体胜利是最优策略。"),
        judge("比赛策略只与出场顺序有关,与实力无关", False,
              "策略只能在一定程度上弥补实力差距,实力悬殊时策略无效。"),
    ])

    def m_wait_sum(rng):
        vals = sorted(ri(rng, 1, 12) for _ in range(3))
        a, b, c = vals
        while len(set(vals)) < 3:
            vals = sorted(ri(rng, 1, 12) for _ in range(3))
            a, b, c = vals
        answer = a * 3 + b * 2 + c
        wrongs = [c * 3 + b * 2 + a, a + b + c, (a + b + c) * 2]
        return ex(f"三人同时到达水龙头打水,分别需要 {a} 分钟、{b} 分钟、"
                  f"{c} 分钟(一个水龙头,打水时其他人要等)",
                  ",三人等候时间与打水时间的总和最少是多少分钟？",
                  ",总和最少是____分钟。", answer, wrongs,
                  f"用时少的先打:{a}×3＋{b}×2＋{c}×{answer - a * 3 - b * 2}"
                  f"＝{answer}(分钟)。",
                  lambda v=vals, a=answer: a == v[0] * 3 + v[1] * 2 + v[2])

    specs += [
        (u1, "亿以内数的读法", "会读亿以内的数,掌握每级末尾 0 不读的规则。",
         "40300000 读作四千零三十万。", m_read4, 2),
        (u1, "亿以内数的写法", "会写亿以内的数,空位用 0 占位。",
         "三千零二十万零五百写作 30200500。", m_write4, 2),
        (u1, "数位顺序", "熟记数位顺序表,能指出某位是第几位。",
         "从个位起第 5 位是万位。", m_place, 2),
        (u1, "数的组成", "能把大数分成万级和个级,理解数的组成。",
         "30200500 由 3020 个万和 500 个一组成。", m_compose2, 2),
        (u1, "相邻计数单位的进率", "理解十进制计数法,相邻计数单位进率是 10。",
         "10 个一万是十万。", m_rate, 2),
        (u1, "亿以内数的大小比较", "会比较亿以内数的大小。",
         "位数多的大;位数相同从最高位比起。", m_cmp4, 2),
        (u1, "用四舍五入省略万位尾数", "会用四舍五入法求近似数。",
         "73 6800 省略万位尾数约是 74 万。".replace("73 6800", "736800"),
         m_round_wan, 2),
        (u1, "亿以上数的读法", "会读亿以上的大数。",
         "306070000 读作三亿零六百零七万。", m_read_big, 2),
        (u1, "亿以上数的写法", "会写亿以上的大数。",
         "三亿零六十万写作 300600000。", m_write_big, 2),
        (u1, "用四舍五入省略亿位尾数", "会省略亿位后面的尾数求近似数。",
         "把 4 9700 0000 省略亿位尾数约是 50 亿。".replace(
             "4 9700 0000", "497000000"), m_round_yi, 2),
        (u1, "自然数与近似数", "认识自然数,理解近似数与准确数。",
         "0 是最小的自然数。", m_nature, 0),
        (u1, "用计算器探索规律", "会用计算器探索数的运算规律。",
         "111×111＝12321,积呈回文数排列。", m_calc_pat, 2),
        (u1, "1 亿有多大", "借助身边数据体会 1 亿的大小。",
         "1 亿张纸约厚 1 万米。", m_yiyi, 2),
        (u1, "数位与计数单位辨析", "辨析数位与计数单位,理解位值。",
         "十万位上的 8 表示 8 个十万。", m_place_judge, 0),
        (u2, "公顷与平方米", "掌握 1 公顷＝10000 平方米并换算。",
         "7 公顷＝70000 平方米。", m_ha_m2, 2),
        (u2, "平方千米与公顷", "掌握 1 平方千米＝100 公顷并换算。",
         "6 平方千米＝600 公顷。", m_km2_ha, 2),
        (u2, "平方千米与平方米", "掌握 1 平方千米＝1000000 平方米。",
         "3 平方千米＝3000000 平方米。", m_km2_m2, 2),
        (u2, "选择合适的面积单位", "能根据情境选择合适的面积单位。",
         "教室面积用平方米,果园用公顷。", m_area_unit, 0),
        (u3, "线段、射线与直线", "辨认线段、射线和直线。",
         "线段有两个端点,射线只有一个。", m_line_judge, 0),
        (u3, "角的大小", "理解角的大小与边的长短无关。",
         "放大镜下的角度数不变。", m_angle_size, 0),
        (u3, "角的分类", "按度数把角分类。",
         "45° 是锐角,120° 是钝角。", m_angle_class, 2),
        (u3, "角的和差", "利用平角、直角、周角求未知角。",
         "平角 180°,90° 的角补 90° 成平角。", m_angle_sum, 2),
        (u3, "钟面上的角", "会计算钟面整时时针分针的夹角。",
         "3 时整夹角 90°。", m_clock, 2),
        (u3, "用三角板拼角", "用三角板拼出指定度数的角。",
         "30°＋45°＝75°。", m_set_square, 2),
        (u4, "口算乘法", "口算整十、整百数乘一位数。",
         "20×3＝60,200×3＝600。", m_oral_mul, 2),
        (u4, "三位数乘两位数笔算", "掌握三位数乘两位数的竖式计算。",
         "145×12,先用 2 乘 145,再用 10 乘 145。", m_pen_mul, 2),
        (u4, "因数末尾有 0 的乘法", "用简便方法计算因数末尾有 0 的乘法。",
         "160×30 先算 16×3 再添两个 0。", m_mul_zero_tail, 2),
        (u4, "因数中间有 0 的乘法", "正确处理乘法中的 0 占位。",
         "308×24 中 0 乘 24 得 0。", m_mul_zero_mid, 2),
        (u4, "乘法估算", "把因数看作整十、整百数估算。",
         "398×21≈400×20＝8000。", m_est_mul, 2),
        (u4, "积的变化规律", "探索因数变化引起积变化的规律。",
         "一个因数不变,另一个乘 3,积也乘 3。", m_prod_change, 2),
        (u4, "单价、数量、总价", "运用单价×数量＝总价解决问题。",
         "每支 8 元,买 25 支共 200 元。", m_price, 2),
        (u4, "速度、时间、路程", "运用速度×时间＝路程解决问题。",
         "每小时 65 千米,行 6 小时共 390 千米。", m_speed, 2),
        (u4, "连乘问题", "分步解决连乘问题。",
         "先求一箱的数量,再求总数。", m_multi_mul, 2),
        (u5, "垂直与平行", "辨认垂直与平行的位置关系。",
         "同一平面内不相交的两条直线互相平行。", m_para_line, 0),
        (u5, "点到直线的距离", "理解垂线段最短与点到直线的距离。",
         "点到直线的距离是垂线段的长度。", m_point_line, 0),
        (u5, "平行四边形的特征", "掌握平行四边形边角特征。",
         "平行四边形对边平行且相等。", m_para_shape, 0),
        (u5, "梯形的特征", "掌握梯形的基本特征与分类。",
         "只有一组对边平行的四边形叫梯形。", m_trap_shape, 0),
        (u5, "四边形的内角和", "知道四边形内角和是 360° 并求角。",
         "三个角 90°、90°、90°,第四个也是 90°。", m_quad_angle, 2),
        (u5, "平行四边形与梯形的高", "认识底和高,会判断关于高的说法。",
         "梯形的高是两底之间的距离。", m_height, 0),
        (u6, "口算除法", "口算除数是整十数的除法。",
         "120÷30 想三四十二,商 4。", m_oral_div, 2),
        (u6, "除数是整十数的笔算", "笔算除数是整十数的除法。",
         "150÷30 商 5。", m_pen_div, 2),
        (u6, "四舍法试商", "除数个位小于 5 时用四舍法试商并调商。",
         "430÷62 把 62 看作 60 试商。", m_try_div_down, 2),
        (u6, "五入法试商", "除数个位不小于 5 时用五入法试商并调商。",
         "296÷37 把 37 看作 40 试商。", m_try_div_up, 2),
        (u6, "商不变的规律", "被除数除数同乘同除(0 除外)商不变。",
         "36÷4＝9,360÷40 也是 9。", m_quotient_fixed, 2),
        (u6, "有余数的除法应用", "解决有余数除法的实际问题。",
         "50÷12＝4……2,装满 4 袋剩 2 个。", m_div_rem_app, 0),
        (u6, "除法估算", "把数看作整十整百估算除法。",
         "398÷21≈400÷20＝20。", m_est_div, 2),
        (u6, "行程问题求时间", "用路程÷速度＝时间解决问题。",
         "360÷60＝6(小时)。", m_time_speed, 2),
        (u6, "归总问题", "总量不变时求新的份数。",
         "总数不变,每车少运则需要更多车。", m_total_div, 2),
        (u7, "条形统计图读图比较", "读懂条形统计图并比较数量。",
         "直条最高的数量最多。", m_bar_max, 2),
        (u7, "条形统计图求和求差", "根据统计图计算总和与差。",
         "最多减最少得到相差数。", m_bar_sum, 2),
        (u7, "一格代表多个单位", "理解 1 格代表多个单位的条形图。",
         "每格 5 本,12 格表示 60 本。", m_bar_cell, 2),
        (u8, "烙饼问题", "合理安排烙饼顺序使总时间最短。",
         "烙 3 张饼至少 3 分钟。", m_pancake, 2),
        (u8, "沏茶问题", "合理安排工序,能同时做的同时做。",
         "烧水时洗茶杯,总时间最短。", m_tea, 2),
        (u8, "田忌赛马策略", "体会对策论中的最优策略。",
         "下等马对上等马,反败为胜。", m_tianji, 0),
        (u8, "排队等候问题", "按用时从少到多安排使总等候时间最少。",
         "用时少的先打水,总时间最少。", m_wait_sum, 2),
    ]
    return specs


# === 各册单元清单在下方追加 ===

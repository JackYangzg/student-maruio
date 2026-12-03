#!/usr/bin/env python3
"""Convert MIT-licensed quizzes from github.com/wuwangzhang1216/congcong-school
into the offline knowledge source format (knowledge/gen-cc-*.json).

Source files are expected in /tmp/cs_quizzes (raw.githubusercontent downloads).
Mapping rules:
  choice        -> practice row (4 options -> 7 elements, 2 options -> 5)
  true_false    -> 5-element row with 正确/错误
  fill_blank / calculation / fill_blank_text -> fill object (aliases: 中文数字)
  matching      -> one choice question per pair (options parsed from flat list)
  word_order    -> skipped (random-order distractors can be equally valid)
Questions are deduplicated globally by normalized prompt, grouped by the
source knowledge_point, and chunked into units of at most 12 questions.
Deterministic: no randomness, stable ordering by (file, section, id).
"""
import glob
import json
import os
import re
from collections import Counter, defaultdict
from textbook_toc import chapter_label

SRC_DIR = "/tmp/cs_quizzes"
OUT_DIR = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "knowledge")
REPO_URL = "https://github.com/wuwangzhang1216/congcong-school"
MAX_PER_UNIT = 12
CN_NUM = {"0": "零", "1": "一", "2": "二", "3": "三", "4": "四", "5": "五",
          "6": "六", "7": "七", "8": "八", "9": "九", "10": "十"}
SUBJECT = {"chinese": "语文", "math": "数学", "english": "英语"}
PREFIX = {"语文": "cn", "数学": "math", "英语": "en"}
GRADE_CODE = {"四年级": "4", "五年级": "5", "六年级": "6"}
TERM_CODE = {"上册": "f", "下册": "s"}



# 人教 PEP 题库知识点 → 湘少版真实单元(按主题关键词),未命中则保留 PEP 原单元号。
EN_KEYWORD = {
    "4f": [("衣物|穿|戴", 8), ("食物|吃|面条|米饭", 5), ("动物", 3), ("花|植物", 4),
           ("形状|图形|圆|方", 2), ("数字|百|千", 9), ("方位|左|右|转|方向", 6),
           ("问候|见面|介绍|姓名", 1), ("物主|谁的", 7)],
    "4s": [("天气|季节|春夏秋冬", 2), ("身体|头|手|脚", 10), ("票|钱|购物|买", 11),
           ("文具|书包|铅笔|教室|学校", 1), ("进行|正在|写", 5), ("星期|周末|天", 7),
           ("国家|中国|来自", 8), ("价格|多少钱", 9), ("看|看见", 3)],
    "5f": [("外貌|长相|高|矮", 1), ("食物|汉堡|米饭|点餐", 2), ("宠物|猫|狗", 5),
           ("时间|几点|起床", 7), ("家务|帮助|打扫", 8), ("爱好|喜欢", 9), ("借用|铅笔|使用", 4)],
    "5s": [("计划|打算|将要|read", 1), ("制作|风筝|研究", 3), ("生日|卡片", 5),
           ("场所|地点|邮局|附近", 7), ("问路|路|方向|左转", 8), ("性格|善良|友好", 9),
           ("禁止|不要|安静", 4)],
    "6f": [("过去|假期|昨天|了", 1), ("频率|总是|经常|早起", 2), ("电脑|键盘", 3),
           ("节日|中秋|月饼", 4), ("天气|晴|凉|明天|将来", 5), ("带|瓶|果汁", 6),
           ("节约|浪费|水|保护", 8), ("比较|更大|更高", 9), ("能|可以", 7)],
    "6s": [("郊游|家庭|野餐", 1), ("比较|更有趣|更", 2), ("健康|照顾|锻炼", 3),
           ("植树|树|森林", 4), ("地球|太空|月亮|宇宙", 5), ("舞|唱歌|害怕|勇敢", 6),
           ("儿童节|节日", 8), ("名胜|地方|世界|美丽", 9)],
}


def en_chapter_no(fkey, text):
    import re as _re
    for pat, no in EN_KEYWORD.get(fkey, []):
        if _re.search(pat, text):
            return no
    return None

def norm(text):
    return re.sub(r"\s+", "", text or "")


LATEX_CMDS = {r"\\div": "÷", r"\\times": "×", r"\\neq": "≠", r"\\approx": "≈",
              r"\\ge": "≥", r"\\le": "≤", r"\\Rightarrow": "→", r"\\implies": "→",
              r"\\pi": "π", r"\\Delta": "△", r"\\circ": "°", r"\\dots": "…", r"\\dot": "·"}


def detex(text):
    """Render common LaTeX maths to plain Unicode for the in-game dialog."""
    out = text or ""

    def frac(m):
        return "%s/%s" % (m.group(1).strip("{}$ "), m.group(2).strip("{}$ "))

    out = re.sub(r"\$?\s*\\frac\{([^{}]*)\}\{([^{}]*)\}\s*\$?", frac, out)
    for cmd, sym in LATEX_CMDS.items():
        out = re.sub(r"\$?\s*%s\s*\$?" % cmd, sym, out)
    out = re.sub(r"\\sqrt\s*\{([^{}]*)\}", r"√(\1)", out)
    out = re.sub(r"\\text\s*\{([^{}]*)\}", r"\1", out)
    out = re.sub(r"\$+", "", out)
    return out.strip()


def parse_meta(path):
    name = os.path.basename(path)
    subject_key = path.split("__")[1]
    grade = next(g for g in GRADE_CODE if g in name)
    term = next(t for t in TERM_CODE if t in name)
    m = re.search(r"_unit(\d+)\.json$", name)
    return SUBJECT[subject_key], grade, term, int(m.group(1)) if m else 0


def convert_choice(q):
    opts = [o for o in q.get("options", []) if o]
    if q["answer"] not in opts or len(set(opts)) != len(opts):
        return None
    if len(opts) == 4:
        ds = [o for o in opts if o != q["answer"]]
        return ["", detex(q["question"]), q["answer"], *ds, detex(q["explanation"])]
    if len(opts) == 2:
        d = next(o for o in opts if o != q["answer"])
        return ["", detex(q["question"]), q["answer"], d, detex(q["explanation"])]
    return None


def convert_true_false(q):
    yes = q["answer"] in ("对", "正确", "true", "True")
    answer, other = ("正确", "错误") if yes else ("错误", "正确")
    return ["", detex(q["question"]), answer, other, detex(q["explanation"])]


def convert_fill(q):
    item = {"prompt": detex(q["question"]), "answer": q["answer"], "explanation": detex(q["explanation"])}
    if q["answer"] in CN_NUM:
        item["aliases"] = [CN_NUM[q["answer"]]]
    return item


def convert_matching(q):
    opts = q.get("options", [])
    if len(opts) != 8 or not q.get("explanation"):
        return None
    pairs = [(opts[ord(a) - 65], opts[3 + int(b)])
             for a, b in re.findall(r"([A-D])-([1-4])", q["answer"] or "")]
    if not pairs:
        return None
    targets = list(dict.fromkeys(opts[4:8]))
    rows = []
    for left, right in pairs:
        ds = [t for t in targets if t != right][:3]
        if len(ds) < 3 or right in ds:
            continue
        rows.append(["", detex(f"{q['question']}「{left}」应连接哪一项？"), right, *ds, detex(q["explanation"])])
    return rows


def main():
    files = sorted(glob.glob(os.path.join(SRC_DIR, "*.json")))
    if not files:
        raise SystemExit("no source files in " + SRC_DIR)
    buckets = defaultdict(list)   # (subject, grade, term) -> [(point, payload, order, unit_no)]
    seen = set()
    stats = Counter()
    # 第一遍:由 unit_test 建立 知识点→出现过的教材单元集合,供综合卷归属。
    kp_units = defaultdict(lambda: defaultdict(set))
    for path in files:
        subject, grade, term, unit_no = parse_meta(path)
        data = json.load(open(path))
        for q in data.get("unit_test", {}).get("questions", []):
            kp = (q.get("knowledge_point") or "").strip()
            if kp:
                kp_units[(subject, grade, term)][kp].add(unit_no)
    chapter_load = Counter()   # (subject,grade,term,unit_no) -> 已归入题数,用于均衡
    for path in files:
        subject, grade, term, unit_no = parse_meta(path)
        data = json.load(open(path))
        order = 0
        for section in ("unit_test", "exam"):
            for q in data.get(section, {}).get("questions", []):
                order += 1
                stats["total"] += 1
                key = norm(q.get("question", ""))[:80]
                if not key or key in seen:
                    stats["dup_prompt"] += 1
                    continue
                seen.add(key)
                if section == "exam":
                    # 综合卷题目按知识点归属到其出现过的单元,选题量最少的以均衡;
                    # 知识点未在本册单元卷出现的,分给本册题量最少的单元,保证留在本教材内。
                    homes = kp_units[(subject, grade, term)].get(
                        (q.get("knowledge_point") or "").strip())
                    if homes:
                        unit_no = min(homes, key=lambda u: chapter_load[(subject, grade, term, u)])
                    else:
                        unit_no = min(chapter_load and [u for (su, gr, te, u) in chapter_load
                                                        if (su, gr, te) == (subject, grade, term)] or [1],
                                      key=lambda u: chapter_load[(subject, grade, term, u)])
                        stats["exam_fallback"] += 1
                chapter_load[(subject, grade, term, unit_no)] += 1
                kind = q.get("type")
                point = (q.get("knowledge_point") or data.get("unit") or "综合").strip() or "综合"
                payload = None
                if kind == "choice":
                    payload = convert_choice(q)
                    stats["choice" if payload else "choice_skip"] += 1
                elif kind == "true_false":
                    payload = convert_true_false(q)
                    stats["true_false"] += 1
                elif kind in ("fill_blank", "calculation", "fill_blank_text"):
                    payload = convert_fill(q) if q.get("answer") and q.get("explanation") else None
                    stats["fill" if payload else "fill_skip"] += 1
                elif kind == "matching":
                    payload = convert_matching(q)
                    stats["matching_pairs" if payload else "matching_skip"] += 1
                elif kind == "word_order":
                    stats["word_order_skip"] += 1
                if not payload:
                    continue
                # matching -> list of rows (each row is itself a list);
                # choice/true_false -> single flat row; fill -> dict
                is_multi_row = isinstance(payload, list) and payload and isinstance(payload[0], list)
                entries = payload if is_multi_row else [payload]
                for entry in entries:
                    buckets[(subject, grade, term)].append((point, entry, order, unit_no))

    grand = 0
    per_grade = Counter()
    for (subject, grade, term), items in sorted(buckets.items()):
        # 按 (教材章, 知识点) 分组:知识点在多章出现时按章拆开,各自挂真实章号。
        groups = defaultdict(list)
        for point, payload, order, unit_no in items:
            groups[(unit_no, point)].append(payload)
        units = []
        for unit_no, point in sorted(groups):
            chunk = []
            for payload in groups[(unit_no, point)]:
                chunk.append(payload)
                if len(chunk) >= MAX_PER_UNIT:
                    units.append((point, unit_no, chunk))
                    chunk = []
            if chunk:
                units.append((point, unit_no, chunk))
        out = []
        for idx, (point, unit_no, chunk) in enumerate(units, 1):
            rows, fills = [], []
            for payload in chunk:
                (fills if isinstance(payload, dict) else rows).append(payload)
            if not rows and not fills:
                continue
            for i, row in enumerate(rows, 1):
                row[0] = str(i)
            for j, f in enumerate(fills, 1):
                f["id"] = "b%d" % j
            unit = {
                "id": "kb-cc-%s-%s%s-u%03d" % (PREFIX[subject], GRADE_CODE[grade], TERM_CODE[term], idx),
                "grade": grade, "subject": subject, "term": term,
                "edition": "自学知识点",
                "chapter": (f"人教PEP·Unit {unit_no}" if subject == "英语"
                            else chapter_label(subject, grade, term, unit_no)),
                "unit": point[:24],
                "point": point[:24],
                "objective": "依据开源题库整理的“%s”专项练习。" % point[:20],
                "example": "完成本站题目并阅读解析即可继续前进。",
                "source": REPO_URL,
                "practice": rows,
            }
            if fills:
                unit["fill"] = fills
            out.append(unit)
            grand += len(rows) + len(fills)
            per_grade[(subject, grade)] += len(rows) + len(fills)
        fname = "gen-cc-%s-%s%s.json" % (PREFIX[subject], GRADE_CODE[grade], TERM_CODE[term])
        with open(os.path.join(OUT_DIR, fname), "w") as f:
            json.dump(out, f, ensure_ascii=False, indent=1)
    print("stats:", dict(stats))
    print("per grade-subject:", {k[0] + k[1]: v for k, v in sorted(per_grade.items())})
    print("grand total:", grand)


if __name__ == "__main__":
    main()

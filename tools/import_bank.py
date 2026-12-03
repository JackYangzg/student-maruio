"""Convert the 2022-curriculum question bank into offline self-study units.

Idempotent: each run drops previously imported units (identified by the
``kb-<subject>-<grade><f|s>-u<nn>`` id prefix) and rebuilds them from the
read-only source bank, leaving the original 144 authored questions untouched.
"""
import argparse
import json
import os
import re
from collections import OrderedDict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_BANK = Path.home() / "WorkBuddy/生活相关/deliverables/mario-edu/resources/question-bank"
CURRICULUM_PDF = "https://www.moe.gov.cn/srcsite/A26/s8001/202204/W020220510531636118932.pdf"
SUBJECT_CN = {"CHINESE": "语文", "MATH": "数学", "ENGLISH": "英语"}
SUBJECT_SLUG = {"CHINESE": "cn", "MATH": "math", "ENGLISH": "en"}
SUBJECT_ORDER = {"CHINESE": 0, "MATH": 1, "ENGLISH": 2}
GRADE_CN = {4: "四年级", 5: "五年级", 6: "六年级"}
TERM_CN = {"FIRST": "上册", "SECOND": "下册"}
TERM_CODE = {"FIRST": "f", "SECOND": "s"}
UNIT_CN = ("一", "二", "三", "四", "五", "六", "七", "八")
IMPORTED_UNIT = re.compile(r"^kb-(?:cn|math|en)-[456][fs]-u\d{2}$")
POSITION_WORD = re.compile(r"^第[一二三四1234]个$")


def load_bank(bank: Path):
    """Load the read-only source questions and knowledge-point names."""
    questions = json.loads((bank / "questions.json").read_text())
    knowledge = json.loads((bank / "knowledge-points.json").read_text())
    names = {item["kpId"]: item["name"] for item in knowledge["knowledgePoints"]}
    chapter_path = bank / "expansion-chapters.json"
    chapters = {}
    if chapter_path.exists():
        payload = json.loads(chapter_path.read_text())
        chapters = {item["kpId"]: item.get("chapter", "") for item in payload.get("chapters", [])}
    return questions, names, chapters


def unit_identity(taxonomy):
    """Return the stable grouping key of a question."""
    return (taxonomy["subject"], taxonomy["grade"], taxonomy["semester"], taxonomy["unit"])


def unit_id(identity):
    """Build the globally unique id of an imported unit."""
    subject, grade, semester, unit = identity
    return f"kb-{SUBJECT_SLUG[subject]}-{grade}{TERM_CODE[semester]}-{unit.lower()}"


def point_of(questions, names):
    """Join the knowledge-point names of a group, truncated for the HUD."""
    result = []
    for question in questions:
        for kp_id in question["taxonomy"]["knowledgePointIds"]:
            name = names.get(kp_id, "").strip()
            if name and name not in result:
                result.append(name)
    return "、".join(result)[:36] if result else "单元综合练习"


def objective_of(questions):
    """Summarize the curriculum standards quoted in the group analyses."""
    standards = []
    for question in questions:
        analysis = question["analysis"]
        if "【课标依据】" in analysis:
            standard = analysis.split("【课标依据】", 1)[1].strip()
            if standard and standard not in standards:
                standards.append(standard)
        if len(standards) >= 2:
            break
    if standards:
        return "；".join(standards)[:80]
    return "依据2022年版义务教育课程标准，结合本单元知识点完成原创练习。"


def example_of(questions):
    """Take the first analysis lead as the unit-level worked example."""
    for question in questions:
        lead = question["analysis"].split("【课标依据】", 1)[0].strip()
        if lead:
            return lead[:70]
    return "读清题意，抓住关键词，再对照解析检查思路。"


def aliases_of(answer):
    """Filter voice acceptances down to at most ten textual answer variants."""
    correct = answer["fillAccept"][0].strip()
    result = []
    for value in answer.get("voiceAccept") or []:
        text = str(value).strip()
        if not text or text == correct:
            continue
        if re.fullmatch(r"[A-Da-d]", text) or re.fullmatch(r"选[A-Da-d]", text):
            continue
        if POSITION_WORD.fullmatch(text):
            continue
        if text in result:
            continue
        result.append(text)
        if len(result) == 10:
            break
    return result


def practice_row(question, item):
    """Convert a choice question into a 5- or 7-element practice row."""
    stem = question["stem"]["text"].strip()
    analysis = question["analysis"].strip()
    kind = question["type"]
    if kind in ("SINGLE_CHOICE", "PICTURE_WORD"):
        options = question["options"]
        key = question["answer"]["key"]
        correct = next(option["text"].strip() for option in options if option["key"] == key)
        distractors = [option["text"].strip() for option in options if option["key"] != key]
        if len(distractors) != 3:
            raise ValueError(f"Expected 4 options for {question['questionId']}")
        row = [str(item), stem, correct, *distractors, analysis]
    elif kind == "JUDGE":
        correct = "正确" if question["answer"]["key"] == "A" else "错误"
        other = "错误" if correct == "正确" else "正确"
        row = [str(item), stem, correct, other, analysis]
    else:
        raise ValueError(f"Unexpected practice type {kind}: {question['questionId']}")
    if len(row) not in (5, 7) or not all(row):
        raise ValueError(f"Invalid practice row for {question['questionId']}")
    if row[2] in row[3:-1] or len(set(row[3:-1])) != len(row[3:-1]):
        raise ValueError(f"Duplicated options for {question['questionId']}")
    return row


def multi_of(question, item):
    """Convert a multiple-choice question while preserving its answer set."""
    options = [option["text"].strip() for option in question["options"]]
    keys = question["answer"]["key"].split("、")
    answers = [option["text"].strip() for option in question["options"] if option["key"] in keys]
    if len(options) != 4 or len(answers) not in (2, 3) or len(set(options)) != 4:
        raise ValueError(f"Invalid multi-choice question {question['questionId']}")
    return {
        "id": f"multi-{item}", "prompt": question["stem"]["text"].strip(),
        "options": options, "answers": answers, "explanation": question["analysis"].strip(),
    }


def blank_of(question, item):
    """Convert a fill-in-the-blank question into a fill object."""
    answer = question["answer"]
    correct = answer["fillAccept"][0].strip()
    blank = {
        "id": f"blank-{item}",
        "prompt": question["stem"]["text"].strip(),
        "answer": correct,
        "explanation": question["analysis"].strip(),
    }
    aliases = aliases_of(answer)
    if aliases:
        blank["aliases"] = aliases
    return blank


def build_unit(identity, questions, names, chapters):
    """Build one self-study unit from a group of source questions."""
    subject, grade, semester, unit = identity
    code = int(unit[1:]) - 1
    if not 0 <= code < len(UNIT_CN):
        raise ValueError(f"Unknown unit code: {unit}")
    practice = []
    blanks = []
    multi = []
    item = 0
    blank_item = 0
    multi_item = 0
    for question in questions:
        if question["type"] == "FILL_BLANK":
            blank_item += 1
            blanks.append(blank_of(question, blank_item))
        elif question["type"] == "MULTI_CHOICE":
            multi_item += 1
            multi.append(multi_of(question, multi_item))
        else:
            item += 1
            practice.append(practice_row(question, item))
    result = {
        "id": unit_id(identity),
        "grade": GRADE_CN[grade],
        "subject": SUBJECT_CN[subject],
        "term": TERM_CN[semester],
        "unit": "单元" + UNIT_CN[code],
        "point": point_of(questions, names),
        "objective": objective_of(questions),
        "example": example_of(questions),
        "source": CURRICULUM_PDF,
        "practice": practice,
    }
    if blanks:
        result["fill"] = blanks
    if multi:
        result["multi"] = multi
    chapter = next((chapters.get(kp, "") for q in questions for kp in q["taxonomy"]["knowledgePointIds"] if chapters.get(kp)), "")
    if chapter:
        result["chapter"] = chapter
    return result


def main():
    """Rebuild imported units in all three subject source files."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--bank",
        type=Path,
        default=Path(os.environ.get("MARIO_QUESTION_BANK", DEFAULT_BANK)),
        help="题库目录（包含 questions.json 与 knowledge-points.json）；也可用 MARIO_QUESTION_BANK 环境变量",
    )
    args = parser.parse_args()
    questions, names, chapters = load_bank(args.bank)
    grouped = OrderedDict()
    for question in questions:
        grouped.setdefault(unit_identity(question["taxonomy"]), []).append(question)
    identities = sorted(grouped, key=lambda key: (
        SUBJECT_ORDER[key[0]], key[1], 0 if key[2] == "FIRST" else 1, key[3]))

    report = {"SINGLE_CHOICE": 0, "MULTI_CHOICE": 0, "PICTURE_WORD": 0, "JUDGE": 0, "FILL_BLANK": 0}
    for question in questions:
        report[question["type"]] += 1

    counts = {}
    for slug in ("cn", "math", "en"):
        path = ROOT / "knowledge" / f"{slug}.json"
        original = json.loads(path.read_text())
        kept = [unit for unit in original if not IMPORTED_UNIT.match(unit["id"])]
        removed = len(original) - len(kept)
        added = [build_unit(key, grouped[key], names, chapters) for key in identities
                 if SUBJECT_SLUG[key[0]] == slug]
        merged = kept + added
        path.write_text(json.dumps(merged, ensure_ascii=False, indent=2) + "\n")
        counts[slug] = (len(kept), removed, len(added))

    print(f"分组数：{len(identities)}")
    print("题型转换：" + "、".join(f"{name} {count}题" for name, count in report.items()))
    for slug, (kept, removed, added) in counts.items():
        print(f"{slug}.json：保留原始 {kept} 单元，剔除旧导入 {removed} 单元，新增 {added} 单元")
    print(f"追加题数：{len(questions)}")


if __name__ == "__main__":
    main()

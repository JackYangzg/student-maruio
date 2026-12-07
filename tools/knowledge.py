"""Compile independently authored supplementary units for offline use."""
import hashlib
import json
from pathlib import Path
import sys
sys.path.insert(0, str(Path(__file__).resolve().parent))
from textbook_toc import chapter_sort_key

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
EDITION = "学校教材（待确认）"
books = []
ids = set()
total_questions = 0
for path in sorted((ROOT / "knowledge").glob("*.json")):
    for unit in json.loads(path.read_text()):
        if unit["grade"] not in ("三年级", "四年级", "五年级", "六年级") or unit["term"] not in ("上册", "下册"):
            raise ValueError(f"Unknown grade or term in {path}")
        key = unit["id"]
        if not key.startswith("kb-") or key in ids:
            raise ValueError(f"Invalid or duplicate unit ID: {key}")
        ids.add(key)
        questions = []
        for row in unit["practice"]:
            # 变长行：[编号, 题干, 答案, *干扰项, 解析]；5 元素=2 选项，7 元素=4 选项。
            if len(row) < 5 or not all(row):
                raise ValueError(f"Invalid practice row in {key}: {row}")
            item, prompt, answer = row[0], row[1], row[2]
            distractors = list(row[3:-1])
            explanation = row[-1]
            qid = f"{key}-{item}"
            options = [answer] + distractors
            if qid in ids or answer in distractors or len(set(options)) != len(options):
                raise ValueError(f"Invalid item: {qid}")
            ids.add(qid)
            total_questions += 1
            # 按题目全局序号轮转正确项位置，取代旧的单元内反转；旧的两选项题依旧合法。
            offset = total_questions % len(options)
            options = options[offset:] + options[:offset]
            questions.append(dict(id=qid, prompt=prompt, options=options, answer=answer,
                                  explanation=explanation, type="选择", source="项目原创",
                                  review="待双审", reviewers=[], copyright="项目原创", tag=unit["point"]))
        multi = unit.get("multi") or []
        if isinstance(multi, dict):
            multi = [multi]
        for index, item in enumerate(multi):
            qid = key + "-" + item["id"]
            options = item["options"]
            answers = item["answers"]
            letters = ["ABCD"[i] for i, text in enumerate(options) if text in answers]
            if qid in ids or len(options) != 4 or len(set(options)) != 4 or len(letters) not in (2, 3):
                raise ValueError(f"Invalid multi item: {qid}")
            ids.add(qid)
            total_questions += 1
            questions.add(dict(id=qid, prompt=item["prompt"], options=options,
                               answer="、".join(letters), explanation=item["explanation"],
                               type="多选", source="项目原创", review="待双审", reviewers=[],
                               copyright="项目原创", tag=unit["point"]))
        blanks = unit.get("fill") or []
        if isinstance(blanks, dict):
            blanks = [blanks]
        if not questions and not blanks:
            raise ValueError(f"Incomplete unit: {key}")
        if not all(unit[k] for k in ("objective", "example", "source", "unit", "point")):
            raise ValueError(f"Incomplete unit: {key}")
        for index, blank in enumerate(blanks):
            qid = key + "-" + blank["id"]
            if qid in ids or not all(blank[k] for k in ("prompt", "answer", "explanation")):
                raise ValueError(f"Invalid blank: {qid}")
            ids.add(qid)
            total_questions += 1
            questions.insert(1 + index, dict(blank, id=qid, type="填空", source="项目原创",
                                             review="待双审", reviewers=[], copyright="项目原创",
                                             tag=unit["point"]))
        by_id = {q["id"]: q for q in questions}
        for item, clip in unit.get("listening", {}).items():
            qid = f"{key}-{item}"
            if qid not in by_id or clip != qid + ".m4a" or not (ASSETS / "listening" / clip).is_file():
                raise ValueError(f"Invalid listening clip: {qid}")
            by_id[qid]["audio"] = clip
        level = {k: v for k, v in unit.items() if k not in ("practice", "fill", "multi", "listening")}
        status = "原创自学 · 待双审"
        if unit["source"].startswith("https://github.com/wuwangzhang1216/congcong-school/blob/"):
            status = "开源题库 · 待双审"
            for question in questions:
                question.update(source=unit["source"], copyright="congcong-school · MIT")
        level.update(status=status, questions=questions)
        edition = unit.get("edition") or EDITION
        book = next((book for book in books
                     if all(book[k] == unit[k] for k in ("grade", "subject", "term"))
                     and book["edition"] == edition), None)
        if book is None:
            book = dict(grade=unit["grade"], subject=unit["subject"], term=unit["term"],
                        edition=edition, source=unit["source"], version=1, levels=[])
            books.append(book)
        book["levels"].append(level)
for book in books:
    book["levels"].sort(key=chapter_sort_key)   # 章节号稳定排序,同章保持原有顺序
raw = json.dumps(books, ensure_ascii=False, indent=2).encode()
(ASSETS / "knowledge.json").write_bytes(raw)
(ASSETS / "knowledge.sha256").write_text(hashlib.sha256(raw).hexdigest())

"""Compile independently authored supplementary units for offline use."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
EDITION = "知识点自学"
books = []
ids = set()
for path in sorted((ROOT / "knowledge").glob("*.json")):
    for unit in json.loads(path.read_text()):
        if unit["grade"] not in ("四年级", "五年级", "六年级") or unit["term"] not in ("上册", "下册"):
            raise ValueError(f"Unknown grade or term in {path}")
        key = unit["id"]
        if not key.startswith("kb-") or key in ids:
            raise ValueError(f"Invalid or duplicate unit ID: {key}")
        ids.add(key)
        questions = []
        for row in unit["practice"]:
            item, prompt, answer, distractor, explanation = row
            qid = f"{key}-{item}"
            if qid in ids or answer == distractor or not all(row):
                raise ValueError(f"Invalid item: {qid}")
            ids.add(qid)
            options = [answer, distractor]
            if len(questions) % 2 == 0:
                options.reverse()
            questions.append(dict(id=qid, prompt=prompt, options=options, answer=answer,
                                  explanation=explanation, type="选择", source="项目原创",
                                  review="待双审", reviewers=[], copyright="项目原创", tag=unit["point"]))
        if not questions or not all(unit[k] for k in ("objective","example","source","unit","point")):
            raise ValueError(f"Incomplete unit: {key}")
        if "fill" in unit:
            blank = unit["fill"]
            qid = key + "-" + blank["id"]
            if qid in ids or not all(blank[k] for k in ("prompt","answer","explanation")):
                raise ValueError(f"Invalid blank: {qid}")
            ids.add(qid)
            questions.insert(1,dict(blank,id=qid,type="填空",source="项目原创",review="待双审",
                                    reviewers=[],copyright="项目原创",tag=unit["point"]))
        level = {k:v for k,v in unit.items() if k not in ("practice","fill")}
        level.update(status="原创自学 · 待双审", questions=questions)
        book = next((book for book in books if all(book[k] == unit[k] for k in ("grade","subject","term"))), None)
        if book is None:
            book = dict(grade=unit["grade"], subject=unit["subject"], term=unit["term"],
                        edition=EDITION, source=unit["source"], version=1, levels=[])
            books.append(book)
        book["levels"].append(level)
raw = json.dumps(books, ensure_ascii=False, indent=2).encode()
(ASSETS / "knowledge.json").write_bytes(raw)
(ASSETS / "knowledge.sha256").write_text(hashlib.sha256(raw).hexdigest())

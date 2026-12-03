"""Validate the formal curriculum and rebuild the offline coverage matrix."""
import json
import hashlib
from pathlib import Path

root = Path(__file__).resolve().parents[1]
assets = root / 'app/src/main/assets'
subjects = ['语文', '数学', '英语']
books = []
level_ids = set()
question_ids = set()
for file in sorted((root/'curriculum').glob('*.json')):
    book = json.loads(file.read_text())
    assert book['grade'] in ('四年级','五年级','六年级') and book['subject'] in subjects
    assert book['term'] in ('上册','下册') and book['edition'] and book['source'] and book['version']
    for level in book['levels']:
        assert all(level[k] for k in ('id','unit','point','objective','example','status'))
        assert level['id'] not in level_ids and level['id'] not in ('math-v1','cn-v1','en-v1')
        level_ids.add(level['id'])
        level['subject'] = book['subject']
        assert level['status'] in ('已开放','制作中','待审校')
        if level['status'] == '已开放':
            assert len(level['questions']) >= 1 and level['copyright'] == '已授权'
            for q in level['questions']:
                assert all(q[k] for k in ('id','prompt','explanation','source','type','tag'))
                assert q['review'] == '已双审' and len(set(filter(None,q['reviewers']))) >= 2
                assert q['copyright'] == '已授权' and q['answer']
                if q['type'] != '填空':
                    assert q['answer'] in q['options'] and len(set(q['options'])) >= 2
                assert q['id'] not in question_ids
                question_ids.add(q['id'])
    books.append(book)
for grade in ('四年级','五年级','六年级'):
    for subject in subjects:
        for term in ('上册','下册'):
            if not any((b['grade'],b['subject'],b['term']) == (grade,subject,term) for b in books):
                books.append(dict(grade=grade, subject=subject, term=term, edition='学校教材（待确认）',levels=[]))
raw = json.dumps(books,ensure_ascii=False,indent=2).encode()
(assets/'catalog.json').write_bytes(raw)
(assets/'catalog.sha256').write_text(hashlib.sha256(raw).hexdigest())

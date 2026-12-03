"""Build the bundled original practice pack and its integrity manifest."""
import hashlib
import json
from pathlib import Path

assets = Path(__file__).resolve().parents[1] / 'app/src/main/assets'
topics = [
    ('语文', '辨析近义词', [
        ('宁静', '安静', '喧闹'), ('迅速', '快速', '迟缓'), ('细心', '仔细', '粗心'),
        ('称赞', '赞扬', '批评'), ('珍惜', '爱惜', '浪费'), ('辽阔', '广阔', '狭小')]),
    ('英语', '理解日常词汇', [
        ('river', '河流', '山脉'), ('library', '图书馆', '操场'), ('cloudy', '多云的', '晴朗的'),
        ('autumn', '秋天', '春天'), ('between', '在两者之间', '在上方'), ('yesterday', '昨天', '明天')])]
levels = []
for subject, point, words in topics:
    qs = []
    for i, (word, answer, distractor) in enumerate(words):
        prompt = f'哪个词和“{word}”意思相近？' if subject == '语文' else f'{word} 的中文意思是什么？'
        qs.append((prompt, answer, distractor, f'“{word}”的意思可以用“{answer}”表达。'))
    levels.append((subject, point, qs))
levels.append(('数学', '计算长方形周长', [
    (f'长方形长 {a} 厘米，宽 {b} 厘米。周长是多少厘米？', str(2*(a+b)), str(a+b),
     f'两条长和两条宽相加，周长是 2 ×（{a} + {b}）= {2*(a+b)} 厘米。')
    for a,b in [(7,3),(8,4),(9,2),(10,5),(12,7),(15,6)]]))
pack = []
for subject, point, qs in levels:
    key = {'语文':'cn','数学':'math','英语':'en'}[subject] + '-v1'
    questions = [dict(id=f'{key}-{i+1}', prompt=p, options=[a,b][::1 if i%2 else -1],
                      answer=a, explanation=e, tag=point, source='项目原创', review='待双审',
                      reviewers=[], copyright='项目原创', type='选择') for i,(p,a,b,e) in enumerate(qs)]
    pack.append(dict(id=key,subject=subject,point=point,edition='原创体验',version=1,questions=questions))
data = json.dumps(pack, ensure_ascii=False, indent=2).encode()
(assets/'practice.json').write_bytes(data)
(assets/'practice.sha256').write_text(hashlib.sha256(data).hexdigest())

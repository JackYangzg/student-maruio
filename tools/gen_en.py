#!/usr/bin/env python3
"""湘少版小学英语(三年级起点)4~6 年级原创题生成器。

按各册 Unit 主题组织词库,题型:英译汉/汉译英选择、语法单选、拼写填空。
题干全局去重(对 en.json 与 gen-cc-en-*.json),跨册同词自动跳过。
固定种子,幂等(覆盖自身输出)。运行: python3 tools/gen_en.py
"""
from __future__ import annotations

import json
import random
from pathlib import Path

import gen_math as gm
from gen_math_supp import build_supp, spec

SEED = 2028
Know = Path(__file__).resolve().parents[1] / "knowledge"
SOURCE = "https://github.com/TapXWorld/ChinaTextbook (湘少版目录对齐,题目原创)"

BANKS = {
    "4f": [
        ("hello", "你好", "问候"), ("name", "名字", "问候"), ("friend", "朋友", "问候"),
        ("teacher", "老师", "问候"), ("morning", "早晨", "问候"), ("goodbye", "再见", "问候"),
        ("student", "学生", "问候"),
        ("circle", "圆形", "形状"), ("square", "正方形", "形状"), ("triangle", "三角形", "形状"),
        ("line", "直线", "形状"), ("star", "星形", "形状"),
        ("elephant", "大象", "动物"), ("tiger", "老虎", "动物"), ("monkey", "猴子", "动物"),
        ("panda", "熊猫", "动物"), ("lion", "狮子", "动物"), ("rabbit", "兔子", "动物"),
        ("flower", "花", "植物"), ("tree", "树", "植物"), ("grass", "草", "植物"),
        ("leaf", "叶子", "植物"),
        ("noodles", "面条", "食物"), ("rice", "米饭", "食物"), ("milk", "牛奶", "食物"),
        ("egg", "鸡蛋", "食物"), ("bread", "面包", "食物"), ("water", "水", "食物"),
        ("left", "左", "方位"), ("right", "右", "方位"), ("stop", "停", "方位"), ("turn", "转弯", "方位"),
        ("sweater", "毛衣", "衣物"), ("shirt", "衬衫", "衣物"), ("skirt", "短裙", "衣物"),
        ("dress", "连衣裙", "衣物"), ("shoe", "鞋", "衣物"), ("hat", "帽子", "衣物"),
        ("hundred", "一百", "数字"), ("thousand", "一千", "数字"), ("twenty", "二十", "数字"),
        ("fifty", "五十", "数字"),
    ],
    "4s": [
        ("head", "头", "身体"), ("hand", "手", "身体"), ("foot", "脚", "身体"),
        ("eye", "眼睛", "身体"), ("ear", "耳朵", "身体"), ("nose", "鼻子", "身体"),
        ("mouth", "嘴", "身体"), ("hair", "头发", "身体"), ("arm", "手臂", "身体"),
        ("leg", "腿", "身体"),
        ("ticket", "票", "物品"), ("money", "钱", "物品"), ("buy", "买", "物品"),
        ("cheap", "便宜的", "物品"), ("expensive", "贵的", "物品"),
        ("pen", "钢笔", "文具"), ("pencil", "铅笔", "文具"), ("book", "书", "文具"),
        ("bag", "书包", "文具"), ("ruler", "尺子", "文具"), ("eraser", "橡皮", "文具"),
        ("sunny", "晴朗的", "天气"), ("rainy", "下雨的", "天气"), ("windy", "有风的", "天气"),
        ("cloudy", "多云的", "天气"), ("snowy", "下雪的", "天气"),
        ("run", "跑", "活动"), ("jump", "跳", "活动"), ("swim", "游泳", "活动"),
        ("sing", "唱歌", "活动"), ("dance", "跳舞", "活动"), ("draw", "画画", "活动"),
        ("kite", "风筝", "物品"), ("ball", "球", "物品"), ("toy", "玩具", "物品"),
    ],
    "5f": [
        ("tall", "高的", "外貌"), ("short", "矮的", "外貌"), ("fat", "胖的", "外貌"),
        ("thin", "瘦的", "外貌"), ("young", "年轻的", "外貌"), ("old", "年老的", "外貌"),
        ("kind", "和蔼的", "外貌"), ("pretty", "漂亮的", "外貌"),
        ("hamburger", "汉堡", "食物"), ("sandwich", "三明治", "食物"), ("juice", "果汁", "食物"),
        ("cola", "可乐", "食物"), ("fish", "鱼肉", "食物"), ("chicken", "鸡肉", "食物"),
        ("soup", "汤", "食物"),
        ("cat", "猫", "宠物"), ("dog", "狗", "宠物"), ("bird", "鸟", "宠物"),
        ("hamster", "仓鼠", "宠物"), ("turtle", "乌龟", "宠物"),
        ("early", "早的", "时间"), ("late", "晚的", "时间"), ("breakfast", "早餐", "时间"),
        ("lunch", "午餐", "时间"), ("dinner", "晚餐", "时间"),
        ("clean", "打扫", "家务"), ("wash", "洗", "家务"), ("cook", "做饭", "家务"),
        ("help", "帮助", "家务"),
        ("hobby", "爱好", "爱好"), ("collect", "收集", "爱好"), ("stamp", "邮票", "爱好"),
        ("piano", "钢琴", "爱好"), ("football", "足球", "爱好"), ("basketball", "篮球", "爱好"),
    ],
    "5s": [
        ("story", "故事", "计划"), ("research", "研究", "计划"), ("plan", "计划", "计划"),
        ("weekend", "周末", "计划"), ("make", "制作", "计划"),
        ("birthday", "生日", "生日"), ("party", "聚会", "生日"), ("gift", "礼物", "生日"),
        ("candle", "蜡烛", "生日"), ("balloon", "气球", "生日"), ("card", "卡片", "生日"),
        ("hospital", "医院", "场所"), ("bank", "银行", "场所"), ("park", "公园", "场所"),
        ("cinema", "电影院", "场所"), ("hotel", "宾馆", "场所"), ("bookstore", "书店", "场所"),
        ("street", "街道", "场所"), ("post office", "邮局", "场所"),
        ("straight", "直的", "问路"), ("crossroads", "十字路口", "问路"),
        ("near", "在……附近", "问路"), ("far", "远的", "问路"),
        ("friendly", "友好的", "性格"), ("strict", "严格的", "性格"), ("quiet", "安静的", "性格"),
        ("clever", "聪明的", "性格"), ("active", "活跃的", "性格"),
    ],
    "6f": [
        ("holiday", "假期", "假期"), ("visit", "拜访", "假期"), ("museum", "博物馆", "假期"),
        ("beach", "海滩", "假期"), ("trip", "旅行", "假期"), ("photo", "照片", "假期"),
        ("always", "总是", "频率"), ("usually", "通常", "频率"), ("often", "经常", "频率"),
        ("sometimes", "有时", "频率"), ("never", "从不", "频率"),
        ("computer", "电脑", "电脑"), ("keyboard", "键盘", "电脑"), ("mouse", "鼠标", "电脑"),
        ("screen", "屏幕", "电脑"), ("email", "电子邮件", "电脑"),
        ("festival", "节日", "节日"), ("mooncake", "月饼", "节日"), ("lantern", "灯笼", "节日"),
        ("weather", "天气", "天气"), ("cool", "凉爽的", "天气"), ("warm", "温暖的", "天气"),
        ("cold", "寒冷的", "天气"), ("hot", "热的", "天气"),
        ("bring", "带来", "携带"), ("bottle", "瓶子", "携带"), ("basket", "篮子", "携带"),
        ("waste", "浪费", "节约"), ("save", "节约", "节约"), ("protect", "保护", "节约"),
    ],
    "6s": [
        ("outing", "郊游", "郊游"), ("picnic", "野餐", "郊游"), ("parent", "父母", "郊游"),
        ("together", "一起", "郊游"),
        ("healthy", "健康的", "健康"), ("exercise", "锻炼", "健康"), ("sleep", "睡觉", "健康"),
        ("fruit", "水果", "健康"), ("vegetable", "蔬菜", "健康"),
        ("earth", "地球", "太空"), ("space", "太空", "太空"), ("moon", "月亮", "太空"),
        ("planet", "行星", "太空"), ("land", "陆地", "太空"), ("sea", "海洋", "太空"),
        ("afraid", "害怕的", "情感"), ("brave", "勇敢的", "情感"), ("dark", "黑暗的", "情感"),
        ("night", "夜晚", "情感"),
        ("children", "儿童们", "世界"), ("world", "世界", "世界"), ("country", "国家", "世界"),
        ("famous", "著名的", "世界"), ("place", "地方", "世界"),
        ("song", "歌曲", "艺术"), ("singer", "歌手", "艺术"), ("painting", "绘画", "艺术"),
        ("plant", "种植", "自然"), ("forest", "森林", "自然"),
    ],
}

THEMES = {
    "4f": ["Nice to meet you", "It's a circle", "Look at this elephant", "These are flowers",
           "I like noodles", "Turn right!", "Whose is this?", "She wears a sweater",
           "It's one hundred", "词汇巩固", "语法·be 动词"],
    "4s": ["He has two feet", "Do you have a ticket?", "Do you have any money?",
           "What's the weather like?", "I can run fast", "词汇巩固", "语法与拼写"],
    "5f": ["What does she look like?", "I'd like a hamburger", "Do you want some rice?",
           "Can I have a pet?", "What time do you get up?", "Lingling helps her parents",
           "What's your hobby?", "词汇巩固", "语法与拼写"],
    "5s": ["We're going to read stories", "When's your birthday?", "There's a post office nearby",
           "Can you show me the way?", "He's kind to children", "词汇巩固", "语法与拼写"],
    "6f": ["What did you do during the holidays?", "Katie always gets up early",
           "The Mid-Autumn Festival is coming", "It will be sunny and cool tomorrow",
           "We shouldn't waste water", "This bird is bigger", "词汇巩固", "语法与拼写"],
    "6s": ["A family outing", "We should learn to take care of ourselves",
           "Our Earth looks like this in space", "I'm not afraid!",
           "International Children's Day", "Look at these beautiful places", "词汇巩固", "语法与拼写"],
}

GRADE_TERM = {"4f": ("四年级", "上册"), "4s": ("四年级", "下册"), "5f": ("五年级", "上册"),
              "5s": ("五年级", "下册"), "6f": ("六年级", "上册"), "6s": ("六年级", "下册")}


def seen_en():
    import glob
    seen = set()
    # gen-en2-*.json 是本生成器自身输出(每轮全量重写),不纳入去重集以保证幂等
    for pattern in ("en.json", "gen-cc-en-*.json"):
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


def build_vocab_items(bank, used_words):
    items = []
    by_cat = {}
    for w, cn, cat in bank:
        by_cat.setdefault(cat, []).append((w, cn))
    for w, cn, cat in bank:
        if w in used_words:
            continue
        used_words.add(w)
        same = [x for x in by_cat[cat] if x[0] != w]
        if len(same) >= 3:
            d_cn = [x[1] for x in same[:3]]
            d_w = [x[0] for x in same[:3]]
        else:
            others = [(x, c) for x, c, _ in bank if x != w][:3]
            d_cn = [c for _, c in others]
            d_w = [x for x, _ in others]
        items.append(gm.ex(f'单词 "{w}" 的中文意思是什么？', "选一选", None, cn,
                           d_cn, f"{w} 意为“{cn}”。", nofill=True))
        items.append(gm.ex(f'“{cn}”对应的英文单词是哪一个？', "选一选", None, w,
                           d_w, f"“{cn}”的英文是 {w}。", nofill=True))
    return items


def spelling_maker(bank):
    words = [(w, cn) for w, cn, _ in bank]

    def make(rng):
        w, cn = words[rng.randrange(len(words))]
        i = rng.randrange(1, max(2, len(w) - 1))
        masked = w[:i] + "_" + w[i + 1:]
        return gm.ex(f'把“{cn}”的英文单词补全:{masked}', "完整单词是哪一个？",
                     f'“{cn}”的英文补全:{masked}____。', w,
                     [w[:i] + "a" + w[i + 1:], w + "e", w[:i] + w[i] * 2 + w[i + 1:]],
                     f"“{cn}”的英文是 {w}。")
    return make


BE = [("I", "am"), ("He", "is"), ("She", "is"), ("It", "is"), ("They", "are"),
      ("We", "are"), ("The cat", "is"), ("My parents", "are"), ("The dog", "is"),
      ("Tom and I", "are"), ("My brother", "is"), ("Those ducks", "are"), ("Anne", "is")]


def g_be_factory(nouns):
    def g_be(rng):
        subj, ans = BE[rng.randrange(len(BE))]
        noun = nouns[rng.randrange(len(nouns))]
        others = [v for v in ("am", "is", "are") if v != ans]
        return gm.ex(f"选择:{subj} ____ {noun}. (am / is / are)", "选一选", None, ans, others,
                     f"主语 {subj} 搭配 {ans}。", opts=2, nofill=True,
                     check=lambda: (subj, ans) in BE)
    return g_be


g_be = g_be_factory(["my friend", "a student", "a teacher"])


VERBS_3 = ["get", "watch", "play", "read", "like", "go", "do"]


FORM3 = {"go": "goes", "do": "does", "watch": "watches"}


def g_third(rng):
    name = rng.choice(["Lingling", "Katie", "Mingming", "She", "He", "My sister"])
    v = VERBS_3[rng.randrange(len(VERBS_3))]
    form = FORM3.get(v, v + "s")
    return gm.ex(f"{name} ____ ({v}) up at seven every day.", "选一选", None,
                 form, [v, v + "ing", v + "ed"],
                 f"主语是第三人称单数,动词用 {form}。", nofill=True,
                 check=lambda: form == FORM3.get(v, v + "s"))


PAST = [("go", "went"), ("eat", "ate"), ("see", "saw"), ("do", "did"), ("have", "had"),
        ("take", "took"), ("buy", "bought"), ("come", "came"), ("get", "got")]


def g_past(rng):
    base, past = PAST[rng.randrange(len(PAST))]
    time = rng.choice(["yesterday", "last Sunday", "last week", "during the holidays"])
    return gm.ex(f"I ____ ({base}) to the park {time}.", "选一选", None,
                 past, [base, "going", base + "s"],
                 f"{time} 表示过去,动词用过去式 {past}。", nofill=True,
                 check=lambda: (base, past) in PAST)


def g_will(rng):
    w = rng.choice(["sunny", "cool", "warm", "cloudy"])
    return gm.ex(f"It ____ be {w} tomorrow.", "选一选", None,
                 "will", ["is", "are", "shall"],
                 "tomorrow 表示将来,用 will。", nofill=True, check=lambda: True)


COMP = [("tall", "taller"), ("strong", "stronger"), ("big", "bigger"),
        ("happy", "happier"), ("small", "smaller"), ("heavy", "heavier")]


def g_comp(rng):
    adj, comp = COMP[rng.randrange(len(COMP))]
    thing = rng.choice(["bird", "tree", "box", "elephant"])
    return gm.ex(f"This {thing} is ____ ({adj}) than that one.", "选一选", None,
                 comp, [adj, adj + "est", comp + "r"],
                 f"{adj} 的比较级是 {comp}。", nofill=True,
                 check=lambda: (adj, comp) in COMP)


def g_going(rng):
    v = rng.choice(["read", "visit", "watch", "make", "play"])
    return gm.ex(f"We are going to ____ ({v}) stories this weekend.", "选一选", None,
                 v, ["reads", "reading", v + "ed"],
                 "be going to 后接动词原形。", nofill=True, check=lambda: True)


def g_there(rng):
    if rng.random() < 0.5:
        return gm.ex("There ____ a post office near my school.", "选一选", None,
                     "is", ["are", "am", "be"],
                     "a post office 是单数,用 is。", nofill=True, check=lambda: True)
    return gm.ex("There ____ two bookstores on this street.", "选一选", None,
                 "are", ["is", "am", "be"],
                 "two bookstores 是复数,用 are。", nofill=True, check=lambda: True)


def g_should(rng):
    v = rng.choice(["waste", "save", "protect", "drink"])
    return gm.ex(f"We shouldn't ____ ({v}) water.", "选一选", None,
                 v, [v + "s", v + "ing", v + "ed"],
                 "shouldn't 后接动词原形。", nofill=True, check=lambda: True)


GRAMMAR = {
    "4f": g_be, "4s": g_be_factory(["a pupil", "my deskmate", "a new classmate"]),
    "5f": g_third, "5s": None, "6f": None, "6s": None,
}


def grammar_mix(key):
    table = {"5s": (g_going, g_there), "6f": (g_past, g_will, g_comp),
             "6s": (g_should, g_comp)}

    def make(rng):
        makers = table.get(key) or (GRAMMAR[key],)
        return makers[rng.randrange(len(makers))](rng)
    return make


UNIT_MAP = {
    "4f": {"问候": 1, "形状": 2, "动物": 3, "植物": 4, "食物": 5, "方位": 6, "衣物": 8, "数字": 9},
    "4s": {"文具": 1, "天气": 2, "活动": 4, "身体": 10, "物品": 12},
    "5f": {"外貌": 1, "食物": 2, "宠物": 5, "时间": 7, "家务": 8, "爱好": 9},
    "5s": {"计划": 1, "生日": 5, "场所": 7, "问路": 8, "性格": 9},
    "6f": {"假期": 1, "频率": 2, "电脑": 3, "节日": 4, "天气": 5, "携带": 6, "节约": 8},
    "6s": {"郊游": 1, "健康": 3, "自然": 4, "太空": 5, "艺术": 6, "情感": 7, "世界": 9},
}
WORD_UNIT = {"kite": 3, "ball": 3, "toy": 3, "ticket": 11}   # 仅 4s 微调
GRAMMAR_HOST = {"4f": 1, "4s": 1, "5f": 7, "5s": 1, "6f": 1, "6s": 3}


def main():
    rng = random.Random(SEED)
    seen = seen_en()
    used_words = set()
    from textbook_toc import chapter_label
    for key in ("4f", "4s", "5f", "5s", "6f", "6s"):
        grade, term = GRADE_TERM[key]
        bank = BANKS[key]
        umap = UNIT_MAP[key]
        groups = {}
        for w, cn, cat in bank:
            no = WORD_UNIT.get(w) if key == "4s" else None
            if no is None:
                no = umap.get(cat)
            if no is None:
                continue
            groups.setdefault(no, []).append((w, cn, cat))
        # 小于 4 词的组题池不足,并入本册最大词组(沿用其真实章节号)
        while len(groups) > 1:
            smallest = min(groups, key=lambda k: len(groups[k]))
            if len(groups[smallest]) >= 4:
                break
            biggest = max(groups, key=lambda k: len(groups[k]))
            if biggest == smallest:
                break
            groups[biggest] += groups.pop(smallest)
        host = GRAMMAR_HOST[key]
        gmaker = grammar_mix(key)
        specs = []
        order = sorted(groups)
        for no in order:
            g = groups[no]
            cat = g[0][2]
            pool = build_vocab_items(g, used_words)
            sp = spelling_maker(g)
            pool += [sp(rng) for _ in range(len(g))]
            if no == host:
                pool += [gmaker(rng) for _ in range(12)]
            specs.append(spec(cat, f"{cat}·词汇与拼写", f"Unit {no} 主题词汇、拼写与语法练习。",
                              "看词选义,看义选词,补全拼写。", gm.cycler(pool), 2))
        units = build_supp(key, specs, rng, seen, "kb-ge")
        for u, no in zip(units, order):
            u["subject"] = "英语"          # build_supp 默认数学,这里覆写
            u["source"] = SOURCE
            u["chapter"] = chapter_label("英语", grade, term, no)
        path = Know / f"gen-en2-{key}.json"
        path.write_text(json.dumps(units, ensure_ascii=False, indent=1), encoding="utf-8")
        n = sum(len(u["practice"]) + len(u.get("fill") or []) for u in units)
        print(f"{key}: {len(units)} units / {n} questions")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""教材真实章节表:各册按顺序的章/单元名,供题库生成器命名与排序使用。

来源:人教版数学/统编版语文/湘少版英语(三年级起点)教材目录页提取。
"""

# 人教版数学(六三制)
MATH_TOC = {
    ("四年级", "上册"): ["大数的认识", "公顷和平方千米", "角的度量", "三位数乘两位数",
                      "平行四边形和梯形", "除数是两位数的除法", "条形统计图", "数学广角——优化"],
    ("四年级", "下册"): ["四则运算", "观察物体（二）", "运算定律", "小数的意义和性质",
                      "三角形", "小数的加法和减法", "图形的运动（二）", "平均数与条形统计图",
                      "数学广角——鸡兔同笼"],
    ("五年级", "上册"): ["小数乘法", "位置", "小数除法", "可能性", "简易方程",
                      "多边形的面积", "数学广角——植树问题"],
    ("五年级", "下册"): ["观察物体（三）", "因数和倍数", "长方体和正方体",
                      "分数的意义和性质", "图形的运动（三）", "分数的加法和减法",
                      "折线统计图", "数学广角——找次品"],
    ("六年级", "上册"): ["分数乘法", "位置与方向（二）", "分数除法", "比", "圆",
                      "百分数（一）", "扇形统计图", "数学广角——数与形"],
    ("六年级", "下册"): ["负数", "百分数（二）", "圆柱与圆锥", "比例", "整理与复习"],
}

# 统编版语文(每册单元数;关卡名用"第N单元")
CN_UNITS = {
    ("四年级", "上册"): 8, ("四年级", "下册"): 8,
    ("五年级", "上册"): 8, ("五年级", "下册"): 8,
    ("六年级", "上册"): 8, ("六年级", "下册"): 6,
}

# 湘少版英语(三年级起点)
EN_TOC = {
    ("四年级", "上册"): ["Nice to meet you!", "It's a circle.", "Look at this elephant.",
                      "These are flowers.", "I like noodles.", "Turn right!",
                      "Whose is this?", "She wears a white and black sweater.",
                      "It's one hundred."],
    ("四年级", "下册"): ["It's on your head!", "Spring is warm.", "What can you see?",
                      "Can you write in English?", "Peter is writing.",
                      "What's Anne doing?", "Today is Saturday.", "I come from China.",
                      "How much is it?", "He has two feet.", "Do you have a ticket?",
                      "Do you have any money?"],
    ("五年级", "上册"): ["What does she look like?", "I'd like a hamburger",
                      "Do you want some rice?", "Can I use your pencil, please?",
                      "Can I have a pet?", "Which one do you want?",
                      "What time do you get up?", "Lingling helps her parents",
                      "What's your hobby?"],
    ("五年级", "下册"): ["We're going to read stories", "We're going to do some research",
                      "Let's make a kite", "Don't talk here", "When's your birthday?",
                      "I'll make a beautiful card", "There's a post office near my school",
                      "Can you show me the way to the Xinhua Hotel?",
                      "He's kind to children"],
    ("六年级", "上册"): ["What did you do during the holidays?", "Katie always gets up early",
                      "I like my computer", "The Mid-Autumn Festival is coming",
                      "It will be sunny and cool tomorrow",
                      "I will bring a big bottle of orange juice", "What can I do?",
                      "We shouldn't waste water", "This bird is bigger than the first one"],
    ("六年级", "下册"): ["A family outing", "Some stories are more interesting",
                      "We should learn to take care of ourselves",
                      "Planting trees is good for us", "Our Earth looks like this in space",
                      "Anne wanted to dance", "I'm not afraid!",
                      "International Children's Day",
                      "Look at these beautiful places in the world"],
}


def chapter_label(subject: str, grade: str, term: str, unit_no: int) -> str:
    """按学科返回真实章节名;unit_no 从 1 开始,越界时回退到编号形式。"""
    key = (grade, term)
    if subject == "数学":
        toc = MATH_TOC.get(key, [])
        name = toc[unit_no - 1] if 0 < unit_no <= len(toc) else ""
        return f"第{unit_no}单元·{name}" if name else f"第{unit_no}单元"
    if subject == "语文":
        return f"第{unit_no}单元"
    if subject == "英语":
        toc = EN_TOC.get(key, [])
        name = toc[unit_no - 1] if 0 < unit_no <= len(toc) else ""
        return f"Unit {unit_no}·{name}" if name else f"Unit {unit_no}"
    return f"第{unit_no}单元"


def chapter_sort_key(unit: dict):
    """单元按章节号排序的键:解析 chapter/unit 字段里的 第N单元 或 Unit N。"""
    import re
    text = unit.get("chapter") or unit.get("unit") or ""
    m = re.search(r"(?:第(\d+)单元|Unit\s*(\d+))", text)
    if m:
        return int(m.group(1) or m.group(2))
    return 999

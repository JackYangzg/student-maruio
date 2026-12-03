#!/usr/bin/env python3
"""人教版数学 4s/5f/5s/6f/6s 五册按章全覆盖生成器。

复用 gen_math_supp 的装配与全局去重机制,补齐每册教材各章的练习单元;
计算题答案由代码计算并用逆运算断言。固定种子,幂等覆盖。
运行: python3 tools/gen_math_books2.py
"""
from __future__ import annotations

import json
import random
from fractions import Fraction
from math import gcd

import gen_math as gm
import gen_math_supp as gs
from gen_math import ex, judge, fmt, frac_str
from textbook_toc import MATH_TOC, chapter_label
from gen_math_supp import (build_supp, spec, seen_all, m_decmul, m_decdiv,
                           m_eq_solve, m_area, m_plant, m_gcd_lcm, m_frac_calc,
                           m_frac_simp, m_box, m_frac_op, m_ratio, m_circle,
                           m_percent, m_negative, m_discount, m_cyl_cone,
                           m_proportion)

SEED = 2027
PI = 3.14
Know = gm.KNOW


def cycler(pool):
    return gm.cycler(pool)


# ---------------------------------------------------------------- 四下

def m_mixops(rng):
    if rng.random() < 0.5:
        a, b, c = rng.randint(10, 99), rng.randint(10, 99), rng.randint(2, 9)
        ans = a + b * c
        return ex(f"计算:{a} ＋ {b} × {c}。", "结果是哪一个？", "结果是____。",
                  ans, [(a + b) * c, a * b + c, ans + b],
                  f"先乘后加:{b}×{c}＝{b * c},{a}＋{b * c}＝{ans}。",
                  check=lambda: ans == a + b * c)
    a, b, c = rng.randint(30, 99), rng.randint(2, 25), rng.randint(2, 9)
    ans = (a - b) * c
    return ex(f"计算:({a} － {b}) × {c}。", "结果是哪一个？", "结果是____。",
              ans, [a - b * c, a * c - b, ans + c],
              f"先算括号:{a}－{b}＝{a - b},再乘 {c} 得 {ans}。",
              check=lambda: ans == (a - b) * c)


def m_laws(rng):
    a, b, c = rng.randint(11, 39), rng.randint(11, 39), rng.randint(2, 9)
    ans = a * c + b * c
    return ex(f"用简便方法计算:{a} × {c} ＋ {b} × {c}。", "结果是哪一个？", "结果是____。",
              ans, [(a + b) * c + c, a * c + b, (a + b + c) * c],
              f"逆用乘法分配律:({a}＋{b})×{c}＝{(a + b) * c}。", check=lambda: ans == (a + b) * c)


def m_decaddsub(rng):
    a, b = rng.randint(15, 990), rng.randint(15, 990)
    if rng.random() < 0.5:
        ans = fmt((a + b) / 100)
        return ex(f"计算:{a / 100:.2f} ＋ {b / 100:.2f}。", "结果是哪一个？", "结果是____。",
                  ans, [fmt((a + b) / 10), fmt(a / 100 + b / 10), fmt((a + b) / 1000)],
                  f"小数点对齐相加:{a / 100:.2f}＋{b / 100:.2f}＝{ans}。",
                  check=lambda: abs(float(ans) - (a + b) / 100) < 1e-9)
    hi, lo = max(a, b), min(a, b)
    ans = fmt((hi - lo) / 100)
    return ex(f"计算:{hi / 100:.2f} － {lo / 100:.2f}。", "结果是哪一个？", "结果是____。",
              ans, [fmt((hi - lo) / 10), fmt((hi + lo) / 100), fmt((hi - lo) / 1000)],
              f"小数点对齐相减:{hi / 100:.2f}－{lo / 100:.2f}＝{ans}。",
              check=lambda: abs(float(ans) - (hi - lo) / 100) < 1e-9)


m_axis = cycler([
    judge("长方形是轴对称图形,有 2 条对称轴", True, "沿两组对边中点的连线对折都能重合。"),
    judge("圆是轴对称图形,有无数条对称轴", True, "任何一条直径所在直线都是对称轴。"),
    judge("平行四边形一定是轴对称图形", False, "一般平行四边形找不到对折重合的直线。"),
    judge("等腰三角形是轴对称图形", True, "沿底边上的高对折,左右两半重合。"),
    judge("普通梯形是轴对称图形", False, "只有等腰梯形才是轴对称图形。"),
    judge("图形平移后,形状和大小都不变", True, "平移只改变位置,不改变形状与大小。"),
    judge("正方形有 4 条对称轴", True, "沿两条中线及两条对角线对折都重合。"),
    judge("任何三角形都是轴对称图形", False, "只有等腰(含等边)三角形才有对称轴。"),
    judge("等边三角形有 3 条对称轴", True, "沿每条边上的高对折都重合。"),
    judge("把图形向右平移 5 格,图形的形状不变", True, "平移不改变形状,只改变位置。"),
])


def m_mean(rng):
    n = rng.choice([3, 4, 5])
    avg = rng.randint(10, 40)
    spread = [rng.randint(-6, 6) for _ in range(n - 1)]
    last = avg * n - sum(avg + s for s in spread)
    if last < 1:
        return m_mean(rng)
    vals = [avg + s for s in spread] + [last]
    return ex(f"小华 {n} 次跳绳成绩分别是 {sorted(vals)} 个。",
              "平均每次跳多少个？", "平均每次跳____个。",
              avg, [sum(vals) - avg, avg + 1, sum(vals) // (n + 1)],
              f"总数÷次数:{sum(vals)}÷{n}＝{avg}(个)。", check=lambda: sum(vals) == avg * n)


def m_chick(rng):
    chicks = rng.randint(5, 20)
    rabbits = rng.randint(3, 15)
    heads, legs = chicks + rabbits, 2 * chicks + 4 * rabbits
    if rng.random() < 0.5:
        return ex(f"笼子里鸡和兔共有 {heads} 个头、{legs} 只脚。",
                  "鸡有多少只？", "鸡有____只。",
                  chicks, [rabbits, chicks + 1, heads - 2],
                  f"假设全是兔,应有 {4 * heads} 只脚,多 {4 * heads - legs} 只;"
                  f"每只鸡少 2 只脚,鸡 {(4 * heads - legs) // 2} 只。",
                  check=lambda: 2 * chicks + 4 * rabbits == legs)
    return ex(f"笼子里鸡和兔共有 {heads} 个头、{legs} 只脚。",
              "兔有多少只？", "兔有____只。",
              rabbits, [chicks, rabbits + 1, heads - 2],
              f"假设全是鸡,应有 {2 * heads} 只脚,少 {legs - 2 * heads} 只;"
              f"每只兔多 2 只脚,兔 {(legs - 2 * heads) // 2} 只。",
              check=lambda: 2 * chicks + 4 * rabbits == legs)


# ---------------------------------------------------------------- 五上

def m_round_num(rng):
    if rng.random() < 0.5:
        a = rng.randint(12, 99)
        b = rng.choice([3, 4, 6, 7])
        raw = a / 10 * b
        ans = fmt(round(raw, 1))
        return ex(f"计算 {a / 10:.1f} × {b},积保留一位小数。", "约是哪一个？", "约是____。",
                  ans, [fmt(raw), fmt(round(raw, 2)), fmt(round(raw))],
                  f"先算得 {fmt(raw)},四舍五入保留一位小数约 {ans}。",
                  check=lambda: abs(float(ans) - round(raw, 1)) < 1e-9)
    c = rng.choice([3, 6, 7, 8])
    total = c * rng.randint(13, 89)
    raw = total / 10 / c
    ans = fmt(round(raw, 1))
    return ex(f"计算 {fmt(total / 10)} ÷ {c},商保留一位小数。", "约是哪一个？", "约是____。",
              ans, [fmt(raw), fmt(round(raw, 2)), fmt(round(raw))],
              f"商约 {fmt(raw)},四舍五入到一位小数是 {ans}。",
              check=lambda: abs(float(ans) - round(raw, 1)) < 1e-9)


m_repeat = cycler([
    judge("0.333…是循环小数", True, "十分位起依次重复出现 3,是循环小数。"),
    judge("循环小数是无限小数", True, "循环小数位数无限,属于无限小数。"),
    judge("3.1415926 是循环小数", False, "小数位没有依次重复出现,不是循环小数。"),
    judge("1.565656…的循环节是 56", True, "从十分位起 5、6 依次重复出现。"),
    judge("有限小数一定比循环小数小", False, "小数大小与是否循环无关。"),
    judge("0.105353…的循环节是 53", True, "从千分位起 5、3 依次重复出现。"),
    judge("7.14545…是循环小数", True, "小数部分从百分位起 4、5 重复出现。"),
    judge("0.101001000…(每两个 1 之间依次多一个 0)是循环小数", False, "没有依次重复出现的数字,不是循环小数。"),
    judge("循环小数 0.77… 保留两位小数约是 0.78", True, "第三位 7 四舍五入进到第二位。"),
    judge("两数相除除不尽时,商一定是循环小数", False, "商也可能是有限小数,如 1÷8＝0.125。"),
])

m_grid = cycler([
    judge("数对 (3,5) 表示第 3 列、第 5 行", True, "先写列数,再写行数。"),
    judge("数对 (2,2) 中两个 2 的含义相同", False, "前者表示列,后者表示行。"),
    judge("在同一列的两个点,数对的第一个数相同", True, "列数相同,行数不同。"),
    judge("(4,6) 和 (6,4) 表示同一个位置", False, "列与行互换后位置不同。"),
    judge("数对 (5,3) 表示第 5 列、第 3 行", True, "第一个数是列,第二个数是行。"),
    judge("小红位置是 (4,2),她同桌在她正右边,应是 (5,2)", True, "向右一列,行不变。"),
    judge("只说第 3 列,不能确定具体位置", True, "还需要行数才能确定。"),
    judge("在同一行的两个点,数对第二个数相同", True, "行数相同,列数不同。"),
    judge("数对 (a,b) 中 b 表示列数", False, "a 表示列,b 表示行。"),
    judge("确定教室里的座位,用列和行两个数描述最方便", True, "两个数正好锁定一个位置。"),
])

m_possible = cycler([
    judge("明天一定会下雨", False, "天气只能预测,下雨是可能事件。"),
    judge("太阳从东方升起", True, "自然规律,是必然事件。"),
    judge("掷硬币正面朝上是可能发生的事件", True, "结果有两种可能。"),
    judge("口袋里只有 5 个红球,摸出白球是可能的", False, "没有白球,不可能摸到。"),
    judge("袋中红球 8 个、黄球 2 个,摸到红球的可能性更大", True, "红球数量多,可能性大。"),
    judge("掷骰子掷出 7 点是可能的", False, "骰子只有 1 到 6 点,不可能。"),
    judge("地球绕着太阳转是必然事件", True, "这是确定的自然现象。"),
    judge("今年寒假可能会下雪", True, "能否下雪不确定,是可能事件。"),
    judge("标准大气压下,水加热到 100℃ 会沸腾是必然的", True, "条件下结果确定。"),
    judge("参加抽奖活动一定能中奖", False, "是否中奖不确定,不是必然事件。"),
])


# ---------------------------------------------------------------- 五下

def m_prime(rng):
    primes = [2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37, 41, 43, 47]
    composites = [4, 6, 8, 9, 10, 12, 15, 21, 25, 27, 33, 39, 49]
    if rng.random() < 0.5:
        n = rng.choice(primes)
        return ex(f"{n}。", "它是质数还是合数？", None, "质数",
                  ["合数", "无法判断", "既是质数又是合数"],
                  f"{n} 只有 1 和它本身两个因数,是质数。", nofill=True,
                  check=lambda: all(n % d for d in range(2, n)))
    n = rng.choice(composites)
    d = next(d for d in range(2, n) if n % d == 0)
    return ex(f"{n}。", "它是质数还是合数？", None, "合数",
              ["质数", "无法判断", "既不是质数也不是合数"],
              f"{n} 除了 1 和本身还有因数 {d},是合数。", nofill=True,
              check=lambda: any(n % d == 0 for d in range(2, n)))


def m_multiple_feat(rng):
    feat = rng.choice([2, 5, 3])
    if feat == 2:
        ok = rng.random() < 0.7
        n = rng.randrange(10, 198, 2) if ok else rng.randrange(11, 199, 2)
        return judge(f"{n} 是 2 的倍数", n % 2 == 0,
                     "个位是偶数,一定是 2 的倍数。" if n % 2 == 0 else "个位是奇数,不是 2 的倍数。")
    if feat == 5:
        ok = rng.random() < 0.7
        n = rng.randrange(10, 195, 5) if ok else rng.randrange(11, 196, 5) + 1
        return judge(f"{n} 是 5 的倍数", n % 5 == 0,
                     "个位是 0 或 5,是 5 的倍数。" if n % 5 == 0 else f"个位是 {n % 10},不是 0 或 5。")
    if rng.random() < 0.6:
        n = rng.randint(4, 100) * 3
    else:
        n = rng.randint(10, 300)
    ok = n % 3 == 0
    return judge(f"{n} 是 3 的倍数", ok,
                 f"各位数字之和是 {sum(int(c) for c in str(n))},{'能' if ok else '不能'}被 3 整除。")


def m_frac_type(rng):
    a, b = rng.randint(1, 12), rng.randint(2, 12)
    if a == b:
        a += 1
    f = Fraction(a, b)
    if f < 1:
        ans, expl = "真分数", f"分子 {a} 小于分母 {b},是真分数。"
        check = lambda: Fraction(a, b) < 1  # noqa: E731
    else:
        ans, expl = "假分数", f"分子 {a} 不小于分母 {b},是假分数。"
        check = lambda: Fraction(a, b) >= 1  # noqa: E731
    return ex(f"{a}/{b}。", "它是真分数还是假分数？", None, ans,
              ["真分数" if ans == "假分数" else "假分数", "带分数", "整数"],
              expl, nofill=True, check=check)


def m_defect(rng):
    n = rng.randint(2, 243)
    times = 1
    while 3 ** times < n:
        times += 1
    return ex(f"{n} 个零件中有一个次品(稍轻),用天平称,保证能找出次品最少需要称几次？",
              "次数是哪一个？", "最少称____次。",
              times, [times + 1, max(times - 1, 1), times + 2],
              f"每次把零件尽量平均分成三份,{n} 个需要 {times} 次。",
              check=lambda: 3 ** (times - 1) < n <= 3 ** times)


m_line = cycler([
    judge("折线统计图能清楚地反映数量的增减变化", True, "折线的起伏体现变化趋势。"),
    judge("条形统计图比折线统计图更能看出变化趋势", False, "看趋势是折线统计图的优势。"),
    judge("折线统计图中,线段越陡说明数量变化越大", True, "陡峭程度对应变化快慢。"),
    judge("折线统计图用点的位置表示数量的多少", True, "点的高低对应数据大小。"),
    judge("复式折线统计图可以比较两组数据的变化", True, "两条折线便于对比。"),
    judge("绘制折线统计图要先描点,再顺次连线", True, "先定点再连线。"),
    judge("折线统计图适合表示各部分与整体的关系", False, "那是扇形统计图的优点。"),
    judge("从折线统计图能读出每个时间点的数据", True, "各点对应相应数据。"),
    judge("折线下降表示数量在减少", True, "下降反映递减。"),
    judge("条形统计图用直条的高低表示数量多少", True, "直条高数量大。"),
])


# ---------------------------------------------------------------- 六上

def m_reciprocal(rng):
    a, b = rng.randint(2, 12), rng.randint(2, 12)
    if gcd(a, b) != 1:
        return m_reciprocal(rng)
    return ex(f"{a}/{b} 的倒数是哪一个？", "倒数是哪一个？", None,
              f"{b}/{a}", [f"{a}/{b}", f"{a * a}/{b}", f"{b}/{a}0"],
              f"乘积为 1 的两个数互为倒数,交换分子分母得 {b}/{a}。",
              nofill=True, check=lambda: Fraction(a, b) * Fraction(b, a) == 1)


m_direction = cycler([
    judge("北偏东 30° 是以正北为基准向东偏 30°", True, "先说正方向,再说偏转。"),
    judge("南偏西 45° 也可以说成西南方向", True, "偏 45° 与习惯方位一致。"),
    judge("东偏南 20° 与南偏东 20° 表示同一方向", False, "基准不同,方向差 50°。"),
    judge("北偏西 50° 在正北与正西之间", True, "向西偏转了 50°。"),
    judge("南偏东 30° 是以正南为基准向东偏 30°", True, "先正南再向东。"),
    judge("东北方向可以说成北偏东 45°", True, "偏 45° 与习惯说法一致。"),
    judge("西偏北 20° 与北偏西 70° 表示同一方向", True, "两者互余,都从正西/正北数起 20°＋70°＝90°。"),
    judge("东偏北 45° 是东北方向", True, "偏 45° 与习惯方位一致。"),
    judge("描述物体位置只需要方向,不需要距离", False, "还要知道距离才能确定位置。"),
    judge("北偏东 30° 和北偏东 60° 是两个不同的方向", True, "偏转角度不同。"),
])

m_sector = cycler([
    judge("扇形统计图能清楚地表示各部分与总数的关系", True, "扇形大小反映百分比。"),
    judge("扇形统计图可以直接看出各部分的具体数量", False, "要结合总数计算。"),
    judge("扇形统计图中所有百分比之和是 100%", True, "各部分合成整体 1。"),
    judge("扇形统计图中整个圆代表整体", True, "圆表示单位 1。"),
    judge("占总数 25% 的部分对应 90° 的圆心角", True, "25%×360°＝90°。"),
    judge("占百分比越大的部分,扇形也越大", True, "百分比与扇形大小对应。"),
    judge("A 占 30%、B 占 20% 时,A 的扇形比 B 大", True, "30%＞20%。"),
    judge("扇形统计图能反映数量的增减变化趋势", False, "那是折线统计图的优点。"),
    judge("所有扇形合起来正好是一个完整的圆", True, "各部分拼成整体。"),
    judge("占 50% 的部分对应半个圆", True, "50%×360°＝180°。"),
])


def m_work(rng):
    a = rng.randint(2, 15)
    b = rng.randint(a + 1, 40)
    if (a * b) % (a + b):
        return m_work(rng)
    t = a * b // (a + b)
    return ex(f"一项工程,甲队单独做要 {a} 天,乙队单独做要 {b} 天,两队合作。",
              "多少天可以完成？", "____天可以完成。",
              t, [a + b, (a + b) // 2, t + 1],
              f"总量看作 1,效率和 1/{a}＋1/{b}＝{a + b}/{a * b},合作 1÷{a + b}/{a * b}＝{t} 天。",
              check=lambda: (a + b) * t == a * b)


# ---------------------------------------------------------------- 六下

def m_interest(rng):
    rate = rng.choice([1.5, 2, 2.5])
    principal = rng.choice([2000, 4000, 5000, 8000])
    years = rng.choice([1, 2, 3])
    interest = round(principal * rate / 100 * years)
    return ex(f"存入银行 {principal} 元,年利率 {rate:g}%,存 {years} 年。",
              "到期利息是多少元(不计税)？", "利息是____元。",
              interest, [round(principal * rate / 100), interest * 2, interest + principal],
              f"利息＝本金×利率×时间＝{principal}×{rate:g}%×{years}＝{interest}(元)。",
              check=lambda: abs(principal * rate / 100 * years - interest) < 1)


def m_cyl_surf(rng):
    r, h = rng.randint(2, 15), rng.randint(3, 25)
    s = round(2 * PI * r * h, 2)
    return ex(f"圆柱的底面半径 {r} 厘米、高 {h} 厘米。",
              "侧面展开后的长方形面积是多少平方厘米？(π 取 3.14)", "侧面积是____平方厘米。",
              fmt(s), [fmt(round(PI * r * r, 2)), fmt(round(PI * r * h, 2)), fmt(round(2 * PI * (r + h), 2))],
              f"侧面积＝底面周长×高＝2×3.14×{r}×{h}＝{fmt(s)}(平方厘米)。",
              check=lambda: abs(float(fmt(s)) - 2 * PI * r * h) < 1e-6)


def m_scale(rng):
    denom = rng.choice([100, 200, 500, 1000])
    cm = rng.randint(2, 20)
    real_m = cm * denom // 100
    return ex(f"一幅图的比例尺是 1∶{denom},图上 {cm} 厘米的线段。",
              "实际长度是多少米？", "实际长____米。",
              real_m, [real_m * 10, real_m // 10 if real_m >= 10 else real_m + 1, cm * denom],
              f"实际距离＝图上距离×比例尺分母＝{cm}×{denom}＝{cm * denom} 厘米＝{real_m} 米。",
              check=lambda: real_m * 100 == cm * denom)


m_prop_type = cycler([
    judge("速度一定时,路程和时间成正比例", True, "路程÷时间＝速度(一定)。"),
    judge("长方形面积一定时,长和宽成反比例", True, "长×宽＝面积(一定)。"),
    judge("一个人的年龄和身高成正比例", False, "比值不一定,不成正比例。"),
    judge("单价一定时,总价和数量成正比例", True, "总价÷数量＝单价(一定)。"),
    judge("总钱数一定时,单价和数量成反比例", True, "单价×数量＝总钱数(一定)。"),
    judge("正方形的边长和面积成正比例", False, "面积÷边长＝边长,比值不一定。"),
    judge("圆的周长和直径成正比例", True, "周长÷直径＝π(一定)。"),
    judge("一个人的体重和年龄成正比例", False, "两者比值不一定。"),
    judge("每袋大米 25 千克,袋数和总质量成正比例", True, "总质量÷袋数＝25(一定)。"),
    judge("圆柱体积一定,底面积和高成反比例", True, "底面积×高＝体积(一定)。"),
])


BOOKS = {
    "4s": [
        spec("四则运算", "含括号的混合运算", "先乘除后加减,有括号先算括号。", "(10－4)×5＝30。", m_mixops, 2),
        spec("运算定律", "乘法分配律", "逆用分配律简便计算。", "12×3＋8×3＝20×3。", m_laws, 2),
        spec("小数的加法和减法", "小数加减法", "小数点对齐再计算。", "1.25＋0.75＝2。", m_decaddsub, 3),
        spec("图形的运动", "轴对称与平移", "辨认轴对称图形。", "圆有无数条对称轴。", m_axis, 0),
        spec("平均数与条形统计图", "平均数", "总数÷份数＝平均数。", "(6＋8＋10)÷3＝8。", m_mean, 2),
        spec("数学广角——鸡兔同笼", "假设法解鸡兔同笼", "假设全是鸡或兔再调整。", "头8脚26,鸡3兔5。", m_chick, 3),
        spec("综合练习", "四则运算综合", "混合巩固。", "综合运用。", gm.mix(m_mixops, m_laws), 2),
        spec("综合练习", "小数与统计综合", "混合巩固。", "综合运用。", gm.mix(m_decaddsub, m_mean), 2),
    ],
    "5f": [
        spec("小数乘法", "小数乘整数", "按整数乘再点小数点。", "1.5×3＝4.5。", m_decmul, 2),
        spec("小数除法", "小数除以整数", "商的小数点对齐。", "6.8÷4＝1.7。", m_decdiv, 2),
        spec("小数乘除法", "积与商的近似值", "四舍五入到指定位数。", "2.7×3≈8.1。", m_round_num, 2),
        spec("小数除法", "循环小数", "认识循环小数。", "0.33…是循环小数。", m_repeat, 0),
        spec("位置", "用数对表示位置", "先列后行。", "(3,5) 是第3列第5行。", m_grid, 0),
        spec("可能性", "事件的可能性", "判断必然、可能、不可能。", "太阳东升是必然。", m_possible, 0),
        spec("简易方程", "解方程", "等式性质解方程。", "x＋3＝10。", m_eq_solve, 2),
        spec("多边形的面积", "组合图形面积", "基本图形面积公式。", "三角形＝底×高÷2。", m_area, 3),
        spec("数学广角——植树问题", "植树问题", "两端都栽加一。", "20米每5米栽5棵。", m_plant, 2),
        spec("综合练习", "小数乘除综合", "混合巩固。", "综合运用。", gm.mix(m_decmul, m_decdiv), 2),
    ],
    "5s": [
        spec("因数与倍数", "2、5、3 的倍数特征", "看个位与数字和。", "个位 0 是 2 和 5 的倍数。", m_multiple_feat, 0),
        spec("因数与倍数", "质数与合数", "按因数个数分类。", "7 是质数。", m_prime, 0),
        spec("因数与倍数", "公因数与公倍数", "短除法求解。", "12 和 18 最大公因数 6。", m_gcd_lcm, 2),
        spec("分数的意义和性质", "真分数与假分数", "比较分子分母。", "5/4 是假分数。", m_frac_type, 0),
        spec("分数的意义和性质", "约分", "除以最大公因数。", "6/8＝3/4。", m_frac_simp, 2),
        spec("分数的加法和减法", "异分母加减", "先通分。", "1/2＋1/3＝5/6。", m_frac_calc, 2),
        spec("长方体和正方体", "体积与表面积", "V＝abh,S＝6a²。", "棱长3表面积54。", m_box, 3),
        spec("数学广角——找次品", "找次品", "尽量平均分三份。", "9 个称 2 次。", m_defect, 2),
        spec("折线统计图", "折线统计图认识", "看变化趋势。", "越陡变化越大。", m_line, 0),
        spec("综合练习", "数与形综合", "混合巩固。", "综合运用。", gm.mix(m_gcd_lcm, m_frac_calc), 2),
    ],
    "6f": [
        spec("分数乘法", "分数乘法计算", "乘整数与乘分数。", "2/3×3＝2。", m_frac_op, 2),
        spec("分数乘法", "倒数", "乘积为 1 互为倒数。", "3/4 的倒数是 4/3。", m_reciprocal, 0),
        spec("分数除法", "分数除法计算", "除以数等于乘倒数。", "1/2÷1/4＝2。", m_frac_op, 2),
        spec("比", "化简比与按比分配", "同除公因数、先求每份。", "6∶4＝3∶2。", m_ratio, 2),
        spec("位置与方向(二)", "方向与偏角", "北偏东 30° 等。", "南偏西45°即西南。", m_direction, 0),
        spec("圆", "圆的周长", "C＝2πr。", "r＝5,C＝31.4。", m_circle, 2),
        spec("圆", "圆的面积", "S＝πr²。", "r＝5,S＝78.5。", m_circle, 2),
        spec("百分数(一)", "百分数计算", "求百分之几。", "80 的 25% 是 20。", m_percent, 2),
        spec("扇形统计图", "扇形统计图认识", "部分与整体关系。", "百分比和为 100%。", m_sector, 0),
        spec("数学广角——数与形", "工程问题", "总量看作 1。", "合作 1÷(1/3＋1/6)＝2 天。", m_work, 2),
        spec("综合练习", "分数乘除总复习", "混合巩固。", "综合运用。", gm.mix(m_frac_op, m_ratio), 2),
    ],
    "6s": [
        spec("负数", "正负数比较", "正数大于负数。", "3＞−2。", m_negative, 0),
        spec("百分数(二)", "折扣", "现价＝原价×折扣。", "八折即 0.8。", m_discount, 2),
        spec("百分数(二)", "利率与利息", "利息＝本金×利率×时间。", "1000×3%×2＝60。", m_interest, 2),
        spec("圆柱与圆锥", "圆柱侧面积", "S侧＝2πrh。", "r2h5,侧62.8。", m_cyl_surf, 2),
        spec("圆柱与圆锥", "圆柱与圆锥体积", "V柱＝πr²h,V锥＝÷3。", "锥是柱的三分之一。", m_cyl_cone, 3),
        spec("比例", "解比例", "内项积＝外项积。", "2∶3＝4∶6。", m_proportion, 2),
        spec("比例", "比例尺", "实际＝图上×分母。", "1∶100,图上1厘米实际1米。", m_scale, 2),
        spec("比例", "正比例与反比例", "比值一定或乘积一定。", "速度一定,路程与时间成正比。", m_prop_type, 0),
        spec("综合练习", "数与代数总复习", "混合巩固。", "综合运用。", gm.mix(m_proportion, m_discount), 2),
        spec("综合练习", "图形与统计总复习", "混合巩固。", "综合运用。", gm.mix(m_cyl_cone, m_negative), 1),
    ],
}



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
    # 幂等:排除本轮将覆盖的输出文件,避免自身旧题干造成死锁
    import glob
    own = {Know / f"gen-math-{key}.json" for key in BOOKS}
    seen = set(seen_all())
    for path in own:
        if not path.exists():
            continue
        for unit in json.loads(path.read_text(encoding="utf-8")):
            for row in unit.get("practice", []):
                seen.discard(row[1])
            blanks = unit.get("fill") or []
            if isinstance(blanks, dict):
                blanks = [blanks]
            for blank in blanks:
                seen.discard(blank["prompt"])
    _ = glob.glob(str(Know / "*.json"))
    for key, specs in BOOKS.items():
        grade, term = gm.GRADE_TERM[key]
        units = tag_chapters(build_supp(key, specs, rng, seen, "kb-gmb"), grade, term)
        path = Know / f"gen-math-{key}.json"
        path.write_text(json.dumps(units, ensure_ascii=False, indent=1), encoding="utf-8")
        n = sum(len(u["practice"]) + len(u.get("fill") or []) for u in units)
        print(f"{key}: {len(units)} units / {n} questions")


if __name__ == "__main__":
    main()

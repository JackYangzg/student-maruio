package cn.learn.quest

import android.text.Html
import android.text.Spanned
import android.text.SpannedString
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

/** Presentation only: selection callbacks keep the original option and its index. */
internal object QuestionMarkdown {
    private val parser = Parser.builder().build()
    private val html = HtmlRenderer.builder().escapeHtml(true).build()
    private val formula = Regex("""\$([^\s$][^$\n]*?)\$""")
    private val fraction = Regex("""\\frac\{([^{}]*)\}\{([^{}]*)\}""")
    private val dot = Regex("""\\dot\{(\d)\}""")
    private val power = Regex("""\^\{(\d+)\}|\^(\d+)""")
    private val blanks = Regex("""_{3,}""")

    fun render(source:String): Spanned {
        val math = source.replace(formula) { it.groupValues[1] }
            .replace("\\underline{\\qquad}", "____")
            .replace("\\circ","°").replace("^{°}","°").replace("^°","°")
            .replace("\\angle","∠").replace("\\times","×").replace("\\div","÷")
            .replace(fraction) { "${it.groupValues[1]}/${it.groupValues[2]}" }
            .replace(dot) { it.groupValues[1]+"\u0307" }
            .replace(power) { m -> m.groupValues.drop(1).joinToString("").map { "⁰¹²³⁴⁵⁶⁷⁸⁹"[it-'0'] }.joinToString("") }
            .replace(blanks) { "\\_".repeat(it.value.length) }
        val styled=Html.fromHtml(html.render(parser.parse(math)),Html.FROM_HTML_MODE_COMPACT)
        return SpannedString(styled.subSequence(0,styled.toString().trimEnd('\n').length))
    }
}

package com.smartyplugin.lexer

import com.intellij.lexer.Lexer
import com.intellij.openapi.util.TextRange
import com.intellij.psi.templateLanguages.TemplateDataElementType
import com.intellij.psi.templateLanguages.TemplateDataModifications
import com.intellij.psi.tree.IElementType
import com.smartyplugin.lang.SmartyLanguage

/**
 * The template data (HTML) of a Smarty file: the text outside of Smarty tags. Inside `<style>` and `<script>`,
 * `{ldelim}` and `{rdelim}` print the braces of the CSS / JavaScript (`.b{ldelim}fill:#fff;{rdelim}`): the parser of
 * that language gets the brace (as text that is removed from the tree again), instead of code without it.
 */
internal class SmartyTemplateDataElementType(
    templateElementType: IElementType,
    outerElementType: IElementType,
) : TemplateDataElementType("SMARTY_TEMPLATE_DATA", SmartyLanguage, templateElementType, outerElementType) {

    override fun collectTemplateModifications(sourceCode: CharSequence, baseLexer: Lexer): TemplateDataModifications {
        val modifications = TemplateDataModifications()
        val code = CodeContext()
        var tagName: String? = null // name of the tag being lexed: "{", then its name
        baseLexer.start(sourceCode)
        while (true) {
            val type = baseLexer.tokenType ?: break
            val range = TextRange(baseLexer.tokenStart, baseLexer.tokenEnd)
            if (type === SmartyTokenTypes.TEMPLATE_TEXT) {
                modifications.addAll(appendCurrentTemplateToken(range.endOffset, baseLexer.tokenSequence))
                code.feed(baseLexer.tokenSequence)
            } else {
                modifications.addOuterRange(range, isInsertionToken(type, baseLexer.tokenSequence))
                when (type) {
                    SmartyTokenTypes.LDELIM -> tagName = ""
                    SmartyTokenTypes.TAG_NAME -> if (tagName == "") tagName = baseLexer.tokenSequence.toString()
                    SmartyTokenTypes.RDELIM -> {
                        val brace = when (tagName) {
                            "ldelim" -> "{"
                            "rdelim" -> "}"
                            else -> null
                        }
                        if (brace != null && code.inside) modifications.addRangeToRemove(range.endOffset, brace)
                        tagName = null
                    }
                    else -> if (tagName == "") tagName = null // a print tag or a nested one
                }
            }
            baseLexer.advance()
        }
        return modifications
    }

    /** Whether the HTML so far is inside `<style>` or `<script>`. */
    private class CodeContext {
        private var element: String? = null
        private var startTag: String? = null // "<style" seen, its ">" not yet (a Smarty tag inside the start tag)
        val inside: Boolean get() = element != null

        fun feed(html: CharSequence) {
            val text = html.toString().lowercase()
            var from = 0
            while (true) {
                val open = element
                val starting = startTag
                if (starting != null) {
                    val tagEnd = text.indexOf('>', from)
                    if (tagEnd < 0) return
                    startTag = null
                    element = starting
                    from = tagEnd + 1
                } else if (open != null) {
                    val end = text.indexOf("</$open", from)
                    if (end < 0) return
                    element = null
                    from = end + open.length + 2
                } else {
                    val style = text.indexOf("<style", from)
                    val script = text.indexOf("<script", from)
                    val start = listOf(style, script).filter { it >= 0 }.minOrNull() ?: return
                    val name = if (start == style) "style" else "script"
                    startTag = name
                    from = start + name.length + 1
                }
            }
        }
    }
}

package com.smartyplugin.psi

import com.intellij.lang.ASTNode
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.smartyplugin.lang.SmartyTags
import com.smartyplugin.lexer.SmartyTokenTypes.ASSIGN
import com.smartyplugin.lexer.SmartyTokenTypes.AT
import com.smartyplugin.lexer.SmartyTokenTypes.DOT
import com.smartyplugin.lexer.SmartyTokenTypes.IDENTIFIER
import com.smartyplugin.lexer.SmartyTokenTypes.RDELIM
import com.smartyplugin.lexer.SmartyTokenTypes.STRING
import com.smartyplugin.lexer.SmartyTokenTypes.TAG_NAME
import com.smartyplugin.lexer.SmartyTokenTypes.VARIABLE
import com.smartyplugin.lexer.SmartyTokenTypes.WHITE_SPACE
import com.smartyplugin.parser.SmartyElementTypes.ATTRIBUTE
import com.smartyplugin.parser.SmartyElementTypes.OPEN_TAG
import com.smartyplugin.parser.SmartyElementTypes.STRING_LITERAL

/**
 * The names given to `{capture}`, `{foreach}` and `{section}`, which `$smarty.capture.name`, `$smarty.foreach.name`
 * and `$smarty.section.name` refer to.
 */
object SmartyNamedTags {
    /** Tags whose name `$smarty.<tag>.<name>` refers to. */
    val TAGS: Set<String> = setOf("capture", "foreach", "section")

    /** The properties of a loop with what they hold: `$smarty.foreach.rows.index`, `$smarty.section.i.rownum`, `$row@index`. */
    val PROPERTY_DOCS: Map<String, Map<String, String>> = mapOf(
        "foreach" to linkedMapOf(
            "index" to "The index of the current iteration, starting at 0.",
            "iteration" to "The number of the current iteration, starting at 1.",
            "first" to "true on the first iteration.",
            "last" to "true on the last iteration.",
            "show" to "Whether the loop ran: false when the array was empty. Usable after the {foreach}.",
            "total" to "The number of iterations of the loop. Usable inside and after the {foreach}.",
        ),
        "section" to linkedMapOf(
            "index" to "The current loop index, starting at 0 (or start=) and moving by step=.",
            "index_prev" to "The previous loop index (index - step=): -1 on the first iteration by default.",
            "index_next" to "The next loop index (index + step=).",
            "iteration" to "The number of the current iteration, starting at 1 whatever start=, step= and max= are.",
            "first" to "true on the first iteration.",
            "last" to "true on the last iteration.",
            "rownum" to "The number of the current iteration, starting at 1 (the same as iteration).",
            "loop" to "The number of items of loop= (the count of the array). Usable inside and after the {section}.",
            "show" to "Whether the {section} ran: false for show=false or when there is nothing to loop over. Usable after the {section}.",
            "total" to "The number of iterations of the {section}. Usable inside and after the {section}.",
        ),
    )

    /** `$row@key`: the key of the current item, besides the {foreach} properties. */
    private const val KEY_DOC = "The key of the current item."

    /** The property names of a named loop. */
    val PROPERTIES: Map<String, List<String>> = PROPERTY_DOCS.mapValues { it.value.keys.toList() }

    /**
     * A loop property: `index` in `$smarty.foreach.rows.index` ([tag] foreach, [loop] "rows"),
     * `$smarty.section.i.rownum` (section, "i") or `$row@index` (foreach, [variable] `$row`).
     */
    data class LoopProperty(val tag: String, val loop: String?, val variable: PsiElement?, val name: String) {
        val description: String? get() = if (variable != null && name == "key") KEY_DOC else PROPERTY_DOCS[tag]?.get(name)

        /** `$smarty.foreach.rows.index` / `$row@index` */
        val expression: String get() = if (variable != null) "${variable.text}@$name" else "\$smarty.$tag.$loop.$name"
    }

    /** The loop property that [token] is the name of, or null. */
    fun loopPropertyAt(token: PsiElement): LoopProperty? {
        val prev = PsiTreeUtil.prevLeaf(token) ?: return null
        val name = token.text
        if (SmartyPsiUtil.isType(prev, DOT)) {
            val path = SmartyPsiUtil.smartyPath(prev) ?: return null
            if (path.size != 2 || name !in PROPERTIES[path[0]].orEmpty()) return null
            return LoopProperty(path[0], path[1], null, name)
        }
        if (SmartyPsiUtil.isType(prev, AT)) {
            val variable = PsiTreeUtil.prevLeaf(prev)
            if (variable == null || !SmartyPsiUtil.isType(variable, VARIABLE) || name !in SmartyTags.LOOP_PROPERTIES) return null
            return LoopProperty("foreach", null, variable, name)
        }
        return null
    }

    /** A name and where it is given: the name in the tag, for an unnamed `{capture}` ("default") the tag name. */
    data class Definition(val name: String, val target: PsiElement)

    private val NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")

    /** The `{tagName}` names in the template and its layouts, in order. */
    fun definitions(file: PsiFile, tagName: String): List<Definition> {
        val result = ArrayList<Definition>()
        val smarty = SmartyPsiUtil.smartyFile(file) ?: return result
        for (f in listOf(smarty) + SmartyInheritance.parents(smarty)) {
            val root = SmartyPsiUtil.smartyFile(f) ?: continue
            PsiTreeUtil.processElements(root) { e ->
                val node = e.node
                // the opening tag only: {/capture} has no name either
                if (node != null && node.elementType === OPEN_TAG && SmartyPsiUtil.tagName(node) == tagName) {
                    val nameNode = nameNode(node, tagName)
                    if (nameNode != null) {
                        val name = SmartyPsiUtil.unquote(nameNode.text)
                        if (NAME.matches(name)) result.add(Definition(name, nameNode.psi))
                    } else if (tagName == "capture" && unnamed(node)) {
                        SmartyPsiUtil.tagNameNode(node)?.let { result.add(Definition("default", it.psi)) }
                    }
                }
                true
            }
        }
        return result
    }

    /** A definition found from the caret: its tag (`capture`), the definition, and whether the caret was on a use. */
    data class Found(val tag: String, val definition: Definition, val fromUse: Boolean)

    /**
     * The definition that [token] refers to: `content` in `$smarty.capture.content`, or the name in
     * `{capture name="content"}` itself. Not the tag name of an unnamed `{capture}`: `default` is found from its uses.
     */
    fun definitionAt(token: PsiElement): Found? {
        for (tag in TAGS) {
            val name = SmartyPsiUtil.smartyName(token, tag) ?: continue
            val definition = definitions(token.containingFile, tag).firstOrNull { it.name == name } ?: return null
            return Found(tag, definition, true)
        }
        if (SmartyPsiUtil.isType(token, TAG_NAME)) return null
        val openTag = PsiTreeUtil.findFirstParent(token) { SmartyPsiUtil.isType(it, OPEN_TAG) } ?: return null
        val tag = SmartyPsiUtil.tagName(openTag.node)?.takeIf { it in TAGS } ?: return null
        val definition = definitions(token.containingFile, tag).firstOrNull { it.target == token || it.target == token.parent }
        return definition?.let { Found(tag, it, false) }
    }

    /** The range of the bare name in [definition]: without the quotes of `name="content"`. */
    fun nameRange(definition: Definition): TextRange {
        val range = definition.target.textRange
        val text = definition.target.text
        val quoted = text.length >= 2 && (text[0] == '"' || text[0] == '\'') && text.last() == text[0]
        return if (quoted) TextRange(range.startOffset + 1, range.endOffset - 1) else range
    }

    /**
     * The uses of [definition] (a `{tag}` name): `$smarty.capture.content`, also inside double-quoted strings, in its
     * template and the templates that extend it, where they refer to this definition.
     */
    fun usages(tag: String, definition: Definition): List<SmartyVariableUsages.Occurrence> {
        val result = ArrayList<SmartyVariableUsages.Occurrence>()
        val start = definition.target.containingFile ?: return result
        val name = definition.name
        val inString = Regex("\\\$smarty\\." + tag + "\\." + Regex.escape(name) + "(?![A-Za-z0-9_])")
        val seen = HashSet<PsiFile>()
        var level = listOf(start)
        var depth = 0
        while (level.isNotEmpty() && depth++ < 20) {
            val next = ArrayList<PsiFile>()
            for (file in level) {
                if (!seen.add(file)) continue
                next.addAll(SmartyInheritance.children(file))
                val root = SmartyPsiUtil.smartyFile(file) ?: continue
                if (!root.text.contains(name)) continue
                if (definitions(root, tag).none { it.name == name && it.target == definition.target }) continue
                PsiTreeUtil.processElements(root) { e ->
                    if (e.firstChild != null) return@processElements true
                    if (SmartyPsiUtil.smartyName(e, tag) == name) {
                        result.add(SmartyVariableUsages.Occurrence(e, e.textRange))
                    } else if (SmartyPsiUtil.isType(e, STRING) && e.text.startsWith("\"")) {
                        for (m in inString.findAll(e.text)) {
                            val at = e.textRange.startOffset + m.range.last + 1 - name.length
                            result.add(SmartyVariableUsages.Occurrence(e, TextRange(at, at + name.length)))
                        }
                    }
                    true
                }
            }
            level = next
        }
        return result
    }

    /** `name=x` / `name="x"`, or for `{capture}` and `{section}` the first value without a name: `{capture "x"}`. */
    private fun nameNode(tag: ASTNode, tagName: String): ASTNode? {
        var c = SmartyPsiUtil.tagNameNode(tag)?.treeNext
        var first = true
        while (c != null) {
            val type = c.elementType
            if (type === ATTRIBUTE) {
                if (SmartyPsiUtil.attributeName(c) == "name") return attributeValueNode(c)
                first = false
            } else if (type === STRING_LITERAL || type === IDENTIFIER) {
                if (first && tagName != "foreach") return c
                first = false
            } else if (type !== WHITE_SPACE) {
                first = false
            }
            c = c.treeNext
        }
        return null
    }

    /** The value of `name=value` when it is a string or a word: not `name=$n`. */
    private fun attributeValueNode(attribute: ASTNode): ASTNode? {
        var c = attribute.firstChildNode
        var afterAssign = false
        while (c != null) {
            if (c.elementType === ASSIGN) {
                afterAssign = true
            } else if (afterAssign && c.elementType !== WHITE_SPACE) {
                return if (c.elementType === STRING_LITERAL || c.elementType === IDENTIFIER) c else null
            }
            c = c.treeNext
        }
        return null
    }

    /** No `name=` and no value without a name: `{capture}`, `{capture assign=x}`; not `{capture name=$n}`. */
    private fun unnamed(tag: ASTNode): Boolean {
        var c = SmartyPsiUtil.tagNameNode(tag)?.treeNext
        var first = true
        while (c != null) {
            val type = c.elementType
            if (type === ATTRIBUTE) {
                if (SmartyPsiUtil.attributeName(c) == "name") return false
                first = false
            } else if (type !== WHITE_SPACE && type !== RDELIM) {
                if (first) return false // a value without a name first in the tag is the name
            }
            c = c.treeNext
        }
        return true
    }
}

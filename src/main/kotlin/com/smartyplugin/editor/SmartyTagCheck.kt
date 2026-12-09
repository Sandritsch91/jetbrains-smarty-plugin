package com.smartyplugin.editor

import com.intellij.lang.ASTNode
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.util.TextRange
import com.intellij.psi.TokenType
import com.smartyplugin.lang.SmartyDelimiters
import com.smartyplugin.lexer.SmartyTokenTypes.ARROW
import com.smartyplugin.lexer.SmartyTokenTypes.ASSIGN
import com.smartyplugin.lexer.SmartyTokenTypes.BAD_CHARACTER
import com.smartyplugin.lexer.SmartyTokenTypes.DOT
import com.smartyplugin.lexer.SmartyTokenTypes.DOUBLE_ARROW
import com.smartyplugin.lexer.SmartyTokenTypes.DOUBLE_COLON
import com.smartyplugin.lexer.SmartyTokenTypes.IDENTIFIER
import com.smartyplugin.lexer.SmartyTokenTypes.KEYWORD
import com.smartyplugin.lexer.SmartyTokenTypes.LBRACKET
import com.smartyplugin.lexer.SmartyTokenTypes.LPAREN
import com.smartyplugin.lexer.SmartyTokenTypes.NUMBER
import com.smartyplugin.lexer.SmartyTokenTypes.CONFIG_VAR
import com.smartyplugin.lexer.SmartyTokenTypes.CONSTANT
import com.smartyplugin.lexer.SmartyTokenTypes.RBRACKET
import com.smartyplugin.lexer.SmartyTokenTypes.RDELIM
import com.smartyplugin.lexer.SmartyTokenTypes.RPAREN
import com.smartyplugin.lexer.SmartyTokenTypes.STRING
import com.smartyplugin.lexer.SmartyTokenTypes.VARIABLE
import com.smartyplugin.lexer.SmartyTokenTypes.WHITE_SPACE
import com.smartyplugin.parser.SmartyElementTypes.ATTRIBUTE
import com.smartyplugin.parser.SmartyElementTypes.BLOCK
import com.smartyplugin.parser.SmartyElementTypes.BLOCK_BODY
import com.smartyplugin.parser.SmartyElementTypes.CLOSE_TAG
import com.smartyplugin.parser.SmartyElementTypes.MIDDLE_TAG
import com.smartyplugin.parser.SmartyElementTypes.MODIFIER
import com.smartyplugin.parser.SmartyElementTypes.PRINT_TAG
import com.smartyplugin.parser.SmartyElementTypes.STRING_LITERAL
import com.smartyplugin.parser.SmartyElementTypes.TAGS
import com.smartyplugin.psi.SmartyPsiUtil

/**
 * Errors that Smarty's compiler reports for the built-in tags (checked against the compiler of Smarty 4 and 5):
 * - branches after the last one: `{elseif}` / `{else}` after `{else}`, a second `{foreachelse}`
 * - `{break}` / `{continue}` outside of a loop, or with more levels than there are loops
 * - required attributes: `{include}` without `file`, `{assign}` without `var` or `value` ..., values without a
 *   name beyond the ones a tag takes (`{include 'a.tpl' 'b.tpl'}`)
 * - loop headers: `{foreach $a as}`, `{foreach $a as $k => 1}`, `{for $i = 0}`, `{for $i = 0 to}`
 * - a closing tag with arguments: `{/if $a}`
 * - assigning to something that isn't a variable: `{$obj->prop = 1}`, `{'x' = 1}`
 * Tags that the lexer or parser found broken are skipped: the syntax error is reported already.
 */
internal class SmartyTagCheck(private val holder: AnnotationHolder, private val d: SmartyDelimiters) {

    /** What Smarty's compiler class of a tag declares: required attributes, the order of values without a name, option flags. */
    private class Spec(val required: List<String>, val shorthand: List<String>, val flags: Set<String> = setOf("nocache"))

    /** An attribute of a tag: `name=value`, or a value without a name (`{include 'a.tpl'}`). */
    private class Attr(val name: String?, val nodes: List<ASTNode>) {
        val range: TextRange get() = TextRange(nodes.first().startOffset, nodes.last().textRange.endOffset)
    }

    /** `{if}` ... `{elseif}` ... `{else}` ... `{/if}`: nothing may follow the last branch. */
    fun checkBlock(block: ASTNode) {
        var last: String? = null
        for (middle in block.getChildren(null)) {
            if (middle.elementType !== MIDDLE_TAG) continue
            val name = SmartyPsiUtil.tagName(middle) ?: continue
            if (last != null) {
                holder.newAnnotation(HighlightSeverity.ERROR, "${d.tag(name)} is not allowed after ${d.tag(last)}")
                    .range(middle.textRange).create()
            } else if (name in LAST_BRANCHES) {
                last = name
            }
        }
    }

    fun checkTag(tag: ASTNode) {
        if (!isComplete(tag)) return
        val name = SmartyPsiUtil.tagName(tag)
        when {
            tag.elementType === CLOSE_TAG -> if (name != null) checkCloseTag(tag)
            tag.elementType === PRINT_TAG -> checkAssignments(tag)
            name == "foreach" -> checkForeach(tag)
            name == "for" -> {
                checkFor(tag)
                checkAssignments(tag)
            }
            name == "if" || name == "elseif" || name == "while" -> checkAssignments(tag)
            name == "break" || name == "continue" -> checkLoopControl(tag, name)
            name != null && name in SPECS -> checkAttributes(tag, name)
        }
    }

    // ---------------------------------------------------------------- attributes

    private fun checkAttributes(tag: ASTNode, name: String, spec: Spec = SPECS.getValue(name)): Map<String, Attr> {
        val found = LinkedHashMap<String, Attr>()
        attributes(tag).forEachIndexed { index, attr ->
            if (attr.name != null) {
                found[attr.name] = attr
                return@forEachIndexed
            }
            val flag = attr.nodes.singleOrNull()?.takeIf { it.elementType === IDENTIFIER || it.elementType === STRING_LITERAL }
                ?.let { SmartyPsiUtil.unquote(it.text) }
            when {
                flag != null && flag in spec.flags -> {}
                // Smarty maps a value without a name by its position among all attributes
                index < spec.shorthand.size -> found[spec.shorthand[index]] = attr
                else -> error(
                    attr.range,
                    "Value without a name: ${d.tag(name)} takes ${spec.shorthand.joinToString(", ") { "'$it'" }} in this order, then name=value",
                )
            }
        }
        val missing = spec.required.filter { it !in found }
        if (missing.isNotEmpty()) {
            val names = missing.joinToString(" and ") { "'$it'" }
            error(SmartyPsiUtil.tagNameNode(tag)!!.textRange, "Missing $names attribute" + if (missing.size > 1) "s" else "")
        }
        return found
    }

    /** The attributes of a tag in order. Values without a name are separated by whitespace: `{include 'a.tpl' nocache}`. */
    private fun attributes(tag: ASTNode): List<Attr> {
        val result = ArrayList<Attr>()
        var current: MutableList<ASTNode>? = null
        var depth = 0
        var space = false
        var c = SmartyPsiUtil.tagNameNode(tag)?.treeNext
        while (c != null && c.elementType !== RDELIM) {
            val type = c.elementType
            when {
                type === WHITE_SPACE -> space = true
                type === ATTRIBUTE -> {
                    result.add(Attr(SmartyPsiUtil.attributeName(c), listOf(c)))
                    current = null
                }
                else -> {
                    val last = current?.lastOrNull()
                    if (current == null || depth == 0 && space && last != null && endsValue(last) && startsValue(c)) {
                        current = ArrayList()
                        result.add(Attr(null, current))
                    }
                    current.add(c)
                    if (type === LPAREN || type === LBRACKET) depth++
                    if (type === RPAREN || type === RBRACKET) depth--
                    space = false
                }
            }
            c = c.treeNext
        }
        return result
    }

    // ---------------------------------------------------------------- loops

    /** `{foreach $list as $key => $item}`, or the attribute form `{foreach from=$list item=item}`. */
    private fun checkForeach(tag: ASTNode) {
        val tokens = tokens(tag)
        val asIndex = tokens.indexOfFirst { it.elementType === KEYWORD && it.text.equals("as", true) }
        if (asIndex < 0) {
            checkAttributes(tag, "foreach")
            return
        }
        val keyword = tokens[asIndex]
        if (asIndex == 0) {
            error(keyword.textRange, "Expression expected before 'as'")
            return
        }
        var variable = tokens.getOrNull(asIndex + 1)
        if (variable?.elementType !== VARIABLE) {
            error(keyword.textRange, "Variable expected after 'as'")
            return
        }
        val arrow = tokens.getOrNull(asIndex + 2)
        if (arrow?.elementType === DOUBLE_ARROW) {
            variable = tokens.getOrNull(asIndex + 3) ?: return // "Expression expected after '=>'" is reported already
            if (variable.elementType !== VARIABLE) {
                error(arrow.textRange, "Variable expected after '=>'")
                return
            }
        }
        val after = tokens.getOrNull(tokens.indexOf(variable) + 1)?.elementType
        if (after === DOT || after === LBRACKET || after === ARROW || after === DOUBLE_COLON) {
            error(variable.textRange, "A loop variable must be a plain variable like \$item")
        }
    }

    /** `{for $i = 1 to 10 step 2}`; the C-like form with ';' doesn't get here (the lexer doesn't know ';'). */
    private fun checkFor(tag: ASTNode) {
        val tokens = tokens(tag)
        val to = tokens.indexOfFirst { it.elementType === KEYWORD && it.text.equals("to", true) }
        val assign = tokens.indexOfFirst { it.elementType === ASSIGN }
        if (to < 0 || assign < 0 || assign > to || tokens[0].elementType !== VARIABLE) {
            val range = if (tokens.isEmpty()) SmartyPsiUtil.tagNameNode(tag)!!.textRange
            else TextRange(tokens.first().startOffset, tokens.last().textRange.endOffset)
            error(range, "${d.tag("for")} needs a range like ${d.tag("for \$i = 1 to 10")}")
            return
        }
        if (assign + 1 == to) error(tokens[assign].textRange, "Expression expected after '='")
        for (i in to until tokens.size) {
            val t = tokens[i]
            if (t.elementType !== KEYWORD || !t.text.equals("to", true) && !t.text.equals("step", true)) continue
            val next = tokens.getOrNull(i + 1)
            if (next == null || next.elementType === KEYWORD && next.text.equals("step", true)) {
                error(t.textRange, "Expression expected after '${t.text}'")
            }
        }
    }

    /** `{break}` and `{continue}` need an enclosing loop; `{break 2}` two of them. */
    private fun checkLoopControl(tag: ASTNode, name: String) {
        val attr = checkAttributes(tag, name)["levels"]
        var levels = 1
        if (attr != null) {
            val value = attr.nodes.singleOrNull()?.let { if (it.elementType === ATTRIBUTE) valueOf(it) else it }
            levels = value?.takeIf { it.elementType === NUMBER }?.text?.toIntOrNull() ?: run {
                error(attr.range, "The number of levels must be a number")
                return
            }
        }
        val loops = enclosingLoops(tag)
        if (loops == 0) {
            error(tag.textRange, "${d.tag(name)} outside of a loop")
        } else if (levels > loops) {
            error(tag.textRange, "Cannot $name $levels levels: only $loops enclosing loop" + if (loops > 1) "s" else "")
        }
    }

    /** Loops around [node]; the `{foreachelse}` part of a loop is not inside it. */
    private fun enclosingLoops(node: ASTNode): Int {
        var count = 0
        var parent = node.treeParent
        while (parent != null) {
            if (parent.elementType === BLOCK_BODY && parent.treeParent?.elementType === BLOCK) {
                val block = parent.treeParent
                if (SmartyPsiUtil.blockName(block) in LOOPS && isFirstBody(parent)) count++
            }
            parent = parent.treeParent
        }
        return count
    }

    private fun isFirstBody(body: ASTNode): Boolean {
        var p = body.treePrev
        while (p != null) {
            if (p.elementType === MIDDLE_TAG) return false
            p = p.treePrev
        }
        return true
    }

    // ---------------------------------------------------------------- closing tags and assignments

    /** `{/if}`; Smarty allows modifiers (`{/foo|upper}`) and an object method (`{/obj->method}`), nothing else. */
    private fun checkCloseTag(tag: ASTNode) {
        val extra = ArrayList<ASTNode>()
        var c = SmartyPsiUtil.tagNameNode(tag)?.treeNext
        var prev: ASTNode? = null
        while (c != null && c.elementType !== RDELIM) {
            val type = c.elementType
            val allowed = type === WHITE_SPACE || type === MODIFIER || type === ARROW ||
                type === IDENTIFIER && prev?.elementType === ARROW
            if (!allowed) extra.add(c)
            if (type !== WHITE_SPACE) prev = c
            c = c.treeNext
        }
        if (extra.isNotEmpty()) {
            error(TextRange(extra.first().startOffset, extra.last().textRange.endOffset), "A closing tag takes no arguments")
        }
    }

    /** `{$a.b[0] = 1}` and `{if $a = foo()}` assign to a variable; Smarty can't assign to `$obj->prop`, `Foo::$bar`, `'x'`. */
    private fun checkAssignments(tag: ASTNode) {
        val tokens = tokens(tag)
        for (i in tokens.indices) {
            if (tokens[i].elementType !== ASSIGN) continue
            val start = assignedFrom(tokens, i) ?: continue
            if (start >= 0) continue
            val first = tokens[-start - 1]
            error(
                TextRange(first.startOffset, tokens[i - 1].textRange.endOffset),
                "Only a variable can be assigned to, like \$var, \$var.key or \$var[0]",
            )
        }
    }

    /**
     * The operand before the "=" at [assign]: its first index if it is a variable (with `.key` / `[index]`),
     * `-index - 1` if it is something else, null if unclear.
     */
    private fun assignedFrom(tokens: List<ASTNode>, assign: Int): Int? {
        var j = assign - 1
        var assignable = true
        while (j >= 0) {
            val t = tokens[j]
            val type = t.elementType
            if (type === RBRACKET || type === RPAREN) {
                if (type === RPAREN) assignable = false
                j = opening(tokens, j) ?: return null
                val before = tokens.getOrNull(j - 1)
                if (before == null || !endsValue(before)) return -j - 1 // a group "(...)" or an array "[...]"
                j--
                continue
            }
            if (!(type === VARIABLE || type === IDENTIFIER || type === NUMBER || isAtomic(t))) return null
            when (tokens.getOrNull(j - 1)?.elementType) {
                DOT -> j -= 2
                ARROW, DOUBLE_COLON -> {
                    assignable = false
                    j -= 2
                }
                else -> return if (assignable && type === VARIABLE) j else -j - 1
            }
        }
        return null
    }

    private fun opening(tokens: List<ASTNode>, close: Int): Int? {
        var depth = 0
        for (j in close downTo 0) {
            val type = tokens[j].elementType
            if (type === RPAREN || type === RBRACKET) depth++
            if (type === LPAREN || type === LBRACKET) depth--
            if (depth == 0) return j
        }
        return null
    }

    // ---------------------------------------------------------------- helpers

    private fun error(range: TextRange, message: String) {
        holder.newAnnotation(HighlightSeverity.ERROR, message).range(range).create()
    }

    internal companion object {
        val LAST_BRANCHES = setOf("else", "foreachelse", "forelse", "sectionelse")
        val LOOPS = setOf("foreach", "for", "while", "section")

        /** From the compiler classes of Smarty 4 and 5 ($required_attributes, $shorttag_order, $option_flags). */
        private val SPECS = mapOf(
            "include" to Spec(listOf("file"), listOf("file"), setOf("nocache", "inline", "caching")),
            "extends" to Spec(listOf("file"), listOf("file")),
            "assign" to Spec(listOf("var", "value"), listOf("var", "value"), setOf("nocache", "noscope")),
            "append" to Spec(listOf("var", "value"), listOf("var", "value"), setOf("nocache", "noscope")),
            "config_load" to Spec(listOf("file"), listOf("file", "section"), setOf("nocache", "noscope")),
            "eval" to Spec(listOf("var"), listOf("var", "assign")),
            "call" to Spec(listOf("name"), listOf("name")),
            "function" to Spec(listOf("name"), listOf("name")),
            "block" to Spec(listOf("name"), listOf("name"), setOf("hide", "nocache", "append", "prepend")),
            "section" to Spec(listOf("name", "loop"), listOf("name", "loop")),
            "capture" to Spec(emptyList(), listOf("name")),
            "foreach" to Spec(listOf("from", "item"), listOf("from", "item", "key", "name")),
            "break" to Spec(emptyList(), listOf("levels")),
            "continue" to Spec(emptyList(), listOf("levels")),
        )

        val VALUES = setOf(VARIABLE, CONFIG_VAR, IDENTIFIER, STRING, NUMBER, CONSTANT)

        fun isAtomic(node: ASTNode): Boolean = TAGS.contains(node.elementType) || node.elementType === STRING_LITERAL

        fun startsValue(node: ASTNode): Boolean = node.elementType in VALUES || isAtomic(node) || node.elementType === LBRACKET

        fun endsValue(node: ASTNode): Boolean {
            val type = node.elementType
            return type in VALUES || isAtomic(node) || type === RPAREN || type === RBRACKET || type === MODIFIER
        }

        /** The value of `name=value`, when it is a single token. */
        fun valueOf(attribute: ASTNode): ASTNode? {
            val nodes = attribute.getChildren(null).filter { it.elementType !== WHITE_SPACE }
            val assign = nodes.indexOfFirst { it.elementType === ASSIGN }
            return if (assign >= 0 && assign == nodes.size - 2) nodes.last() else null
        }

        /** The direct parts of a tag after its name, without whitespace and named attributes. */
        fun tokens(tag: ASTNode): List<ASTNode> {
            val result = ArrayList<ASTNode>()
            var c = SmartyPsiUtil.tagNameNode(tag)?.treeNext ?: tag.firstChildNode?.treeNext
            while (c != null && c.elementType !== RDELIM) {
                if (c.elementType !== WHITE_SPACE && c.elementType !== ATTRIBUTE) result.add(c)
                c = c.treeNext
            }
            return result
        }

        /** Whether the tag ends with '}' and has no bad characters or parser errors. */
        fun isComplete(tag: ASTNode): Boolean {
            if (tag.lastChildNode?.elementType !== RDELIM) return false
            return !hasErrors(tag)
        }

        fun hasErrors(node: ASTNode): Boolean {
            var c = node.firstChildNode
            while (c != null) {
                val type = c.elementType
                if (type === BAD_CHARACTER || type === TokenType.ERROR_ELEMENT || hasErrors(c)) return true
                c = c.treeNext
            }
            return false
        }
    }
}

package com.smartyplugin.editor

import com.intellij.lang.ASTNode
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.psi.TokenType
import com.intellij.psi.tree.TokenSet
import com.smartyplugin.lang.SmartyVersion
import com.smartyplugin.lexer.SmartyTokenTypes.ASSIGN
import com.smartyplugin.lexer.SmartyTokenTypes.AT
import com.smartyplugin.lexer.SmartyTokenTypes.BAD_CHARACTER
import com.smartyplugin.lexer.SmartyTokenTypes.COLON
import com.smartyplugin.lexer.SmartyTokenTypes.COMMA
import com.smartyplugin.lexer.SmartyTokenTypes.CONFIG_VAR
import com.smartyplugin.lexer.SmartyTokenTypes.CONSTANT
import com.smartyplugin.lexer.SmartyTokenTypes.DOUBLE_ARROW
import com.smartyplugin.lexer.SmartyTokenTypes.IDENTIFIER
import com.smartyplugin.lexer.SmartyTokenTypes.KEYWORD
import com.smartyplugin.lexer.SmartyTokenTypes.LBRACKET
import com.smartyplugin.lexer.SmartyTokenTypes.LDELIM
import com.smartyplugin.lexer.SmartyTokenTypes.LPAREN
import com.smartyplugin.lexer.SmartyTokenTypes.MODIFIER_NAME
import com.smartyplugin.lexer.SmartyTokenTypes.NUMBER
import com.smartyplugin.lexer.SmartyTokenTypes.OPERATOR
import com.smartyplugin.lexer.SmartyTokenTypes.PIPE
import com.smartyplugin.lexer.SmartyTokenTypes.RBRACKET
import com.smartyplugin.lexer.SmartyTokenTypes.RDELIM
import com.smartyplugin.lexer.SmartyTokenTypes.RPAREN
import com.smartyplugin.lexer.SmartyTokenTypes.SLASH
import com.smartyplugin.lexer.SmartyTokenTypes.STRING
import com.smartyplugin.lexer.SmartyTokenTypes.TAG_NAME
import com.smartyplugin.lexer.SmartyTokenTypes.VARIABLE
import com.smartyplugin.lexer.SmartyTokenTypes.WHITE_SPACE
import com.smartyplugin.parser.SmartyElementTypes.ATTRIBUTE
import com.smartyplugin.parser.SmartyElementTypes.MODIFIER
import com.smartyplugin.parser.SmartyElementTypes.STRING_LITERAL
import com.smartyplugin.parser.SmartyElementTypes.TAGS
import java.util.ArrayDeque

/**
 * Syntax errors inside one tag that Smarty's compiler would reject, checked on the tag's tokens:
 * - commas in arguments: `foo($a,)`, `foo(,$a)`, `foo($a,,$b)`; in arrays a trailing comma only before Smarty 5.5
 * - brackets: `(` / `[` not closed or closed by the wrong bracket, a `)` / `]` without an opening one
 * - an operator without an operand (`{$a +}`, `{if $a &&}`, `foo(* $b)`), two values without a comma or operator
 *   between them inside brackets (`[1 2]`, `foo($a $b)`)
 * - modifiers: `{$a|}`, `{$a|escape:}`
 * Nested tags (`{url route="x"}` as a value) and strings count as one value. Tags that the lexer or parser already
 * found broken are skipped, so that one mistake isn't reported twice.
 */
internal class SmartySyntaxCheck(private val holder: AnnotationHolder, private val version: () -> SmartyVersion?) {

    private class Bracket(val node: ASTNode, val call: Boolean, val array: Boolean) {
        val closer get() = if (node.elementType === LPAREN) RPAREN else RBRACKET
        val tokens = ArrayList<ASTNode>() // direct content, for telling a cast "(int)" from a group
    }

    fun check(tag: ASTNode) {
        val tokens = ArrayList<ASTNode>()
        flatten(tag, tokens)
        if (tokens.isEmpty() || tokens.last().elementType !== RDELIM) return // "'}' expected" is reported already
        if (tokens.any { it.elementType === BAD_CHARACTER || it.elementType === TokenType.ERROR_ELEMENT }) return

        // the expression starts after "{", "/" and the tag name
        var start = 0
        while (start < tokens.size && tokens[start].elementType.let { it === LDELIM || it === SLASH }) start++
        val tagName = tokens.getOrNull(start)?.takeIf { it.elementType === TAG_NAME }
        if (tagName != null) start++

        val open = ArrayDeque<Bracket>()
        var prev: ASTNode? = tagName // the token before the current one, within the expression
        var prevIsCast = false
        for (i in start until tokens.size) {
            val t = tokens[i]
            val type = t.elementType
            val next = tokens.getOrNull(i + 1)
            open.peek()?.tokens?.add(t)
            var isCast = false

            when {
                type === LPAREN -> {
                    val call = prev != null && (prev.elementType === TAG_NAME || endsValue(prev) || isCallableKeyword(prev))
                    open.push(Bracket(t, call, array = false))
                }
                type === LBRACKET -> open.push(Bracket(t, call = false, array = prev == null || !endsValue(prev)))
                type === RPAREN || type === RBRACKET -> {
                    val bracket = open.poll()
                    if (bracket == null) {
                        error(t, "'${t.text}' without a matching '${if (type === RPAREN) "(" else "["}'")
                    } else {
                        if (bracket.closer !== type) error(t, "'${bracket.closer.text()}' expected")
                        if (prev?.elementType === COMMA) trailingComma(bracket, prev)
                        isCast = type === RPAREN && !bracket.call && isCast(bracket)
                    }
                }
                type === COMMA -> {
                    val bracket = open.peek()
                    if (bracket != null && bracket.call && (prev?.elementType === LPAREN || prev?.elementType === COMMA)) {
                        error(t, "Argument expected before ','")
                    }
                }
                type === PIPE -> {
                    val n = next?.elementType
                    if (n !== MODIFIER_NAME && n !== AT) error(t, "Modifier name expected after '|'")
                }
                type === AT && prev?.elementType === PIPE -> {
                    if (next?.elementType !== MODIFIER_NAME) error(t, "Modifier name expected after '|@'")
                }
                type === COLON && t.treeParent?.elementType === MODIFIER -> {
                    if (next == null || ENDS_OPERAND.contains(next.elementType) || next.elementType === COLON) {
                        error(t, "Modifier parameter expected after ':'")
                    }
                }
                isOperator(t, prev) -> {
                    if (next == null || ENDS_OPERAND.contains(next.elementType)) {
                        error(t, "Expression expected after '${t.text}'")
                    } else if (isBinaryOnly(t) && (prev == null || prev === tagName || STARTS_OPERAND.contains(prev.elementType))) {
                        error(t, "Expression expected before '${t.text}'")
                    }
                }
                startsValue(t) && open.isNotEmpty() && prev != null && endsValue(prev) && !prevIsCast -> {
                    error(t, "',' or an operator expected")
                }
            }
            prev = t
            prevIsCast = isCast
        }
        for (bracket in open) error(bracket.node, "'${bracket.node.text}' is not closed")
    }

    private fun trailingComma(bracket: Bracket, comma: ASTNode) {
        if (bracket.call) {
            error(comma, "Trailing comma is not allowed in arguments")
        } else if (bracket.array) {
            val v = version() ?: return // unknown: Smarty 5.5 allows it, so don't guess
            if (v < SmartyVersion.TRAILING_COMMA_IN_ARRAYS) {
                error(comma, "Trailing comma in an array needs Smarty ${SmartyVersion.TRAILING_COMMA_IN_ARRAYS} or later (project: Smarty $v)")
            }
        }
    }

    private fun error(node: ASTNode, message: String) {
        holder.newAnnotation(HighlightSeverity.ERROR, message).range(node.textRange).create()
    }

    private fun com.intellij.psi.tree.IElementType.text(): String = if (this === RPAREN) ")" else "]"

    private companion object {
        /** Tokens after which an operand is missing: "{$a +}", "($a +)", "[1 +, 2]", "$a + | escape". */
        val ENDS_OPERAND = TokenSet.create(RDELIM, RPAREN, RBRACKET, COMMA, PIPE, DOUBLE_ARROW)

        /** Tokens after which an expression starts, so a binary operator there has no left operand. */
        val STARTS_OPERAND = TokenSet.create(LPAREN, LBRACKET, COMMA, ASSIGN, DOUBLE_ARROW)

        val VALUES = TokenSet.create(VARIABLE, CONFIG_VAR, IDENTIFIER, STRING, NUMBER, CONSTANT)

        /** Operators that need a left operand; + - ! ~ & also work as prefixes. */
        val BINARY_ONLY = setOf(
            "*", "/", "%", "^", "==", "===", "!=", "!==", "<>", "<", ">", "<=", ">=", "&&", "||",
            "*=", "/=", "%=", "^=", "+=", "-=",
        )
        val BINARY_KEYWORDS = setOf(
            "eq", "ne", "neq", "gt", "lt", "ge", "gte", "le", "lte", "and", "or", "xor", "mod",
        )
        val INCREMENTS = setOf("++", "--")
        val CASTS = setOf("int", "integer", "bool", "boolean", "float", "double", "real", "string", "array", "object", "unset")

        fun flatten(node: ASTNode, out: MutableList<ASTNode>) {
            var child = node.firstChildNode
            while (child != null) {
                val type = child.elementType
                when {
                    type === WHITE_SPACE || child.textLength == 0 -> {}
                    TAGS.contains(type) || type === STRING_LITERAL -> out.add(child) // one value
                    type === TokenType.ERROR_ELEMENT -> out.add(child) // the parser reported it: skip the tag
                    type === ATTRIBUTE || type === MODIFIER || child.firstChildNode != null -> flatten(child, out)
                    else -> out.add(child)
                }
                child = child.treeNext
            }
        }

        fun isAtomic(node: ASTNode): Boolean = TAGS.contains(node.elementType) || node.elementType === STRING_LITERAL

        fun startsValue(node: ASTNode): Boolean = VALUES.contains(node.elementType) || isAtomic(node)

        fun endsValue(node: ASTNode): Boolean {
            val type = node.elementType
            return VALUES.contains(type) || isAtomic(node) || type === RPAREN || type === RBRACKET ||
                type === MODIFIER_NAME
        }

        fun isCallableKeyword(node: ASTNode): Boolean = node.elementType === KEYWORD && node.text.lowercase().let { it == "isset" || it == "empty" }

        /** An operator that needs an operand after it; "$i++" and the ternary's "?" of "?:" are left alone. */
        fun isOperator(node: ASTNode, prev: ASTNode?): Boolean {
            val type = node.elementType
            if (type === OPERATOR) return node.text !in INCREMENTS || prev == null || !endsValue(prev)
            if (type === KEYWORD) return node.text.lowercase() in BINARY_KEYWORDS
            if (type === COLON) return true // the ternary's ":"; modifier colons are handled before
            return type === ASSIGN || type === DOUBLE_ARROW
        }

        fun isBinaryOnly(node: ASTNode): Boolean =
            node.elementType === OPERATOR && node.text in BINARY_ONLY ||
                node.elementType === KEYWORD && node.text.lowercase() in BINARY_KEYWORDS

        /** "(int)$a": a group with nothing but a type name. */
        fun isCast(bracket: Bracket): Boolean {
            val inner = bracket.tokens.dropLast(1) // without the ")"
            return inner.size == 1 && inner[0].elementType === IDENTIFIER && inner[0].text.lowercase() in CASTS
        }
    }
}

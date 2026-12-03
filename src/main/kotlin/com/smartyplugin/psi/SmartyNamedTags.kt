package com.smartyplugin.psi

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.smartyplugin.lexer.SmartyTokenTypes.ASSIGN
import com.smartyplugin.lexer.SmartyTokenTypes.IDENTIFIER
import com.smartyplugin.lexer.SmartyTokenTypes.RDELIM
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

    /** The properties of a named loop: `$smarty.foreach.rows.index`, `$smarty.section.i.rownum`. */
    val PROPERTIES: Map<String, List<String>> = mapOf(
        "foreach" to listOf("index", "iteration", "first", "last", "show", "total"),
        "section" to listOf(
            "index", "index_prev", "index_next", "iteration", "first", "last", "rownum", "loop", "show", "total",
        ),
    )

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

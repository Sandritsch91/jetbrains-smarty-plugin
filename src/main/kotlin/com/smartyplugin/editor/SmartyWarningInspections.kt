package com.smartyplugin.editor

import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.lang.ASTNode
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiTreeUtil
import com.smartyplugin.lang.SmartyDelimiters
import com.smartyplugin.lang.SmartyVersion
import com.smartyplugin.lexer.SmartyTokenTypes.ASSIGN
import com.smartyplugin.lexer.SmartyTokenTypes.ATTR_NAME
import com.smartyplugin.lexer.SmartyTokenTypes.IDENTIFIER
import com.smartyplugin.lexer.SmartyTokenTypes.LPAREN
import com.smartyplugin.lexer.SmartyTokenTypes.RDELIM
import com.smartyplugin.lexer.SmartyTokenTypes.TAG_NAME
import com.smartyplugin.lexer.SmartyTokenTypes.TEMPLATE_TEXT
import com.smartyplugin.parser.SmartyElementTypes.ATTRIBUTE
import com.smartyplugin.parser.SmartyElementTypes.BLOCK
import com.smartyplugin.parser.SmartyElementTypes.OPEN_TAG
import com.smartyplugin.parser.SmartyElementTypes.PRINT_TAG
import com.smartyplugin.parser.SmartyElementTypes.STRING_LITERAL
import com.smartyplugin.parser.SmartyElementTypes.TAG
import com.smartyplugin.parser.SmartyElementTypes.TAGS
import com.smartyplugin.psi.SmartyPsiUtil

/*
 * Warnings for templates that Smarty compiles, but not the way the author meant, or only some Smarty versions compile.
 * Each one is an inspection of its own, so that a project can turn it off.
 */

/** `{php}` and `{include_php}`: Smarty 3 has them only in SmartyBC, Smarty 4 removed them. */
class SmartyRemovedTagInspection : LocalInspectionTool() {
    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor = object : PsiElementVisitor() {
        override fun visitElement(element: PsiElement) {
            if (!SmartyPsiUtil.isType(element, TAG_NAME)) return
            val name = element.text
            if (name != "php" && name != "include_php") return
            val tag = element.node.treeParent ?: return
            if (tag.elementType !== OPEN_TAG && tag.elementType !== TAG) return
            val d = SmartyDelimiters.of(element)
            val version = SmartyVersion.of(element.project)
            val message = if (version != null && version >= SMARTY_4) {
                "${d.tag(name)} was removed in Smarty 4"
            } else {
                "${d.tag(name)} was removed in Smarty 4; Smarty 3 has it only in SmartyBC"
            }
            holder.registerProblem(element, message, ProblemHighlightType.WARNING)
        }
    }

    private companion object {
        val SMARTY_4 = SmartyVersion(4, 0)
    }
}

/**
 * Attributes that a built-in tag doesn't take: `{foreach from=$a itme=x}`. Smarty's compiler rejects them
 * ("unexpected 'itme' attribute"). Tags that pass any attribute on are not checked: `{include}` (to the included
 * template), `{call}` and `{function}` (as parameters), plugin functions like `{html_options}`.
 */
class SmartyUnknownAttributeInspection : LocalInspectionTool() {
    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor = object : PsiElementVisitor() {
        override fun visitElement(element: PsiElement) {
            if (!SmartyPsiUtil.isType(element, ATTRIBUTE)) return
            val nameNode = element.node.firstChildNode?.takeIf { it.elementType === ATTR_NAME } ?: return
            val tag = element.node.treeParent ?: return
            if (tag.elementType !== TAG && tag.elementType !== OPEN_TAG) return
            val tagName = SmartyPsiUtil.tagName(tag) ?: return
            var allowed = ATTRIBUTES[tagName] ?: return
            if (!SmartyTagCheck.isComplete(tag)) return
            val name = nameNode.text
            val version = SmartyVersion.of(element.project)
            val smarty5 = tagName == "config_load" && version != null && version >= SMARTY_5
            if (smarty5) allowed = CONFIG_LOAD_5
            if (name in allowed) return
            val d = SmartyDelimiters.of(element)
            val message = if (smarty5 && name in ATTRIBUTES.getValue(tagName)) {
                "${d.tag(tagName)} has no '$name' attribute since Smarty 5"
            } else {
                "Unknown attribute '$name': ${d.tag(tagName)} takes " + allowed.joinToString(", ") { "'$it'" }
            }
            holder.registerProblem(nameNode.psi, message, ProblemHighlightType.WARNING)
        }
    }

    private companion object {
        val SMARTY_5 = SmartyVersion(5, 0)

        /**
         * From the compiler classes of Smarty 4 and 5: $required_attributes, $optional_attributes and $option_flags
         * (`nocache` unless a class declares other flags). `{for}` is left out: its parser builds the attributes.
         */
        val ATTRIBUTES: Map<String, List<String>> = mapOf(
            "assign" to listOf("var", "value", "scope", "nocache", "noscope"),
            "append" to listOf("var", "value", "index", "scope", "nocache", "noscope"),
            "config_load" to listOf("file", "section", "scope", "nocache", "noscope"),
            "eval" to listOf("var", "assign", "nocache"),
            "extends" to listOf("file", "nocache"),
            "block" to listOf("name", "assign", "hide", "nocache", "append", "prepend"),
            "section" to listOf("name", "loop", "start", "step", "max", "show", "properties", "nocache"),
            "capture" to listOf("name", "assign", "append", "nocache"),
            "foreach" to listOf("from", "item", "key", "name", "properties", "nocache"),
            "break" to listOf("levels", "nocache"),
            "continue" to listOf("levels", "nocache"),
        )

        /** Smarty 5's {config_load} has no scopes and no option flags. */
        val CONFIG_LOAD_5 = listOf("file", "section")
    }
}

/**
 * A name defined twice in one template. `{function}`: the compiled template defines the PHP function only once, so the
 * first definition is used. `{block}` in a child template: Smarty chains the blocks of the same name, the result is
 * one of them. (In a layout, two blocks of the same name are both output and can be meant.)
 */
class SmartyDuplicateDefinitionInspection : LocalInspectionTool() {
    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor = object : PsiElementVisitor() {
        override fun visitElement(element: PsiElement) {
            if (!SmartyPsiUtil.isType(element, OPEN_TAG)) return
            val tagName = SmartyPsiUtil.tagName(element.node)
            if (tagName != "function" && tagName != "block") return
            val nameNode = definedName(element.node) ?: return
            val file = element.containingFile
            if (tagName == "block" && !SmartyChildTemplates.isChild(file)) return
            val name = SmartyPsiUtil.unquote(nameNode.text)
            val first = firstDefinitions(file)["$tagName:$name"] ?: return
            if (first === nameNode.psi) return
            val d = SmartyDelimiters.of(element)
            val message = if (tagName == "function") {
                "Function '$name' is already defined in this template: Smarty uses the first ${d.tag("function")}"
            } else {
                "Block '$name' is already defined in this child template: only one of them is output"
            }
            holder.registerProblem(nameNode.psi, message, ProblemHighlightType.WARNING)
        }
    }

    /** The first `{function}` / `{block}` of each name in the template, keyed "function:name" / "block:name". */
    private fun firstDefinitions(file: PsiFile): Map<String, PsiElement> {
        val smarty = SmartyPsiUtil.smartyFile(file) ?: return emptyMap()
        return CachedValuesManager.getCachedValue(smarty) {
            val result = HashMap<String, PsiElement>()
            PsiTreeUtil.processElements(smarty) { e ->
                if (SmartyPsiUtil.isType(e, OPEN_TAG)) {
                    val tagName = SmartyPsiUtil.tagName(e.node)
                    if (tagName == "function" || tagName == "block") {
                        definedName(e.node)?.let { result.putIfAbsent("$tagName:" + SmartyPsiUtil.unquote(it.text), it.psi) }
                    }
                }
                true
            }
            CachedValueProvider.Result.create(result as Map<String, PsiElement>, smarty)
        }
    }

    private companion object {
        /** Option flags of {block}: `{block hide 'x'}` names the block 'x'. */
        val FLAGS = setOf("hide", "nocache", "append", "prepend")

        /** The name of `{function name='x'}` / `{block 'x'}` when it is fixed text: not `{block "box-$id"}`. */
        fun definedName(openTag: ASTNode): ASTNode? {
            var value: ASTNode? = null
            var c = SmartyPsiUtil.tagNameNode(openTag)?.treeNext
            while (c != null && c.elementType !== RDELIM) {
                when {
                    c.elementType === ATTRIBUTE ->
                        if (SmartyPsiUtil.attributeName(c) == "name") value = SmartyTagCheck.valueOf(c)
                    value == null && (c.elementType === STRING_LITERAL || c.elementType === IDENTIFIER) ->
                        if (SmartyPsiUtil.unquote(c.text) !in FLAGS) value = c
                }
                c = c.treeNext
            }
            if (value == null) return null
            val fixed = value.elementType === IDENTIFIER ||
                value.elementType === STRING_LITERAL && value.getChildren(null).size <= 1 && '$' !in value.text
            return if (fixed && SmartyPsiUtil.unquote(value.text).isNotEmpty()) value else null
        }
    }
}

/**
 * Output of a child template (one with `{extends}`) outside of its `{block}`s: Smarty runs that code, but discards
 * what it prints. Reported: text, and tags that only print a value (`{$title}`); not assignments or calls, which may
 * be there for what they do (`{$this->registerJsFile(...)}`).
 */
class SmartyIgnoredContentInspection : LocalInspectionTool() {
    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor = object : PsiElementVisitor() {
        override fun visitElement(element: PsiElement) {
            val node = element.node ?: return
            val range = when (node.elementType) {
                TEMPLATE_TEXT -> {
                    val text = node.text
                    val start = text.indexOfFirst { !it.isWhitespace() }
                    if (start < 0) return
                    TextRange(start, text.indexOfLast { !it.isWhitespace() } + 1)
                }
                PRINT_TAG -> if (onlyPrints(node)) TextRange(0, node.textLength) else return
                else -> return
            }
            if (!outsideOfBlocks(node) || !SmartyChildTemplates.isChild(element.containingFile)) return
            val d = SmartyDelimiters.of(element)
            holder.registerProblem(
                element,
                "Not output: a child template (${d.tag("extends")}) only outputs its ${d.tag("block")}s",
                ProblemHighlightType.WARNING,
                range,
            )
        }
    }

    private companion object {
        /** Blocks whose content is output where they are; output inside any other block goes somewhere else. */
        val TRANSPARENT = setOf("if", "foreach", "for", "while", "section", "strip", "nocache", "setfilter", "literal")

        fun outsideOfBlocks(node: ASTNode): Boolean {
            var p = node.treeParent
            while (p != null) {
                if (p.elementType === BLOCK && SmartyPsiUtil.blockName(p) !in TRANSPARENT) return false
                if (TAGS.contains(p.elementType)) return false
                p = p.treeParent
            }
            return true
        }

        /** `{$title}`, `{$a|escape}`: no assignment, no call. */
        fun onlyPrints(tag: ASTNode): Boolean {
            if (!SmartyTagCheck.isComplete(tag)) return false
            var found = false
            fun visit(n: ASTNode) {
                var c = n.firstChildNode
                while (c != null && !found) {
                    if (c.elementType === ASSIGN || c.elementType === LPAREN || c.elementType === ATTRIBUTE) found = true
                    visit(c)
                    c = c.treeNext
                }
            }
            visit(tag)
            return !found
        }
    }
}

/** Child templates: templates with an `{extends}` tag. */
internal object SmartyChildTemplates {
    fun isChild(file: PsiFile): Boolean {
        val smarty = SmartyPsiUtil.smartyFile(file) ?: return false
        return CachedValuesManager.getCachedValue(smarty) {
            var child = false
            PsiTreeUtil.processElements(smarty) { e ->
                if (SmartyPsiUtil.isType(e, TAG) && SmartyPsiUtil.tagName(e.node) == "extends") child = true
                !child
            }
            CachedValueProvider.Result.create(child, smarty)
        }
    }
}

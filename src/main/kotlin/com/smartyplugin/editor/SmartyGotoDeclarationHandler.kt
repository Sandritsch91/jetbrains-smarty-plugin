package com.smartyplugin.editor

import com.intellij.codeInsight.navigation.actions.GotoDeclarationHandler
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiElement
import com.intellij.psi.TokenType
import com.intellij.psi.util.PsiTreeUtil
import com.smartyplugin.lang.SmartyFileViewProvider
import com.smartyplugin.lang.SmartyPlugins
import com.smartyplugin.lang.SmartyVariableProvider
import com.smartyplugin.lexer.SmartyTokenTypes.DOT
import com.smartyplugin.lexer.SmartyTokenTypes.KEYWORD
import com.smartyplugin.lexer.SmartyTokenTypes.MODIFIER_NAME
import com.smartyplugin.lexer.SmartyTokenTypes.TAG_NAME
import com.smartyplugin.lexer.SmartyTokenTypes.VARIABLE
import com.smartyplugin.parser.SmartyElementTypes.ATTRIBUTE
import com.smartyplugin.parser.SmartyElementTypes.OPEN_TAG
import com.smartyplugin.psi.SmartyConfigVars
import com.smartyplugin.psi.SmartyInheritance
import com.smartyplugin.psi.SmartyNamedTags
import com.smartyplugin.psi.SmartyPsiUtil

/**
 * Ctrl+Click on `$name` goes to where the template receives it (e.g. the PHP render call); on the name in
 * `$smarty.capture.content` to the `{capture}` of that name; on `{#title#}` / `$smarty.config.title` to its line in the
 * loaded .conf file.
 */
class SmartyGotoDeclarationHandler : GotoDeclarationHandler {
    override fun getGotoDeclarationTargets(source: PsiElement?, offset: Int, editor: Editor?): Array<PsiElement>? {
        if (source == null) return null
        val file = source.containingFile
        if (file == null || file.viewProvider !is SmartyFileViewProvider) return null
        val token = SmartyPsiUtil.smartyElementAt(file, offset) ?: return null
        // {block name="content"}: the block it overrides in the layout
        SmartyInheritance.asBlockName(token)?.let { name ->
            return SmartyInheritance.overridden(name)?.let { arrayOf(it) }
        }
        // {box}...{/box}, |money: the project's plugin (block.box.php, registerPlugin(...))
        val plugins = when {
            SmartyPsiUtil.isType(token, TAG_NAME) -> SmartyPlugins.findTag(token.project, token.text)
            SmartyPsiUtil.isType(token, MODIFIER_NAME) -> SmartyPlugins.findModifier(token.project, token.text)
            else -> emptyList()
        }
        if (plugins.isNotEmpty()) return plugins.map { it.target }.distinct().toTypedArray()
        // {#title#}, $smarty.config.title: its line in the loaded .conf file(s)
        (SmartyConfigVars.nameAt(token) ?: SmartyPsiUtil.smartyName(token, "config"))?.let { configName ->
            val targets = SmartyConfigVars.available(file).filter { it.name == configName }.map { it.target }
            return if (targets.isEmpty()) null else targets.toTypedArray()
        }
        // content in $smarty.capture.content, rows / index in $smarty.foreach.rows.index: the {capture} / {foreach} of that name
        namedTagTargets(token)?.let { return it }
        // the name in {capture name="content"} itself: its uses ($smarty.capture.content)
        SmartyNamedTags.definitionAt(token)?.takeIf { !it.fromUse }?.let { found ->
            val uses = SmartyNamedTags.usages(found.tag, found.definition).map { it.element }.distinct()
            return if (uses.isEmpty()) null else uses.toTypedArray()
        }
        if (!SmartyPsiUtil.isType(token, VARIABLE)) return null
        val name = token.text.substring(1)
        val local = templateDefinition(token, name)
        if (local != null) return arrayOf(local)
        val targets = SmartyVariableProvider.all(token.containingFile).filter { it.name == name }.map { it.target }.distinct()
        return if (targets.isEmpty()) null else targets.toTypedArray()
    }

    private companion object {
        val DEFINING_ATTRIBUTES = setOf("assign", "var", "item", "key")

        /**
         * The name in `$smarty.capture.name` / `$smarty.foreach.name` / `$smarty.section.name`: where it is given;
         * the property in `$smarty.foreach.rows.index` / `$smarty.section.i.rownum` / `$row@index`: the `{foreach}` /
         * `{section}` tag of that loop.
         */
        fun namedTagTargets(token: PsiElement): Array<PsiElement>? {
            val property = SmartyNamedTags.loopPropertyAt(token)
            val targets = if (property != null) {
                loopTargets(token, property)
            } else {
                val dot = PsiTreeUtil.prevLeaf(token) ?: return null
                if (!SmartyPsiUtil.isType(dot, DOT)) return null
                val tagName = SmartyPsiUtil.smartyPath(dot)?.singleOrNull() ?: return null
                if (tagName !in SmartyNamedTags.TAGS) return null
                SmartyNamedTags.definitions(token.containingFile, tagName).filter { it.name == token.text }.map { it.target }
            }
            return if (targets.isEmpty()) null else targets.toTypedArray()
        }

        /** The `{foreach}` / `{section}` tag of the loop that [property] belongs to. */
        fun loopTargets(token: PsiElement, property: SmartyNamedTags.LoopProperty): List<PsiElement> {
            val variable = property.variable
                ?: return SmartyNamedTags.definitions(token.containingFile, property.tag).filter { it.name == property.loop }
                    .mapNotNull { tagNameOf(it.target) }
            // $row@index: the {foreach} that defines $row (as $row, item="row")
            val definition = templateDefinition(variable, variable.text.substring(1)) ?: return emptyList()
            return listOfNotNull(tagNameOf(definition)?.takeIf { it.text == "foreach" })
        }

        /** `foreach` in the `{foreach ...}` tag that [element] is part of. */
        fun tagNameOf(element: PsiElement): PsiElement? {
            var e: PsiElement? = element
            while (e != null && !SmartyPsiUtil.isType(e, OPEN_TAG)) e = e.parent
            return SmartyPsiUtil.tagNameNode(e?.node)?.psi
        }

        /**
         * The closest definition before the usage in the template itself: assign="form" of a block widget,
         * {assign var="x"}, {foreach from=$a item="x"}; for the shorthand {foreach $a as $x} the $x of the tag.
         */
        fun templateDefinition(usage: PsiElement, name: String): PsiElement? {
            var best: PsiElement? = null
            val usageStart = usage.textRange.startOffset
            val candidates = PsiTreeUtil.collectElements(usage.containingFile) {
                SmartyPsiUtil.isType(it, ATTRIBUTE) || SmartyPsiUtil.isType(it, OPEN_TAG)
            }
            for (e in candidates) {
                if (e.textRange.startOffset >= usageStart) continue
                val candidate = if (SmartyPsiUtil.isType(e, ATTRIBUTE)) attributeDefinition(e, name) else foreachItem(e, name)
                if (candidate != null && candidate !== usage &&
                    (best == null || candidate.textRange.startOffset > best.textRange.startOffset)
                ) {
                    best = candidate
                }
            }
            return best
        }

        fun attributeDefinition(attribute: PsiElement, name: String): PsiElement? {
            val attr = SmartyPsiUtil.attributeName(attribute.node)
            if (attr == null || attr !in DEFINING_ATTRIBUTES) return null
            if (name != SmartyPsiUtil.attributeValue(attribute.node)) return null
            var value = attribute.lastChild
            while (value != null && SmartyPsiUtil.isType(value, TokenType.WHITE_SPACE)) value = value.prevSibling
            return value
        }

        /** $x in {foreach $items as $x} / {foreach $items as $k => $x} */
        fun foreachItem(openTag: PsiElement, name: String): PsiElement? {
            if (SmartyPsiUtil.tagName(openTag.node) != "foreach") return null
            var afterAs = false
            var leaf: PsiElement? = PsiTreeUtil.firstChild(openTag)
            while (leaf != null && openTag.textRange.contains(leaf.textRange)) {
                if (SmartyPsiUtil.isType(leaf, KEYWORD) && leaf.text.equals("as", true)) {
                    afterAs = true
                } else if (afterAs && SmartyPsiUtil.isType(leaf, VARIABLE) && leaf.text == "$$name") {
                    return leaf
                }
                leaf = PsiTreeUtil.nextLeaf(leaf)
            }
            return null
        }
    }
}

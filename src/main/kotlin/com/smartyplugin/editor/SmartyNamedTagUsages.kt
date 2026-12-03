package com.smartyplugin.editor

import com.intellij.codeInsight.highlighting.HighlightUsagesHandlerBase
import com.intellij.codeInsight.highlighting.HighlightUsagesHandlerFactory
import com.intellij.find.findUsages.FindUsagesHandler
import com.intellij.find.findUsages.FindUsagesHandlerFactory
import com.intellij.find.findUsages.FindUsagesOptions
import com.intellij.find.findUsages.PsiElement2UsageTargetAdapter
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.Computable
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.usageView.UsageInfo
import com.intellij.usages.UsageTarget
import com.intellij.usages.UsageTargetProvider
import com.intellij.util.Consumer
import com.intellij.util.Processor
import com.smartyplugin.lang.SmartyFileViewProvider
import com.smartyplugin.parser.SmartyElementTypes.OPEN_TAG
import com.smartyplugin.psi.SmartyNamedTags
import com.smartyplugin.psi.SmartyPsiUtil

/** The `{capture}` / `{foreach}` / `{section}` name at the caret (or just before it), on its definition or a use. */
internal fun namedTagAt(editor: Editor, file: PsiFile): SmartyNamedTags.Found? {
    if (file.viewProvider !is SmartyFileViewProvider) return null
    val offset = editor.caretModel.offset
    for (at in intArrayOf(offset, offset - 1)) {
        val token = SmartyPsiUtil.smartyElementAt(file, at) ?: continue
        SmartyNamedTags.definitionAt(token)?.let { return it }
    }
    return null
}

/** Find Usages (Alt+F7) on `{capture name="content"}` or `$smarty.capture.content`: the name's definition. */
class SmartyNamedTagUsageTargetProvider : UsageTargetProvider {
    override fun getTargets(editor: Editor, file: PsiFile): Array<UsageTarget>? {
        val found = namedTagAt(editor, file) ?: return null
        return arrayOf(PsiElement2UsageTargetAdapter(found.definition.target, true))
    }
}

/** Finds the `$smarty.capture.content` uses of a `{capture}` / `{foreach}` / `{section}` name. */
class SmartyNamedTagFindUsagesHandlerFactory : FindUsagesHandlerFactory() {
    override fun canFindUsages(element: PsiElement): Boolean = definitionOf(element) != null

    override fun createFindUsagesHandler(element: PsiElement, forHighlightUsages: Boolean): FindUsagesHandler? {
        if (definitionOf(element) == null) return null
        return object : FindUsagesHandler(element) {
            override fun processElementUsages(
                element: PsiElement,
                processor: Processor<in UsageInfo>,
                options: FindUsagesOptions,
            ): Boolean {
                val usages = ApplicationManager.getApplication().runReadAction(
                    Computable {
                        val found = definitionOf(element) ?: return@Computable emptyList<UsageInfo>()
                        SmartyNamedTags.usages(found.tag, found.definition).map {
                            val start = it.element.textRange.startOffset
                            UsageInfo(it.element, it.range.startOffset - start, it.range.endOffset - start)
                        }
                    },
                )
                return usages.all { processor.process(it) }
            }
        }
    }

    private fun definitionOf(element: PsiElement): SmartyNamedTags.Found? {
        if (!element.isValid || element.containingFile?.viewProvider !is SmartyFileViewProvider) return null
        // the definition element itself; for {capture name="x"} a string, else a word or (unnamed) the tag name
        val openTag = PsiTreeUtil.findFirstParent(element) { SmartyPsiUtil.isType(it, OPEN_TAG) } ?: return null
        val tag = SmartyPsiUtil.tagName(openTag.node)?.takeIf { it in SmartyNamedTags.TAGS } ?: return null
        val definition = SmartyNamedTags.definitions(element.containingFile, tag).firstOrNull { it.target == element }
        return definition?.let { SmartyNamedTags.Found(tag, it, false) }
    }
}

/** The caret on a `{capture}` name or `$smarty.capture.content` highlights the definition and its uses in the file. */
class SmartyNamedTagHighlightUsagesFactory : HighlightUsagesHandlerFactory {
    override fun createHighlightUsagesHandler(editor: Editor, file: PsiFile): HighlightUsagesHandlerBase<*>? {
        val found = namedTagAt(editor, file) ?: return null
        return object : HighlightUsagesHandlerBase<PsiElement>(editor, file) {
            override fun getTargets(): List<PsiElement> = listOf(found.definition.target)

            override fun selectTargets(targets: List<PsiElement>, selectionConsumer: Consumer<in List<PsiElement>>) {
                selectionConsumer.consume(targets)
            }

            override fun computeUsages(targets: List<PsiElement>) {
                val smarty = SmartyPsiUtil.smartyFile(file)
                if (found.definition.target.containingFile == smarty) {
                    myWriteUsages.add(SmartyNamedTags.nameRange(found.definition))
                }
                for (o in SmartyNamedTags.usages(found.tag, found.definition)) {
                    if (o.element.containingFile == smarty) myReadUsages.add(o.range)
                }
            }
        }
    }
}

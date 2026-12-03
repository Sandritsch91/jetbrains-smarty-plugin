package com.smartyplugin

import com.intellij.codeInsight.highlighting.HighlightUsagesHandlerBase
import com.intellij.find.findUsages.PsiElement2UsageTargetAdapter
import com.intellij.psi.PsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.usages.UsageTargetUtil
import com.smartyplugin.editor.SmartyGotoDeclarationHandler
import com.smartyplugin.editor.SmartyNamedTagHighlightUsagesFactory

/** Find Usages, usage highlighting and Ctrl+Click for the names of {capture}, {foreach} and {section}. */
class SmartyNamedTagUsagesTest : BasePlatformTestCase() {

    private fun configure(path: String, text: String) {
        val file = myFixture.addFileToProject(path, text.replace("<caret>", ""))
        myFixture.configureFromExistingVirtualFile(file.virtualFile)
        myFixture.editor.caretModel.moveToOffset(text.indexOf("<caret>"))
    }

    /** Find Usages as the action does it: the target at the caret, then its usages, as "file:text" sorted. */
    private fun findUsagesAtCaret(): List<String>? {
        val targets = UsageTargetUtil.findUsageTargets(myFixture.editor, myFixture.file) ?: return null
        val target = targets.filterIsInstance<PsiElement2UsageTargetAdapter>().singleOrNull() ?: return null
        return myFixture.findUsages(target.element!!).map {
            val range = it.segment!!
            "${it.virtualFile!!.name}:${it.file!!.text.substring(range.startOffset, range.endOffset)}@${range.startOffset}"
        }.sorted()
    }

    private fun gotoTargets(): List<PsiElement> =
        SmartyGotoDeclarationHandler().getGotoDeclarationTargets(
            myFixture.file.findElementAt(myFixture.caretOffset), myFixture.caretOffset, myFixture.editor,
        )?.toList().orEmpty()

    private val page = $$"""
        {capture name="con<caret>tent"}x{/capture}
        <div>{$smarty.capture.content}</div>
        {$smarty.capture.content|upper}{$smarty.capture.other}{$title = "in $smarty.capture.content!"}
        """.trimIndent()

    fun testFindUsagesFromDefinition() {
        configure("page.tpl", page)
        val text = page.replace("<caret>", "")
        val first = text.indexOf("content}<")
        val second = text.indexOf("content|")
        val inString = text.indexOf("content!")
        assertEquals(
            listOf("page.tpl:content@$first", "page.tpl:content@$second", "page.tpl:content@$inString").sorted(),
            findUsagesAtCaret(),
        )
    }

    fun testFindUsagesAction() {
        configure("page.tpl", page)
        assertEquals(3, myFixture.testFindUsagesUsingAction().size)
    }

    fun testFindUsagesFromUse() {
        configure("page.tpl", page.replace("<caret>", "").replace("{\$smarty.capture.content|", "{\$smarty.capture.con<caret>tent|"))
        assertEquals(3, findUsagesAtCaret()!!.size)
    }

    fun testFindUsagesWithoutUses() {
        configure("page.tpl", "{capture name=\"un<caret>used\"}x{/capture}{\$smarty.capture.other}")
        assertEquals(emptyList<String>(), findUsagesAtCaret())
    }

    fun testFindUsagesInChildTemplates() {
        myFixture.addFileToProject("child.tpl", $$"""{extends "layout.tpl"}{block name="main"}{$smarty.capture.nav}{/block}""")
        myFixture.addFileToProject("other.tpl", $$"""{$smarty.capture.nav}""") // not extending the layout
        configure("layout.tpl", """{capture 'n<caret>av'}x{/capture}{block name="main"}{/block}""")
        assertEquals(listOf("child.tpl:nav@${"{extends \"layout.tpl\"}{block name=\"main\"}{\$smarty.capture.".length}"), findUsagesAtCaret())
    }

    fun testFindUsagesOfLoopNames() {
        val text = $$"""{foreach $list as $row name=ro<caret>ws}{$smarty.foreach.rows.index}{/foreach}{$smarty.foreach.rows.total}"""
        configure("loop.tpl", text)
        assertEquals(2, findUsagesAtCaret()!!.size)
    }

    fun testDefaultCaptureFromUse() {
        val text = $$"""{capture}x{/capture}{$smarty.capture.def<caret>ault}{$smarty.capture.default}"""
        configure("default.tpl", text)
        assertEquals(2, findUsagesAtCaret()!!.size)
        // the tag name of the unnamed {capture} keeps its own meaning (tag pairs, docs)
        myFixture.editor.caretModel.moveToOffset(3)
        assertNull(UsageTargetUtil.findUsageTargets(myFixture.editor, myFixture.file)?.filterIsInstance<PsiElement2UsageTargetAdapter>()?.firstOrNull())
    }

    fun testHighlightUsages() {
        configure("page.tpl", page)
        val handler = SmartyNamedTagHighlightUsagesFactory().createHighlightUsagesHandler(myFixture.editor, myFixture.file)
            as HighlightUsagesHandlerBase<PsiElement>
        handler.computeUsages(handler.targets)
        val text = myFixture.editor.document.text
        assertEquals(listOf("content"), handler.writeUsages.map { it.substring(text) })
        assertEquals(listOf("content", "content", "content"), handler.readUsages.map { it.substring(text) })
    }

    fun testGotoFromDefinitionListsUsesAndBack() {
        configure("page.tpl", page)
        val uses = gotoTargets()
        assertEquals(3, uses.size) // two expressions and the string
        // each $smarty.capture.content goes back to the {capture}
        val text = myFixture.editor.document.text
        for (offset in listOf(text.indexOf("content}<"), text.indexOf("content|"))) {
            myFixture.editor.caretModel.moveToOffset(offset + 1)
            assertEquals(listOf("\"content\""), gotoTargets().map { it.text })
        }
    }
}

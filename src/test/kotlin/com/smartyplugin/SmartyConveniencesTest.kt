package com.smartyplugin

import com.intellij.codeInsight.template.impl.TemplateManagerImpl
import com.intellij.psi.search.PsiTodoSearchHelper
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** Live templates, TODO comments and quick fixes. */
class SmartyConveniencesTest : BasePlatformTestCase() {

    fun testLiveTemplate() {
        TemplateManagerImpl.setTemplateTesting(testRootDisposable)
        myFixture.configureByText("a.tpl", "<p><caret></p>")
        val applicable = TemplateManagerImpl.listApplicableTemplates(
            com.intellij.codeInsight.template.TemplateActionContext.expanding(myFixture.file, myFixture.editor),
        ).map { it.key }
        assertTrue(applicable.toString(), applicable.containsAll(listOf("if", "fe", "block", "inc")))

        val template = com.intellij.codeInsight.template.impl.TemplateSettings.getInstance().getTemplate("fe", "Smarty")!!
        com.intellij.codeInsight.template.TemplateManager.getInstance(project).startTemplate(myFixture.editor, template)
        // accept the default of each variable
        repeat(2) { myFixture.type('\t') }
        assertEquals("<p>{foreach \$items as \$item}{/foreach}</p>", myFixture.editor.document.text)
    }

    fun testTodoInComments() {
        myFixture.configureByText("a.tpl", "<p>{* TODO translate *}</p>{\$x}{* nothing *}")
        val items = PsiTodoSearchHelper.getInstance(project).findTodoItems(myFixture.file)
        assertEquals(1, items.size)
        assertEquals("TODO translate", myFixture.file.text.substring(items[0].textRange.startOffset, items[0].textRange.endOffset))
    }

    fun testInsertMissingClosingTag() {
        myFixture.configureByText("a.tpl", "{foreach \$a as \$b}\n  {if \$b}<caret>x\n{/foreach}\n")
        myFixture.launchAction(myFixture.findSingleIntention("Insert {/if}"))
        myFixture.checkResult("{foreach \$a as \$b}\n  {if \$b}x{/if}\n{/foreach}\n")
    }

    private fun insertClosingTag(before: String, after: String, fix: String = "Insert {/if}") {
        myFixture.configureByText("a.tpl", before)
        myFixture.launchAction(myFixture.findSingleIntention(fix))
        myFixture.checkResult(after)
    }

    fun testInsertMissingClosingTagOnItsOwnLine() {
        insertClosingTag(
            "{foreach \$a as \$b}\n    {if<caret> \$b}\n        <p>{\$b}</p>\n{/foreach}\n",
            "{foreach \$a as \$b}\n    {if \$b}\n        <p>{\$b}</p>\n    {/if}\n{/foreach}\n",
        )
        insertClosingTag("{if<caret> \$b}\n\t<p>x</p>", "{if \$b}\n\t<p>x</p>\n{/if}")
        // not indented: at the end of the enclosing block
        insertClosingTag(
            "{block name=a}\n{if<caret> \$b}\n<p>x</p>\n<p>y</p>\n{/block}\n",
            "{block name=a}\n{if \$b}\n<p>x</p>\n<p>y</p>\n{/if}\n{/block}\n",
        )
        // nothing in it yet
        insertClosingTag("{block name=a}\n  {if<caret> \$b}\n{/block}\n", "{block name=a}\n  {if \$b}{/if}\n{/block}\n")
    }

    fun testInsertMissingClosingTagBeforeWhatFollows() {
        insertClosingTag(
            "<ul>\n  {if<caret> \$b}\n    <li>x</li>\n\n    <li>y</li>\n\n  <li>z</li>\n</ul>\n",
            "<ul>\n  {if \$b}\n    <li>x</li>\n\n    <li>y</li>\n  {/if}\n\n  <li>z</li>\n</ul>\n",
        )
        // {else} belongs to the block
        insertClosingTag(
            "{if<caret> \$b}\n  x\n{else}\n  y\n<p>z</p>\n",
            "{if \$b}\n  x\n{else}\n  y\n{/if}\n<p>z</p>\n",
        )
        // not into a nested block or a comment
        insertClosingTag(
            "{if<caret> \$b}\n  {literal}\n  x\ny\n  {/literal}\n  {*\n*}\n  z\n<p>z</p>\n",
            "{if \$b}\n  {literal}\n  x\ny\n  {/literal}\n  {*\n*}\n  z\n{/if}\n<p>z</p>\n",
        )
        insertClosingTag(
            "{foreach<caret> \$a as \$b}\n  {if \$b}\n    x\n<p>z</p>\n",
            "{foreach \$a as \$b}\n  {if \$b}\n    x\n{/foreach}\n<p>z</p>\n",
            "Insert {/foreach}",
        )
    }

    fun testRemoveStrayClosingTag() {
        myFixture.configureByText("a.tpl", "a{/i<caret>f}b")
        myFixture.launchAction(myFixture.findSingleIntention("Remove {/if}"))
        myFixture.checkResult("ab")
    }

}

package com.smartyplugin

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.smartyplugin.editor.SmartyDuplicateDefinitionInspection
import com.smartyplugin.editor.SmartyIgnoredContentInspection
import com.smartyplugin.editor.SmartyRemovedTagInspection
import com.smartyplugin.editor.SmartyUnknownAttributeInspection
import com.smartyplugin.lang.SmartySettings
import com.smartyplugin.lang.SmartyVersion

/** The warnings for templates that Smarty compiles differently than meant, or not in every version. */
class SmartyWarningsTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        myFixture.enableInspections(
            SmartyUnknownAttributeInspection(),
            SmartyRemovedTagInspection(),
            SmartyDuplicateDefinitionInspection(),
            SmartyIgnoredContentInspection(),
        )
    }

    override fun tearDown() {
        try {
            SmartySettings.getInstance(project).setSmartyVersion(null)
        } finally {
            super.tearDown()
        }
    }

    private fun check(text: String) {
        myFixture.configureByText("test.tpl", text)
        myFixture.checkHighlighting(true, false, false)
    }

    fun testUnknownAttributes() {
        check(
            $$"""
            {foreach from=$list item=row <warning descr="Unknown attribute 'itme': {foreach} takes 'from', 'item', 'key', 'name', 'properties', 'nocache'">itme</warning>=x}{$row}{/foreach}
            {foreach $list as $row name=rows}{$row}{/foreach}
            {assign var=a value=1 scope=global}{append 'a' 2 index=0}
            {section name=i loop=$list start=1 step=2 max=3 show=true}x{/section}
            {block name=content hide}x{/block}
            {capture name=c assign=x}x{/capture}
            {assign var=a value=1 <warning descr="Unknown attribute 'nocahe': {assign} takes 'var', 'value', 'scope', 'nocache', 'noscope'">nocahe</warning>=true}
            {include 'a.tpl' title='x' rows=$list}{call name=menu level=1}{html_options values=$a output=$b anything=1}
            {config_load file='a.conf' section='s' scope='global'}
            """.trimIndent(),
        )
    }

    fun testConfigLoadInSmarty5() {
        SmartySettings.getInstance(project).setSmartyVersion(SmartyVersion(5, 5))
        check(
            """
            {config_load file='a.conf' section='s' <warning descr="{config_load} has no 'scope' attribute since Smarty 5">scope</warning>='global'}
            {config_load file='a.conf' <warning descr="Unknown attribute 'sektion': {config_load} takes 'file', 'section'">sektion</warning>='s'}
            """.trimIndent(),
        )
    }

    fun testRemovedTags() {
        check(
            """
            {<warning descr="{php} was removed in Smarty 4; Smarty 3 has it only in SmartyBC">php</warning>}echo 1;{/php}
            {<warning descr="{include_php} was removed in Smarty 4; Smarty 3 has it only in SmartyBC">include_php</warning> file='a.php'}
            """.trimIndent(),
        )
        SmartySettings.getInstance(project).setSmartyVersion(SmartyVersion(4, 5))
        check("{<warning descr=\"{php} was removed in Smarty 4\">php</warning>}echo 1;{/php}")
    }

    fun testDuplicateFunctions() {
        check(
            $$"""
            {function name=menu}a{/function}
            {function name='menu'}b{/function}
            {function 'other'}c{/function}
            {function name="box-$id"}d{/function}{function name="box-$id"}e{/function}
            """.trimIndent().replace(
                "{function name='menu'}",
                "{function name=<warning descr=\"Function 'menu' is already defined in this template: Smarty uses the first {function}\">'menu'</warning>}",
            ),
        )
    }

    fun testDuplicateBlocksInAChildTemplate() {
        check(
            """
            {extends 'layout.tpl'}
            {block name=content}a{/block}
            {block <warning descr="Block 'content' is already defined in this child template: only one of them is output">'content'</warning>}b{/block}
            {block title hide}c{/block}
            """.trimIndent(),
        )
    }

    fun testDuplicateBlocksInALayout() {
        check("<title>{block title}x{/block}</title><h1>{block title}x{/block}</h1>")
    }

    fun testOutputOutsideOfBlocksInAChildTemplate() {
        val warning = "Not output: a child template ({extends}) only outputs its {block}s"
        check(
            $$"""
            {extends file='layout.tpl'}
            {$title = 'Users'}{$this->registerJsFile('a.js')}{assign var=x value=1}
            {* a comment *}
            <warning descr="$$warning"><div class="lost"></div></warning>
            {if $a}<warning descr="$$warning">{$a}</warning>{/if}
            {block name=content}
                <p>{$title}</p>
            {/block}
            {function name=row}<td>{$x}</td>{/function}
            {capture name=c}<b>x</b>{/capture}
            """.trimIndent(),
        )
    }

    fun testOutputInATemplateWithoutExtends() {
        check("<div>{\$title}</div>{block name=content}x{/block}")
    }
}

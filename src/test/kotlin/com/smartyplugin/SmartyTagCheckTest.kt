package com.smartyplugin

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** Errors in the use of built-in tags (SmartyTagCheck). */
class SmartyTagCheckTest : BasePlatformTestCase() {

    private fun errors(text: String): List<String> {
        myFixture.configureByText("test.tpl", text)
        return myFixture.doHighlighting(HighlightSeverity.ERROR)
            .map { "${it.description} at '${text.substring(it.startOffset, it.endOffset)}'" }
    }

    fun testBranchOrder() {
        assertEquals(
            listOf("{elseif} is not allowed after {else} at '{elseif \$b}'"),
            errors("{if \$a}1{else}2{elseif \$b}3{/if}"),
        )
        assertEquals(listOf("{else} is not allowed after {else} at '{else}'"), errors("{if \$a}1{else}2{else}3{/if}"))
        assertEquals(
            listOf("{foreachelse} is not allowed after {foreachelse} at '{foreachelse}'"),
            errors("{foreach \$a as \$v}1{foreachelse}2{foreachelse}3{/foreach}"),
        )
        assertEquals(emptyList<String>(), errors("{if \$a}1{elseif \$b}2{elseif \$c}3{else}4{/if}"))
    }

    fun testBreakAndContinue() {
        assertEquals(listOf("{break} outside of a loop at '{break}'"), errors("{if \$a}{break}{/if}"))
        assertEquals(
            listOf("{continue} outside of a loop at '{continue}'"),
            errors("{foreach \$a as \$v}1{foreachelse}{continue}{/foreach}"),
        )
        assertEquals(
            listOf("Cannot break 2 levels: only 1 enclosing loop at '{break 2}'"),
            errors("{foreach \$a as \$v}{if \$v}{break 2}{/if}{/foreach}"),
        )
        assertEquals(
            listOf("The number of levels must be a number at 'levels=\$n'"),
            errors("{while \$a}{break levels=\$n}{/while}"),
        )
        assertEquals(
            emptyList<String>(),
            errors("{foreach \$a as \$v}{for \$i = 0 to 3}{if \$i}{break 2}{else}{continue levels=1}{/if}{/for}{/foreach}"),
        )
        assertEquals(emptyList<String>(), errors("{section name=i loop=\$a}{break}{/section}{while \$x}{continue}{/while}"))
    }

    fun testRequiredAttributes() {
        assertEquals(listOf("Missing 'file' attribute at 'include'"), errors("{include title='x'}"))
        assertEquals(listOf("Missing 'var' and 'value' attributes at 'assign'"), errors("{assign scope='global'}"))
        assertEquals(listOf("Missing 'value' attribute at 'assign'"), errors("{assign 'x'}"))
        assertEquals(listOf("Missing 'loop' attribute at 'section'"), errors("{section name=i}x{/section}"))
        assertEquals(listOf("Missing 'name' attribute at 'block'"), errors("{block append}x{/block}"))
        assertEquals(listOf("Missing 'item' attribute at 'foreach'"), errors("{foreach \$list}x{/foreach}"))
        assertEquals(listOf("Missing 'name' attribute at 'function'"), errors("{function}x{/function}"))
        assertEquals(listOf("Missing 'file' attribute at 'extends'"), errors("{extends}"))
    }

    fun testValuesWithoutAName() {
        assertEquals(
            listOf("Value without a name: {include} takes 'file' in this order, then name=value at '\$b'"),
            errors("{include 'a.tpl' \$b}"),
        )
        assertEquals(
            listOf("Value without a name: {assign} takes 'var', 'value' in this order, then name=value at '3'"),
            errors("{assign 'x' 1 3}"),
        )
    }

    fun testValidAttributes() {
        val text = $$"""
            {extends 'layout.tpl'}
            {block name='content' append}{include 'a.tpl' nocache}{include file="b.tpl" title=$t|upper inline}{/block}
            {block "side" hide}{assign var='x' value=[1, 2] scope='global'}{assign 'y' $x + 1}{append 'list' 3 index='k'}{/block}
            {function name=menu level=0}{call menu level=1}{call name='menu'}{/function}
            {foreach from=$items item=item key=k name=loop}{$item}{/foreach}{foreach $items 'item'}{$item}{/foreach}
            {section loop=$a name=i}{/section}{capture 'c'}{/capture}{capture assign=c}{/capture}
            {config_load 'site.conf' 'section'}{eval var=$code assign='out'}
            """.trimIndent()
        assertEquals(emptyList<String>(), errors(text))
    }

    fun testLoopHeaders() {
        assertEquals(listOf("Variable expected after 'as' at 'as'"), errors("{foreach \$a as}x{/foreach}"))
        assertEquals(listOf("Variable expected after 'as' at 'as'"), errors("{foreach \$a as item}x{/foreach}"))
        assertEquals(listOf("Variable expected after '=>' at '=>'"), errors("{foreach \$a as \$k => 'v'}x{/foreach}"))
        assertEquals(listOf("Expression expected before 'as' at 'as'"), errors("{foreach as \$v}x{/foreach}"))
        assertEquals(
            listOf("A loop variable must be a plain variable like \$item at '\$v'"),
            errors("{foreach \$a as \$v.x}x{/foreach}"),
        )
        assertEquals(listOf("{for} needs a range like {for \$i = 1 to 10} at '\$i = 0'"), errors("{for \$i = 0}x{/for}"))
        assertEquals(listOf("{for} needs a range like {for \$i = 1 to 10} at 'for'"), errors("{for}x{/for}"))
        assertEquals(listOf("{for} needs a range like {for \$i = 1 to 10} at '1 to 10'"), errors("{for 1 to 10}x{/for}"))
        assertEquals(listOf("Expression expected after 'to' at 'to'"), errors("{for \$i = 0 to}x{/for}"))
        assertEquals(listOf("Expression expected after 'step' at 'step'"), errors("{for \$i = 0 to 9 step}x{/for}"))
        assertEquals(listOf("Expression expected after '=' at '='"), errors("{for \$i = to 9}x{/for}"))
        assertEquals(
            emptyList<String>(),
            errors("{foreach \$a.b as \$k => \$v name=x}{/foreach}{for \$i = \$a|count to \$b + 1 step 2 max=3}{/for}"),
        )
    }

    fun testClosingTagArguments() {
        assertEquals(listOf("A closing tag takes no arguments at '\$a'"), errors("{if \$a}x{/if \$a}"))
        assertEquals(listOf("A closing tag takes no arguments at 'x y'"), errors("{foreach \$a as \$v}x{/foreach x y}"))
        assertEquals(emptyList<String>(), errors("{capture}x{/capture|upper}{if 1}{/if }"))
    }

    fun testAssignmentTarget() {
        val message = "Only a variable can be assigned to, like \$var, \$var.key or \$var[0]"
        assertEquals(listOf("$message at '\$obj->prop'"), errors("{\$obj->prop = 1}"))
        assertEquals(listOf("$message at ''x''"), errors("{'x' = 1}"))
        assertEquals(listOf("$message at 'foo()'"), errors("{if foo() = 1}x{/if}"))
        assertEquals(listOf("$message at '\$a.b->c[0]'"), errors("{if \$a.b->c[0] = 1}x{/if}"))
        assertEquals(
            emptyList<String>(),
            errors("{\$a = 1}{\$a.b.\$c[0][] = 2}{\$a[\$b->c] = 3}{if \$x = \$o->get()}{/if}{while \$r = next(\$a)}{/while}"),
        )
    }
}

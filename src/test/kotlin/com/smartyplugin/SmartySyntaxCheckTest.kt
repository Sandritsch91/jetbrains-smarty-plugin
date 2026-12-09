package com.smartyplugin

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.smartyplugin.lang.SmartySettings
import com.smartyplugin.lang.SmartyVersion

/** Syntax errors inside tags (SmartySyntaxCheck). */
class SmartySyntaxCheckTest : BasePlatformTestCase() {

    private fun errors(text: String): List<String> {
        myFixture.configureByText("test.tpl", text)
        return myFixture.doHighlighting(HighlightSeverity.ERROR)
            .map { "${it.description} at '${text.substring(it.startOffset, it.endOffset)}'" }
    }

    private fun composerLock(smartyVersion: String) {
        myFixture.addFileToProject(
            "composer.lock",
            """
            {
                "packages": [
                    {
                        "name": "smarty/smarty",
                        "version": "$smartyVersion",
                        "source": {}
                    }
                ]
            }
            """.trimIndent(),
        )
    }

    override fun tearDown() {
        try {
            SmartySettings.getInstance(project).setSmartyVersion(null)
        } finally {
            super.tearDown()
        }
    }

    fun testCommasInArguments() {
        assertEquals(listOf("Trailing comma is not allowed in arguments at ','"), errors("{foo(\$a, \$b,)}"))
        assertEquals(listOf("Argument expected before ',' at ','"), errors("{\$x->bar(, \$a)}"))
        assertEquals(listOf("Argument expected before ',' at ','"), errors("{\$x = foo(\$a,, \$b)}"))
        assertEquals(listOf("Trailing comma is not allowed in arguments at ','"), errors("{if isset(\$a,)}x{/if}"))
    }

    fun testTrailingCommaInArraysDependsOnTheVersion() {
        val text = "{\$a = ['x' => 1, 'y' => 2,]}"
        assertEquals("unknown version: Smarty 5.5 allows it", emptyList<String>(), errors(text))

        composerLock("v4.5.1")
        assertEquals(SmartyVersion(4, 5), SmartyVersion.detected(project))
        assertEquals(listOf("Trailing comma in an array needs Smarty 5.5 or later (project: Smarty 4.5) at ','"), errors(text))

        SmartySettings.getInstance(project).setSmartyVersion(SmartyVersion(5, 5))
        assertEquals("the setting wins over composer.lock", emptyList<String>(), errors(text))
    }

    fun testTrailingCommaInArraysWithSmarty55() {
        composerLock("5.5.0")
        assertEquals(emptyList<String>(), errors("{\$a = [1, [2, 3,],]}"))
        assertEquals("arguments stay an error", listOf("Trailing comma is not allowed in arguments at ','"), errors("{foo([1,],)}"))
    }

    fun testBrackets() {
        assertEquals(listOf("'(' is not closed at '('"), errors("{foo(\$a}"))
        assertEquals(listOf("'[' is not closed at '['"), errors("{\$a[0}"))
        assertEquals(listOf("']' expected at ')'"), errors("{\$x = [1, 2)}"))
        assertEquals(listOf("')' without a matching '(' at ')'"), errors("{\$a)}"))
    }

    fun testMissingOperands() {
        assertEquals(listOf("Expression expected after '+' at '+'"), errors("{\$a +}"))
        assertEquals(listOf("Expression expected after '&&' at '&&'"), errors("{if \$a &&}x{/if}"))
        assertEquals(listOf("Expression expected after 'and' at 'and'"), errors("{if \$a and}x{/if}"))
        assertEquals(listOf("Expression expected after '=' at '='"), errors("{assign var=x value=}"))
        assertEquals(listOf("Expression expected after '=>' at '=>'"), errors("{\$a = ['x' =>]}"))
        assertEquals(listOf("Expression expected before '*' at '*'"), errors("{foo(* \$b)}"))
        assertEquals(listOf("Expression expected before '==' at '=='"), errors("{if == 1}x{/if}"))
    }

    fun testMissingComma() {
        assertEquals(listOf("',' or an operator expected at '2'"), errors("{\$a = [1 2]}"))
        assertEquals(listOf("',' or an operator expected at '\$b'"), errors("{foo(\$a \$b)}"))
    }

    fun testModifiers() {
        assertEquals(listOf("Modifier name expected after '|' at '|'"), errors("{\$a|}"))
        assertEquals(listOf("Modifier parameter expected after ':' at ':'"), errors("{\$a|escape:}"))
        assertEquals(listOf("Modifier parameter expected after ':' at ':'"), errors("{\$a|default:'x':|upper}"))
    }

    fun testValidSyntax() {
        val text = $$"""
            {foreach $items as $key => $item}{$item@index}{/foreach}
            {for $i = 0 to 10 step 2}{$i}{/for}
            {$i++}{++$i}{$i--}
            {if $a is div by 3 and not $b}x{elseif $a is not even or $a instanceof Foo}y{/if}
            {if isset($a) && !empty($b) || ($c > -1)}x{/if}
            {$x = (int)$a + (float) $b}
            {$a ?? 'none'}{$a ?: 'none'}{$a ? 'yes' : 'no'}
            {$a|default:'x'|escape:'html':'UTF-8'}{$list|@count}{$n|string_format:-1}
            {$a.b.$c}{$a.0}{$obj->method($a, [1, 2])->prop}{Foo::BAR}{Foo::make()}{$smarty.const.X}
            {foo()}{$a = []}{$a[] = 1}{$a['x'][0]}
            {"Hello {$name}!"}{include file='a.tpl' title={url route="site/index"} items=['a', 'b']}
            {Select2 name='icon' pluginOptions=['ajax' => ['url' => {url route="list"}, 'data' => Yii::createObject('\yii\web\JsExpression', ['f'])]]}
            {$form->field($model, 'token', ['options' => ['class' => ['col-12', 'col-lg-6']]])->textInput()}
            {$path = {path route="excel"}|cat:'?'|cat:http_build_query($app->request->get())}
            {'{attribute} cannot be blank.'|t:"yii":['attribute' => $model->getAttributeLabel('label')]}
            {Html::input('text', 'name', '', ['placeholder' => "{"Your name"|t:"app"}", 'title' => "{'Title'|t:'app'}"])}
            """.trimIndent()
        assertEquals(emptyList<String>(), errors(text))
    }

    /** Smarty's word operators are case-insensitive: OR, AND, EQ, ... also inside parentheses. */
    fun testUppercaseWordOperators() {
        val text = $$"""
            {if
                $user->isActive() AND
                !$order->isPaid AND
                in_array($order->status, Status::open()) AND
                ($order->parent eq null OR $order->parent->closed_at neq null)
            }x{/if}
            {if ($a EQ 1 Or $b GTE 2) and (not $c XOR $d)}x{/if}
            {if ($a IS EVEN) || isset($b) && (EMPTY($c) OR $d MOD 2)}x{/if}
            {foreach $list AS $k => $v}{$v}{/foreach}
            {for $i = 1 TO 10 STEP 2}{$i}{/for}
            {$smarty.const.STEP}{Status::IN}{$obj->TO}
            """.trimIndent()
        assertEquals(emptyList<String>(), errors(text))
        // still an error: an operator without its right operand
        assertEquals(listOf("Expression expected after 'OR' at 'OR'"), errors($$"""{if ($a OR)}x{/if}"""))
    }
}

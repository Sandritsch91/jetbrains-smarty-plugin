package com.smartyplugin

import com.intellij.codeInsight.lookup.Lookup
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.smartyplugin.lang.SmartyFileType
import com.smartyplugin.lang.SmartyLanguage
import com.smartyplugin.psi.SmartyStringLiteral

class SmartyEditingTest : BasePlatformTestCase() {

    // ------------------------------------------------------------ file type

    /** PhpStorm bundles JetBrains' Smarty plugin, which also registers *.tpl. */
    fun testTplFilesUseThisPlugin() {
        val type = FileTypeManager.getInstance().getFileTypeByFileName("page.tpl")
        assertSame(SmartyFileType, type)
    }

    // ------------------------------------------------------------ parsing / annotator

    fun testValidTemplateHasNoErrors() {
        myFixture.configureByText(
            "ok.tpl",
            $$"""
                {extends file="layout.tpl"}
                {block name="content"}
                  <h1 class="{if $big}big{else}small{/if}">{$title|escape}</h1>
                  {foreach $items as $item}
                    <p>{$item@iteration}: {$item.name|truncate:30:"..."}</p>
                  {foreachelse}
                    <p>none</p>
                  {/foreach}
                  <script>var a = { b: 1 }; function f() { return a; }</script>
                  {literal}<style>p {color: red}</style>{/literal}
                  {myCustomBlock}inner{/myCustomBlock}
                {/block}
                """.trimIndent() + "\n",
        )
        val smarty = myFixture.file.viewProvider.getPsi(SmartyLanguage)
        assertNull(PsiTreeUtil.findChildOfType(smarty, PsiErrorElement::class.java))
        myFixture.checkHighlighting(false, false, false)
    }

    /** Yii2 widget call with PHP arrays, static calls, a nested tag and JS code in strings. */
    fun testYiiWidgetWithJsInStrings() {
        myFixture.configureByText(
            "widget.tpl",
            """
                <div class="mb-3">
                    <label for="icon" class="form-label">{'Icon'|t:'hq-re/notifications'}</label>
                    {Select2 name='icon'
                        theme=Select2::THEME_BOOTSTRAP id='icon' pluginOptions=[
                        'allowClear' => true,
                        'minimumInputLength' => 3,
                        'ajax' => [
                            'url' => {url route="list"},
                            'dataType' => 'json',
                            'data' => Yii::createObject('\yii\web\JsExpression', [
                                'function (params) { return {q: params.term, iconOnly: true}; }'
                            ])
                        ],
                        'escapeMarkup' => Yii::createObject('\yii\web\JsExpression', ['function (markup) { return markup; }']),
                        'templateResult' => Yii::createObject('\yii\web\JsExpression', ['function (symbol) { return symbol.text; }'])
                    ]}
                </div>
                """.trimIndent() + "\n",
        )
        val smarty = myFixture.file.viewProvider.getPsi(SmartyLanguage)
        val error = PsiTreeUtil.findChildOfType(smarty, PsiErrorElement::class.java)
        assertNull(error?.let { it.errorDescription + " at " + it.textOffset }, error)
        myFixture.checkHighlighting(false, false, false)
    }

    /** Functions, blocks and modifiers of yiisoft/yii2-smarty. */
    fun testYiiSmartyExtension() {
        myFixture.configureByText(
            "yii.tpl",
            $$"""
                {use class="yii\bootstrap5\Html" as="BsHtml" type="static"}
                {set title='Home' layout='main'}
                {title}Home{/title}
                {description}All about us{/description}
                {meta name='robots' content='noindex'}
                {js expression='function () {}' assign='handler'}
                {registerJsFile url='/js/app.js' position='POS_END'}
                {registerJs key='init' position='POS_READY'}console.log(1);{/registerJs}
                {registerCssFile url='/css/app.css'}
                {registerCss}body { color: red; }{/registerCss}
                <a href="{url route='site/index' id=3}">{path route='site/about'}</a>
                {$this->beginPage()|void}
                """.trimIndent() + "\n",
        )
        val smarty = myFixture.file.viewProvider.getPsi(SmartyLanguage)
        val error = PsiTreeUtil.findChildOfType(smarty, PsiErrorElement::class.java)
        assertNull(error?.errorDescription, error)
        myFixture.checkHighlighting(false, false, false)
    }

    fun testYiiTagCompletion() {
        myFixture.configureByText("c.tpl", "{regis<caret>")
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings
        assertNotNull(items)
        assertTrue(items.toString(), items!!.containsAll(listOf("registerJs", "registerJsFile", "registerCss", "registerCssFile")))
    }

    fun testYiiBlockWithoutArgumentsInsertsClosingTag() {
        myFixture.configureByText("c.tpl", "{titl<caret>")
        myFixture.completeBasic()
        myFixture.checkResult("{title}<caret>{/title}")
    }

    fun testYiiAttributesAndModifier() {
        myFixture.configureByText("c.tpl", "{use class='x' a<caret>}")
        myFixture.completeBasic()
        myFixture.checkResult("{use class='x' as=<caret>}")
        myFixture.configureByText("d.tpl", "{\$x|voi<caret>}")
        myFixture.completeBasic()
        myFixture.checkResult("{\$x|void<caret>}")
    }

    fun testStructuralErrors() {
        myFixture.configureByText(
            "bad.tpl",
            "<error descr=\"Missing closing tag {/if}\">{if \$a}</error>\n" +
                "<error descr=\"Closing tag {/foreach} has no matching opening tag\">{/foreach}</error>\n",
        )
        myFixture.checkHighlighting(false, false, false)
    }

    fun testMisplacedElse() {
        myFixture.configureByText("bad.tpl", "<error descr=\"{else} is only allowed inside {if}\">{else}</error>\n")
        myFixture.checkHighlighting(false, false, false)
    }

    // ------------------------------------------------------------ completion

    fun testTagNameCompletion() {
        myFixture.configureByText("c.tpl", "<div>{inc<caret></div>")
        myFixture.completeBasic()
        assertEquals("<div>{include </div>", myFixture.editor.document.text)
    }

    fun testBlockTagCompletionWithoutArguments() {
        myFixture.configureByText("c.tpl", "{stri<caret>")
        myFixture.completeBasic()
        myFixture.checkResult("{strip}<caret>{/strip}")
    }

    /** Before a tag, the IDE adds the "}" as soon as "{" is typed: completion has to work with it. */
    fun testTagCompletionWithAutoInsertedBrace() {
        fun choose(tag: String): String {
            myFixture.configureByText("c.tpl", "<p><caret></p>")
            myFixture.type("{")
            assertText("<p>{<caret>}</p>")
            myFixture.type(tag.dropLast(1))
            myFixture.completeBasic()
            myFixture.lookupElements?.first { it.lookupString == tag }?.let {
                myFixture.lookup.currentItem = it
                myFixture.finishLookup(Lookup.NORMAL_SELECT_CHAR)
            }
            return StringBuilder(myFixture.editor.document.text).insert(myFixture.caretOffset, "<caret>").toString()
        }
        assertEquals("<p>{include <caret>}</p>", choose("include"))
        assertEquals("<p>{foreach <caret>}</p>", choose("foreach"))
        assertEquals("<p>{if <caret>}</p>", choose("if"))
        assertEquals("<p>{strip}<caret>{/strip}</p>", choose("strip"))
        assertEquals("<p>{ldelim}<caret></p>", choose("ldelim"))
    }

    /** Also when the "}" is there already, added by the IDE with the "{", and typed over. */
    fun testClosingTagWhenTypingOverTheBrace() {
        fun typed(before: String, text: String): String {
            myFixture.configureByText("c.tpl", before)
            myFixture.type(text)
            return StringBuilder(myFixture.editor.document.text).insert(myFixture.caretOffset, "<caret>").toString()
        }
        assertEquals("<p>{if \$a}<caret>{/if}</p>", typed("<p><caret></p>", "{if \$a}"))
        assertEquals("<p>{foreach \$a as \$b}<caret>{/foreach}</p>", typed("<p><caret></p>", "{foreach \$a as \$b}"))
        // no second closing tag, and none for tags without one
        assertEquals("<p>{if \$a}<caret>x{/if}</p>", typed("<p>{if \$a<caret>}x{/if}</p>", "}"))
        assertEquals("<p>{include 'a.tpl'}<caret></p>", typed("<p><caret></p>", "{include 'a.tpl'}"))
        assertEquals("<p>{\$a}<caret></p>", typed("<p><caret></p>", "{\$a}"))
        // the {/if} that follows belongs to the outer {if}
        assertEquals("{if \$a}{if \$b}<caret>{/if}{/if}", typed("{if \$a}<caret>{/if}", "{if \$b}"))
        assertEquals("{if \$a}\n{if \$b}<caret>{/if}\n{/if}", typed("{if \$a}\n<caret>\n{/if}", "{if \$b}"))
        assertEquals("{if \$a}{if \$b}<caret>{/if}{/if}", typed("{if \$a}{if \$b<caret>}{/if}{/if}", "}"))
        assertEquals("{if \$a}{if \$b}{if \$c}<caret>{/if}{/if}{/if}", typed("{if \$a}{if \$b}<caret>{/if}{/if}", "{if \$c}"))
        // JavaScript braces are left alone
        assertEquals("<script>f({ a: 1 }<caret>)</script>", typed("<script>f({ a: 1 <caret>})</script>", "}"))
    }

    fun testModifierCompletion() {
        myFixture.configureByText("c.tpl", "{\$name|upp<caret>}")
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings
        assertNotNull(items)
        assertEquals("upper", items!![0]) // Smarty modifiers rank above PHP functions
        myFixture.finishLookup(Lookup.NORMAL_SELECT_CHAR)
        myFixture.checkResult("{\$name|upper<caret>}")
    }

    /** Every modifier that Smarty 3.1, 4 and 5 bring along (libs/plugins, DefaultExtension). */
    fun testAllSmartyModifiersAreKnown() {
        val expected = (
            "capitalize cat count count_characters count_paragraphs count_sentences count_words date_format debug_print_var " +
                "default empty escape explode from_charset implode in_array indent is_array isset join json_encode lower " +
                "mb_wordwrap nl2br noprint number_format raw regex_replace replace round spacify split str_repeat " +
                "string_format strip strip_tags strlen substr to_charset truncate unescape upper wordwrap"
            ).split(" ")
        val offered = completionAt("{\$name|<caret>}").toSet()
        assertEquals(emptyList<String>(), expected.filter { it !in offered })
    }

    fun testVariableCompletion() {
        myFixture.configureByText("c.tpl", "{assign var=\"fooBar\" value=1}{foreach \$list as \$entry}{/foreach}{\$f<caret>}")
        myFixture.completeBasic()
        myFixture.checkResult("{assign var=\"fooBar\" value=1}{foreach \$list as \$entry}{/foreach}{\$fooBar<caret>}")
    }

    /** -PwithoutPhp: make sure the PHP plugin is really not loaded, so the other tests run without it. */
    fun testPhpPluginLoadedAsConfigured() {
        // our PHP part (META-INF/smarty-php.xml) is registered only when the PHP plugin is loaded
        val loaded = com.smartyplugin.lang.SmartyVariableProvider.EP_NAME.extensionList
            .any { it.javaClass.name == "com.smartyplugin.php.SmartyPhpVariableProvider" }
        assertEquals(System.getProperty("smarty.withoutPhp") == null, loaded)
    }

    fun testVariablesFromInclude() {
        myFixture.addFileToProject("pages/list.tpl", "{include 'parts/item.tpl' heading=\$title caching}")
        myFixture.addFileToProject("pages/other.tpl", "{include file='parts/other.tpl' unrelated=1}")
        val item = myFixture.addFileToProject("pages/parts/item.tpl", "{\$hea<caret>}")
        myFixture.configureFromExistingVirtualFile(item.virtualFile)
        myFixture.completeBasic()
        myFixture.checkResult("{\$heading<caret>}")

        val target = com.intellij.codeInsight.navigation.actions.GotoDeclarationAction
            .findTargetElement(project, myFixture.editor, 3)
        assertEquals("heading", target?.text)
        assertEquals("list.tpl", target?.containingFile?.name)
    }

    fun testRenameVariable() {
        val list = myFixture.addFileToProject("pages/list.tpl", "{include 'parts/row.tpl' entry=\$e other=1}")
        val row = myFixture.addFileToProject(
            "pages/parts/row.tpl",
            "{\$entry.title} {\"Item \$entry here\"} {\$entryCount} {foreach \$list as \$x}{\$x}{/foreach}",
        )
        myFixture.configureFromExistingVirtualFile(row.virtualFile)
        val handler = com.smartyplugin.editor.SmartyVariableRenameHandler
        handler.rename(myFixture.file, 3, "item")
        myFixture.checkResult("{\$item.title} {\"Item \$item here\"} {\$entryCount} {foreach \$list as \$x}{\$x}{/foreach}")
        assertEquals("{include 'parts/row.tpl' item=\$e other=1}", list.viewProvider.document!!.text)
    }

    fun testRenameAssignedVariable() {
        myFixture.configureByText("a.tpl", "{assign var=\"total\" value=1}{\$total + 1}{capture assign=total}x{/capture}")
        com.smartyplugin.editor.SmartyVariableRenameHandler.rename(myFixture.file, myFixture.editor.document.text.indexOf("\$total") + 2, "sum")
        myFixture.checkResult("{assign var=\"sum\" value=1}{\$sum + 1}{capture assign=sum}x{/capture}")
    }

    fun testHighlightVariableUsages() {
        myFixture.configureByText("a.tpl", "{assign var='n' value=1}{\$n}{\$nn}{\$n|upper}")
        myFixture.editor.caretModel.moveToOffset(myFixture.editor.document.text.indexOf("\$n}") + 1)
        val handler = com.smartyplugin.editor.SmartyVariableHighlightUsagesFactory()
            .createHighlightUsagesHandler(myFixture.editor, myFixture.file)!!
        handler.highlightUsages()
        val texts = myFixture.editor.markupModel.allHighlighters
            .map { myFixture.editor.document.text.substring(it.startOffset, it.endOffset) }
        assertEquals(texts.toString(), 3, texts.size)
        assertTrue(texts.toString(), texts.all { it == "n" })
    }

    fun testAttributeCompletion() {
        myFixture.configureByText("c.tpl", "{include fi<caret>}")
        myFixture.completeBasic()
        myFixture.checkResult("{include file=<caret>}")
    }

    fun testClosingTagCompletion() {
        myFixture.configureByText("c.tpl", "{foreach \$a as \$b}{if \$b}x{/if}{/fo<caret>")
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings
        assertNotNull(items)
        assertEquals("the open block comes first", "foreach", items!![0])
        myFixture.finishLookup(Lookup.NORMAL_SELECT_CHAR)
        assertText("{foreach \$a as \$b}{if \$b}x{/if}{/foreach}<caret>")
    }

    fun testSmartyPropertyCompletion() {
        myFixture.configureByText("c.tpl", "{\$smarty.<caret>}")
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings
        assertNotNull(items)
        assertTrue(items!!.contains("now"))
        assertTrue(items.contains("capture"))
    }

    private fun completionAt(text: String): List<String> {
        myFixture.configureByText("names.tpl", text)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty().sorted()
    }

    fun testSmartyPropertyNames() {
        val tags = $$"""
            {capture name="content"}x{/capture}{capture 'footer'}y{/capture}{capture assign=z}z{/capture}
            {foreach $list as $row name=rows}{/foreach}{foreach from=$a item=b name='cells'}{/foreach}
            {section name=i loop=$list}{/section}{section 'j' $list}{/section}
            """.trimIndent()
        assertEquals(listOf("content", "default", "footer"), completionAt(tags + "{\$smarty.capture.<caret>}"))
        assertEquals(listOf("cells", "rows"), completionAt(tags + "{\$smarty.foreach.<caret>}"))
        assertEquals(listOf("i", "j"), completionAt(tags + "{\$smarty.section.<caret>}"))
        assertTrue(completionAt(tags + "{\$smarty.foreach.rows.<caret>}").containsAll(listOf("first", "iteration", "last")))
        assertTrue(completionAt(tags + "{\$smarty.section.i.<caret>}").containsAll(listOf("index_next", "rownum")))
        assertEquals(listOf("child", "parent"), completionAt("{block name=a}{\$smarty.block.<caret>}{/block}"))
        assertTrue(completionAt("{\$smarty.server.<caret>}").contains("REQUEST_URI"))
        assertEquals(emptyList<String>(), completionAt("{\$other.capture.<caret>}"))
        // closing tags and a name from a variable don't make a "default" capture
        assertEquals(
            listOf("a", "b"),
            completionAt("{capture name=\"a\"}\n{/capture}{capture 'b'}{/capture}{capture name=\$n}{/capture}{\$smarty.capture.<caret>}"),
        )
    }

    private fun gotoTarget(text: String, at: String): String? {
        myFixture.configureByText("goto.tpl", text)
        val offset = text.indexOf(at) + 1
        val target = com.intellij.codeInsight.navigation.actions.GotoDeclarationAction
            .findTargetElement(project, myFixture.editor, offset) ?: return null
        return "${target.text} at ${target.textRange.startOffset}"
    }

    fun testGotoSmartyPropertyNames() {
        val text = $$"""
            {capture name="content"}x{/capture}{capture}y{/capture}
            {foreach $list as $row name=rows}{$smarty.foreach.rows.index}{/foreach}
            {section 'i' $list}{$smarty.section.i.rownum}{/section}
            {$smarty.capture.content}{$smarty.capture.default}{$smarty.capture.missing}
            """.trimIndent()
        assertEquals("\"content\" at ${text.indexOf("\"content\"")}", gotoTarget(text, "content}"))
        assertEquals("capture at ${text.indexOf("{capture}") + 1}", gotoTarget(text, "default}"))
        assertEquals("rows at ${text.indexOf("rows}")}", gotoTarget(text, "rows.index"))
        assertEquals("'i' at ${text.indexOf("'i'")}", gotoTarget(text, ".i.rownum"))
        assertNull(gotoTarget(text, "missing}"))
    }

    fun testGotoSmartyLoopProperties() {
        val text = $$"""
            {foreach $list as $row name=rows}{$smarty.foreach.rows.index}{$smarty.foreach.rows.nope}{/foreach}
            {section 'i' $list}{$smarty.section.i.rownum}{/section}{$smarty.foreach.other.total}
            """.trimIndent()
        assertEquals("foreach at 1", gotoTarget(text, "index}"))
        assertEquals("section at ${text.indexOf("{section") + 1}", gotoTarget(text, "rownum}"))
        assertNull(gotoTarget(text, "nope}"))  // not a property
        assertNull(gotoTarget(text, "total}")) // no such loop
    }

    fun testGotoAtLoopProperties() {
        val text = $$"""
            {foreach $list as $row}{$row@index}{/foreach}
            {foreach from=$list item="it"}{$it@iteration}{/foreach}
            {assign var="x" value=1}{$x@first}{$row@nope}
            """.trimIndent()
        assertEquals("foreach at 1", gotoTarget(text, "index}"))
        assertEquals("foreach at ${text.indexOf("{foreach from") + 1}", gotoTarget(text, "iteration}"))
        assertNull(gotoTarget(text, "first}")) // $x is not a loop item
        assertNull(gotoTarget(text, "nope}"))  // not a property
    }

    fun testLoopPropertyDocumentation() {
        val text = $$"""
            {foreach $list as $row name=rows}{$smarty.foreach.rows.iteration}{$row@key}{/foreach}
            {section 'i' $list}{$smarty.section.i.index_prev}{/section}
            """.trimIndent()
        myFixture.configureByText("doc.tpl", text)
        fun doc(at: String): String {
            myFixture.editor.caretModel.moveToOffset(text.indexOf(at) + 1)
            val element = com.intellij.codeInsight.documentation.DocumentationManager.getInstance(project)
                .findTargetElement(myFixture.editor, myFixture.file) ?: return ""
            return com.intellij.codeInsight.documentation.DocumentationManager.getProviderFromElement(element)
                .generateDoc(element, null).orEmpty()
        }
        val iteration = doc("iteration}")
        assertTrue(iteration, iteration.contains("\$smarty.foreach.rows.iteration") && iteration.contains("starting at 1"))
        val key = doc("key}")
        assertTrue(key, key.contains("\$row@key") && key.contains("The key of the current item"))
        val prev = doc("index_prev}")
        assertTrue(prev, prev.contains("-1 on the first iteration") && prev.contains("{section} property"))
    }

    fun testSmartyConfigNames() {
        myFixture.addFileToProject("site.conf", "title = Home\n[footer]\ncopyright = 2026\n")
        assertTrue(completionAt("{config_load 'site.conf' 'footer'}{\$smarty.config.<caret>}").contains("title"))
        // the same details as {#...#}: value, [section], file
        val copyright = myFixture.lookupElements!!.first { it.lookupString == "copyright" }
        val presentation = com.intellij.codeInsight.lookup.LookupElementPresentation.renderElement(copyright)
        assertEquals(" = 2026", presentation.tailText)
        assertEquals("[footer] site.conf", presentation.typeText)
    }

    fun testGotoSmartyConfigNames() {
        myFixture.addFileToProject("site.conf", "title = Home\n[footer]\ncopyright = 2026\n")
        val text = "{config_load 'site.conf' 'footer'}{\$smarty.config.copyright}{\$smarty.config.title}{\$smarty.config.missing}"
        fun target(at: String): String? {
            myFixture.configureByText("goto.tpl", text)
            val target = com.intellij.codeInsight.navigation.actions.GotoDeclarationAction
                .findTargetElement(project, myFixture.editor, text.indexOf(at) + 1) ?: return null
            return "${target.containingFile.name} at ${target.textRange.startOffset}"
        }
        assertEquals("site.conf at 22", target("copyright}"))
        assertEquals("site.conf at 0", target("title}"))
        assertNull(target("missing}"))
    }

    // ------------------------------------------------------------ typing

    fun testClosingBraceInsertsEndTag() {
        myFixture.configureByText("t.tpl", "<p>{foreach \$a as \$b<caret></p>")
        myFixture.type('}')
        myFixture.checkResult("<p>{foreach \$a as \$b}<caret>{/foreach}</p>")
    }

    fun testClosingBraceOnInlineTagDoesNothing() {
        myFixture.configureByText("t.tpl", "{include file='a.tpl'<caret>")
        myFixture.type('}')
        myFixture.checkResult("{include file='a.tpl'}<caret>")
    }

    fun testSlashCompletesInnermostBlock() {
        myFixture.configureByText("t.tpl", "{if \$a}\n  {foreach \$l as \$i}\n    x\n  {<caret>\n{/if}")
        myFixture.type('/')
        assertText("{if \$a}\n  {foreach \$l as \$i}\n    x\n  {/foreach}<caret>\n{/if}")
    }

    fun testSlashDoesNothingWhenEverythingIsClosed() {
        myFixture.configureByText("t.tpl", "{if \$a}x{/if}{<caret>")
        myFixture.type('/')
        myFixture.checkResult("{if \$a}x{/if}{/<caret>")
    }

    fun testEnterBetweenTags() {
        myFixture.configureByText("t.tpl", "{if \$a}<caret>{/if}")
        myFixture.type('\n')
        assertText("{if \$a}\n    <caret>\n{/if}")
    }

    fun testCommentLine() {
        myFixture.configureByText("t.tpl", "{\$a<caret>}")
        myFixture.performEditorAction("CommentByBlockComment")
        val text = myFixture.editor.document.text
        assertTrue(text, text.contains("{*") && text.contains("*}"))
    }

    private fun assertText(expectedWithCaret: String) {
        val text = myFixture.editor.document.text
        val caret = myFixture.editor.caretModel.offset
        assertEquals(expectedWithCaret, text.substring(0, caret) + "<caret>" + text.substring(caret))
    }

    // ------------------------------------------------------------ navigation

    /** Strings in print tags have no tag name; asking them for references (Find Usages does) must not fail. */
    fun testStringsInPrintTagsHaveNoReferences() {
        myFixture.configureByText(
            "_form.tpl",
            $$"""
                {use class="yii\bootstrap5\ActiveForm" type="block"}
                {ActiveForm assign="form" id="wedoConnectionForm"}
                    {$form->field($model, 'token', [
                        'options' => [
                            'class' => ['col-12', 'col-lg-6']
                        ]
                    ])->textInput()}
                    {'Icon'|t:'app'}
                {/ActiveForm}
                """.trimIndent() + "\n",
        )
        val smarty = myFixture.file.viewProvider.getPsi(SmartyLanguage)
        val strings = PsiTreeUtil.findChildrenOfType(smarty, SmartyStringLiteral::class.java)
        assertTrue(strings.size > 5)
        for (s in strings) {
            assertFalse(s.text, s.isTemplatePath())
            assertEquals(s.text, 0, s.references.size)
        }
    }

    fun testIncludeResolvesRelativeToTemplateRoots() {
        myFixture.addFileToProject("views/layouts/main.tpl", "<html>{block name=\"body\"}{/block}</html>")
        val page = myFixture.addFileToProject("views/site/index.tpl", "{extends file=\"layouts/main.tpl\"}")
        myFixture.configureFromExistingVirtualFile(page.virtualFile)
        val smarty = myFixture.file.viewProvider.getPsi(SmartyLanguage)
        val strings = PsiTreeUtil.findChildrenOfType(smarty, SmartyStringLiteral::class.java)
        assertEquals(1, strings.size)
        val refs = strings.iterator().next().references
        assertTrue(refs.isNotEmpty())
        val target = refs[refs.size - 1].resolve()
        assertNotNull("include path should resolve", target)
        assertEquals("main.tpl", (target as PsiFile).name)
    }
}

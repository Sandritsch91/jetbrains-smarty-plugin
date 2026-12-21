package com.smartyplugin

import com.intellij.codeInsight.lookup.LookupElementPresentation
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess
import com.intellij.testFramework.IndexingTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.smartyplugin.editor.SmartyPhpModifierInspection
import com.smartyplugin.lang.SmartyPlugins
import com.smartyplugin.lang.SmartySettings
import com.smartyplugin.lang.SmartyVersion

/** PHP functions as modifiers: accepted by Smarty 3 and 4, deprecated since 4.3, unknown to Smarty 5. */
class SmartyPhpModifiersTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        myFixture.enableInspections(SmartyPhpModifierInspection())
        myFixture.addFileToProject(
            "functions.php",
            $$"""
            <?php
            function shop_price($value, $currency, $digits = 2) { return $value; }
            function shop_plain($value) { return $value; }
            function shop_nothing() { return 1; }
            """.trimIndent(),
        )
        myFixture.addFileToProject("other.php", "<?php\nnamespace Shop;\nfunction shop_hidden(\$value) { return \$value; }\n")
    }

    override fun tearDown() {
        try {
            SmartySettings.getInstance(project).setSmartyVersion(null)
        } finally {
            super.tearDown()
        }
    }

    private fun smarty(major: Int, minor: Int) =
        SmartySettings.getInstance(project).setSmartyVersion(SmartyVersion(major, minor))

    /** The names offered for "|shop_", a "-" before those that are struck out. */
    private fun offered(prefix: String = "shop_"): List<String> {
        myFixture.configureByText("c.tpl", "{\$x|$prefix<caret>}")
        myFixture.completeBasic()
        return myFixture.lookupElements.orEmpty().map {
            (if (LookupElementPresentation.renderElement(it).isStrikeout) "-" else "") + it.lookupString
        }.sorted()
    }

    private fun warnings(text: String): List<String> {
        myFixture.configureByText("w.tpl", text)
        return myFixture.doHighlighting().mapNotNull { it.description }.filter { "registerPlugin" in it }
    }

    private fun deprecated(name: String) =
        "PHP function '$name' as a modifier is deprecated since Smarty 4.3: register it with registerPlugin()"

    private fun rejected(name: String) =
        "Smarty 5 does not accept the PHP function '$name' as a modifier: register it with registerPlugin()"

    fun testAcceptedBySmarty3And4() {
        for (version in listOf(null, SmartyVersion(3, 1), SmartyVersion(4, 2))) {
            SmartySettings.getInstance(project).setSmartyVersion(version)
            // not the function without parameters, nor the one in a namespace
            assertEquals("$version", listOf("shop_plain", "shop_price"), offered())
            assertEquals("$version", emptyList<String>(), warnings("{\$x|shop_plain|upper}"))
        }
    }

    fun testParametersInCompletion() {
        smarty(4, 0)
        offered()
        val price = myFixture.lookupElements!!.first { it.lookupString == "shop_price" }
        assertEquals(" currency:digits", LookupElementPresentation.renderElement(price).tailText)
    }

    fun testDeprecatedSinceSmarty43() {
        smarty(4, 3)
        assertEquals(listOf("-shop_plain", "-shop_price"), offered())
        assertEquals(listOf(deprecated("shop_plain")), warnings("{\$x|shop_plain|upper|substr:1|in_array:\$y|nobody_knows}"))
    }

    fun testUnknownToSmarty5() {
        smarty(5, 0)
        assertEquals(emptyList<String>(), offered())
        assertEquals(listOf(rejected("shop_plain")), warnings("{\$x|shop_plain|upper|substr:1|join:','|nobody_knows}"))
        val all = offered("")
        assertTrue("$all", "raw" in all && "trim" !in all)
    }

    fun testSmarty5ModifiersAreNotOfferedForSmarty4() {
        smarty(4, 5)
        val all = offered("")
        assertTrue("$all", "raw" !in all && "substr" in all && "-trim" in all)
    }

    fun testRegisteredFunctionIsFine() {
        myFixture.addFileToProject("setup.php", "<?php\n\$smarty->registerPlugin('modifier', 'shop_plain', 'shop_plain');\n")
        smarty(4, 3)
        assertEquals(listOf("-shop_price", "shop_plain"), offered())
        smarty(5, 0)
        assertEquals(listOf(rejected("shop_price")), warnings("{\$x|shop_plain|shop_price:'EUR'}"))
    }

    private fun checkNothingIsReported(php: String) {
        myFixture.addFileToProject("setup.php", "<?php\n$php\n")
        for (minorOf in listOf(SmartyVersion(4, 3), SmartyVersion(5, 0))) {
            SmartySettings.getInstance(project).setSmartyVersion(minorOf)
            assertEquals("$minorOf", emptyList<String>(), warnings("{\$x|shop_plain}"))
            assertEquals("$minorOf", listOf("shop_plain", "shop_price"), offered())
        }
    }

    fun testRegisteredInALoop() = checkNothingIsReported(
        "foreach (['shop_plain', 'shop_price'] as \$name) { \$smarty->registerPlugin('modifier', \$name, \$name); }",
    )

    fun testDefaultPluginHandler() = checkNothingIsReported("\$smarty->registerDefaultPluginHandler('find_plugin');")

    fun testExtensionClass() = checkNothingIsReported(
        "class ShopExtension { public function getModifierCallback(string \$name) { return \$name; } }",
    )

    /** Tags registered under a variable name (Yii's widgets) say nothing about modifiers; nor does Smarty itself. */
    fun testUnrelatedRegistrationsDoNotSilenceTheWarning() {
        myFixture.addFileToProject("setup.php", "<?php\nforeach (\$tags as \$t) { \$smarty->registerPlugin('block', \$t, \$t); }\n")
        myFixture.addFileToProject(
            "vendor/smarty/smarty/src/Ext.php",
            "<?php\nclass Ext { public function getModifierCallback(\$n) { return null; } }\n",
        )
        smarty(4, 3)
        assertEquals(listOf(deprecated("shop_plain")), warnings("{\$x|shop_plain}"))
    }

    /** A function of PHP itself; the test IDE has no PHP stubs, so it is declared here. */
    fun testFunctionsOfPhp() {
        myFixture.addFileToProject("stubs/standard.php", "<?php\nfunction md5(string \$string, bool \$binary = false): string {}\nfunction md5_file(string \$filename) {}\n")
        smarty(4, 0)
        assertTrue("${offered("md")}", "md5" in offered("md"))
        smarty(4, 3)
        assertTrue("${offered("md")}", "-md5" in offered("md"))
        assertEquals(listOf(deprecated("md5")), warnings("{\$x|md5}"))
        smarty(5, 0)
        assertTrue("${offered("md")}", offered("md").none { it.endsWith("md5") })
        assertEquals(listOf(rejected("md5")), warnings("{\$x|md5}"))
    }

    /** These are PHP functions too, but Smarty 5 has modifiers of its own with these names. */
    fun testSmarty5sOwnModifiersAreFine() {
        smarty(5, 0)
        assertEquals(
            emptyList<String>(),
            warnings(
                "{\$x|count}{\$x|in_array:\$y}{\$x|is_array}{\$x|json_encode}{','|implode:\$x}{','|explode:\$x}{\$x|join:','}" +
                    "{\$x|strlen}{\$x|nl2br}{\$x|number_format}{\$x|round}{\$x|str_repeat:2}{\$x|substr:1}{\$x|strip_tags}{\$x|wordwrap:9}",
            ),
        )
    }

    /** From a library (vendor/) the modifiers count, its tags are left alone. */
    fun testRegisteredInALibrary() {
        val library = FileUtil.createTempDirectory("smartylib", null, true)
        library.resolve("Setup.php").writeText(
            "<?php\n\$smarty->registerPlugin('modifier', 'shop_plain', 'shop_plain');\n" +
                "\$smarty->registerPlugin('function', 'shop_tag', 'shop_plain');\n",
        )
        VfsRootAccess.allowRootAccess(testRootDisposable, library.path)
        val root = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(library)!!
        ModuleRootModificationUtil.addModuleLibrary(module, "smartylib", listOf(root.url), emptyList())
        try {
            IndexingTestUtil.waitUntilIndexesAreReady(project)
            assertEquals(listOf("shop_plain"), SmartyPlugins.all(project).map { it.name })
            smarty(5, 0)
            assertEquals(listOf(rejected("shop_price")), warnings("{\$x|shop_plain|shop_price:'EUR'}"))
        } finally {
            ModuleRootModificationUtil.updateModel(module) { model ->
                model.moduleLibraryTable.getLibraryByName("smartylib")?.let { model.moduleLibraryTable.removeLibrary(it) }
            }
        }
    }
}

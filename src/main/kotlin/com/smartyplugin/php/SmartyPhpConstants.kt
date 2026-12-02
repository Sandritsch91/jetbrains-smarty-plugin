package com.smartyplugin.php

import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.PrioritizedLookupElement
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.icons.AllIcons
import com.intellij.openapi.project.Project
import com.intellij.psi.search.GlobalSearchScope
import com.jetbrains.php.PhpIndex
import com.jetbrains.php.lang.psi.elements.Constant

/**
 * `{$smarty.const.APP_VERSION}`: Smarty compiles it to PHP's `constant('APP_VERSION')`, so it reaches constants of
 * the global namespace only, from `define()` or `const` outside of a namespace.
 */
object SmartyPhpConstants {

    fun complete(project: Project, rs: CompletionResultSet) {
        val index = PhpIndex.getInstance(project)
        val projectScope = GlobalSearchScope.projectScope(project)
        for (name in index.getAllConstantNames(rs.prefixMatcher)) {
            val constant = index.getConstantsByName(name).firstOrNull { isGlobal(it) } ?: continue
            val file = constant.containingFile?.virtualFile
            val inProject = file != null && projectScope.contains(file)
            val value = constant.value?.text?.take(40)
            rs.addElement(
                PrioritizedLookupElement.withPriority(
                    LookupElementBuilder.create(constant, name)
                        .withIcon(AllIcons.Nodes.Constant)
                        .withTailText(value?.let { " = $it" }, true)
                        .withTypeText(constant.containingFile?.name, true),
                    // the project's own constants before the thousands of the PHP runtime
                    if (inProject) 1.0 else 0.0,
                ),
            )
        }
    }

    fun resolve(project: Project, name: String): List<Constant> =
        PhpIndex.getInstance(project).getConstantsByFQN("\\" + name).filter { isGlobal(it) }

    private fun isGlobal(constant: Constant): Boolean = constant.namespaceName == "\\"
}

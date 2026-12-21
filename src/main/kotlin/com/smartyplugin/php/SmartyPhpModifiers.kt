package com.smartyplugin.php

import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.PrioritizedLookupElement
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.icons.AllIcons
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.jetbrains.php.PhpIndex
import com.jetbrains.php.lang.psi.elements.Function
import com.smartyplugin.lang.SmartyPhpFunctionModifiers
import com.smartyplugin.lang.SmartyPlugins
import com.smartyplugin.lang.SmartyTags
import com.smartyplugin.lang.SmartyVersion

/** `{$name|md5}`: PHP functions as modifiers, where the project's Smarty version accepts them. */
object SmartyPhpModifiers {

    fun complete(project: Project, rs: CompletionResultSet) {
        if (!SmartyPhpFunctionModifiers.areAccepted(project)) return
        if (rs.prefixMatcher.prefix.isEmpty()) {
            // not the thousands of PHP functions right after "|": they join in with the first letter
            rs.restartCompletionOnAnyPrefixChange()
            return
        }
        val listed = SmartyTags.modifiersFor(SmartyVersion.of(project)).mapTo(HashSet()) { it.name }
        SmartyPlugins.modifiers(project).mapTo(listed) { it.name }
        val index = PhpIndex.getInstance(project)
        for (name in index.getAllFunctionNames(rs.prefixMatcher)) {
            ProgressManager.checkCanceled()
            if (name in listed || name.startsWith("smarty_")) continue
            val function = global(index, name) ?: continue
            if (function.parameters.isEmpty()) continue // the value is passed as the first argument
            val parameters = function.parameters.drop(1).joinToString(":") { it.name }
            rs.addElement(
                PrioritizedLookupElement.withPriority(
                    LookupElementBuilder.create(function, name)
                        .withIcon(AllIcons.Nodes.Function)
                        .withTailText(if (parameters.isEmpty()) null else " $parameters", true)
                        .withTypeText("PHP", true)
                        .withStrikeoutness(SmartyPhpFunctionModifiers.isDeprecated(project, name)),
                    -2.0,
                ),
            )
        }
    }

    /** The function of that name in the global namespace: a modifier cannot name another one. */
    fun global(index: PhpIndex, name: String): Function? = index.getFunctionsByFQN("\\" + name).firstOrNull()
}

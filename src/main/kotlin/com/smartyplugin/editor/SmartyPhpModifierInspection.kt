package com.smartyplugin.editor

import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.smartyplugin.lang.SmartyPhpFunctionModifiers
import com.smartyplugin.lexer.SmartyTokenTypes.MODIFIER_NAME
import com.smartyplugin.psi.SmartyPsiUtil

/** `{$name|md5}` with an unregistered PHP function: deprecated since Smarty 4.3, an error in Smarty 5. */
class SmartyPhpModifierInspection : LocalInspectionTool() {
    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor = object : PsiElementVisitor() {
        override fun visitElement(element: PsiElement) {
            if (!SmartyPsiUtil.isType(element, MODIFIER_NAME)) return
            val problem = SmartyPhpFunctionModifiers.problem(element.project, element.text) ?: return
            val deprecated = SmartyPhpFunctionModifiers.isDeprecated(element.project, element.text)
            holder.registerProblem(
                element, problem,
                if (deprecated) ProblemHighlightType.LIKE_DEPRECATED else ProblemHighlightType.WARNING,
            )
        }
    }
}

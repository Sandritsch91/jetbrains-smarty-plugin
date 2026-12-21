package com.smartyplugin.lang

import com.intellij.openapi.project.Project

/**
 * PHP functions as modifiers (`{$name|md5}`) without `registerPlugin()`: Smarty 3 and 4 accept them, since 4.3 with a
 * deprecation notice; for Smarty 5 they are unknown modifiers.
 */
object SmartyPhpFunctionModifiers {
    /** Smarty 4 calls these without the notice. */
    private val WITHOUT_NOTICE = setOf("time", "join", "is_array", "in_array")

    /** Also in Smarty 5 when the project registers modifiers in a way that cannot be read: any may be registered. */
    fun areAccepted(project: Project): Boolean {
        val version = SmartyVersion.of(project)
        return version == null || version < SmartyVersion.SMARTY_5 || SmartyPlugins.hasUnreadableModifiers(project)
    }

    /** Whether Smarty reports the PHP function [name], when it is not registered, as deprecated. */
    fun isDeprecated(project: Project, name: String): Boolean {
        val version = SmartyVersion.of(project) ?: return false
        return version >= SmartyVersion.PHP_MODIFIERS_DEPRECATED && version < SmartyVersion.SMARTY_5 &&
            name !in WITHOUT_NOTICE && !SmartyPlugins.hasUnreadableModifiers(project)
    }

    /** What is wrong with the modifier [name] in the project's Smarty version; null when nothing is, or it is unknown. */
    fun problem(project: Project, name: String): String? {
        val version = SmartyVersion.of(project) ?: return null
        if (version < SmartyVersion.PHP_MODIFIERS_DEPRECATED) return null
        if (SmartyTags.modifiersFor(version).any { it.name == name && it.source != SmartyTags.PHP }) return null
        if (SmartyPlugins.findModifier(project, name).isNotEmpty() || !SmartyPlugins.isPhpFunction(project, name)) return null
        return when {
            isDeprecated(project, name) ->
                "PHP function '$name' as a modifier is deprecated since Smarty 4.3: register it with registerPlugin()"
            !areAccepted(project) ->
                "Smarty 5 does not accept the PHP function '$name' as a modifier: register it with registerPlugin()"
            else -> null
        }
    }
}

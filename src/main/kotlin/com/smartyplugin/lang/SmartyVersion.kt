package com.smartyplugin.lang

import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootModificationTracker
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager

/**
 * A Smarty version, as far as the plugin cares: some syntax depends on it (a trailing comma in an array literal is
 * valid since Smarty 5.5).
 */
data class SmartyVersion(val major: Int, val minor: Int) : Comparable<SmartyVersion> {
    override fun compareTo(other: SmartyVersion): Int = compareValuesBy(this, other, { it.major }, { it.minor })

    override fun toString(): String = "$major.$minor"

    companion object {
        /** Trailing commas in array literals: `['a', 'b',]`. */
        @JvmField
        val TRAILING_COMMA_IN_ARRAYS = SmartyVersion(5, 5)

        /** Unregistered PHP functions as modifiers log a deprecation notice. */
        val PHP_MODIFIERS_DEPRECATED = SmartyVersion(4, 3)

        val SMARTY_5 = SmartyVersion(5, 0)

        /** "4.5.1", "v5.5.0", "5.x-dev" ... */
        fun parse(text: String?): SmartyVersion? {
            val m = Regex("""^v?(\d+)(?:\.(\d+))?""").find(text?.trim() ?: return null) ?: return null
            return SmartyVersion(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull() ?: 0)
        }

        /** The version of the project: chosen in the settings, else smarty/smarty in composer.lock, else unknown. */
        fun of(project: Project): SmartyVersion? =
            SmartySettings.getInstance(project).smartyVersion() ?: detected(project)

        /** smarty/smarty in the project's composer.lock files; the oldest when there are several. */
        fun detected(project: Project): SmartyVersion? =
            CachedValuesManager.getManager(project).getCachedValue(project) {
                val files = if (DumbService.isDumb(project)) emptyList()
                else FilenameIndex.getVirtualFilesByName("composer.lock", GlobalSearchScope.projectScope(project)).toList()
                val version = files.mapNotNull { fromLock(it) }.minOrNull()
                val dependencies = ArrayList<Any>(files)
                dependencies.add(VirtualFileManager.VFS_STRUCTURE_MODIFICATIONS)
                dependencies.add(ProjectRootModificationTracker.getInstance(project))
                dependencies.add(DumbService.getInstance(project).modificationTracker)
                CachedValueProvider.Result.create(version, *dependencies.toTypedArray())
            }

        private val SMARTY_PACKAGE = Regex(""""name"\s*:\s*"smarty/smarty"\s*,\s*"version"\s*:\s*"([^"]+)"""")

        private fun fromLock(file: VirtualFile): SmartyVersion? {
            val text = FileDocumentManager.getInstance().getCachedDocument(file)?.text
                ?: runCatching { String(file.contentsToByteArray(), Charsets.UTF_8) }.getOrNull()
                ?: return null
            return parse(SMARTY_PACKAGE.find(text)?.groupValues?.get(1))
        }
    }
}

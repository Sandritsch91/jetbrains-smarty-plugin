package com.smartyplugin.editor

import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.SmartPointerManager
import com.smartyplugin.lexer.SmartyTokenTypes
import com.smartyplugin.parser.SmartyElementTypes.BLOCK
import com.smartyplugin.parser.SmartyElementTypes.MIDDLE_TAG
import com.smartyplugin.psi.SmartyPsiUtil

/** Quick fixes (Alt+Enter) for the structural errors of [SmartyAnnotator]. */
object SmartyTagFixes {
    /** "Missing closing tag {/if}": inserts it on its own line below the content, or behind it in `{if $a}text`. */
    class InsertClosingTag(block: PsiElement, private val closeTag: String) : IntentionAction {
        private val pointer = SmartPointerManager.createPointer(block)

        override fun getText() = "Insert $closeTag"
        override fun getFamilyName() = "Insert closing tag"
        override fun isAvailable(project: Project, editor: Editor?, file: PsiFile?) = pointer.element != null
        override fun startInWriteAction() = true

        override fun invoke(project: Project, editor: Editor?, file: PsiFile?) {
            val block = pointer.element ?: return
            val document = PsiDocumentManager.getInstance(project).getDocument(block.containingFile) ?: return
            val open = SmartyPsiUtil.openTag(block.node)?.textRange ?: return
            val text = document.charsSequence
            var end = block.textRange.endOffset
            // keep trailing line breaks of the block after the inserted tag
            while (end > open.endOffset && text[end - 1].isWhitespace()) end--

            val openLineEnd = document.getLineEndOffset(document.getLineNumber(open.endOffset))
            if (end == open.endOffset || !isBlank(text, open.endOffset, openLineEnd)) {
                document.insertString(end, closeTag) // {if $a}text{/if}
                return
            }
            end = endOfIndentedLines(block, document, open.startOffset, openLineEnd, end)
            val ownLine = isBlank(text, end, document.getLineEndOffset(document.getLineNumber(end)))
            val indent = if (ownLine) "\n" + indentOf(document, document.getLineNumber(open.startOffset)) else ""
            document.insertString(end, indent + closeTag)
        }

        /**
         * An unclosed block reaches to the end of the enclosing one and so includes what follows it. Where its content
         * is indented, it ends before the first line that is not: the end of the line above, otherwise [blockEnd].
         */
        private fun endOfIndentedLines(block: PsiElement, document: Document, start: Int, openLineEnd: Int, blockEnd: Int): Int {
            val text = document.charsSequence
            val indent = indentOf(document, document.getLineNumber(start)).length
            var end = -1
            for (line in document.getLineNumber(openLineEnd) + 1..document.getLineNumber(blockEnd)) {
                val lineEnd = document.getLineEndOffset(line)
                if (isBlank(text, document.getLineStartOffset(line), lineEnd)) continue
                val width = indentOf(document, line).length
                if (width <= indent) {
                    if (end < 0) return blockEnd // the content is not indented at all
                    val first = document.getLineStartOffset(line) + width
                    if (!isMiddleTagOf(block, first) && isContentOf(block, end)) return end
                }
                end = minOf(lineEnd, blockEnd)
            }
            return blockEnd
        }

        /** `{else}` and the like of the block itself. */
        private fun isMiddleTagOf(block: PsiElement, offset: Int): Boolean {
            val tag = block.node.findLeafElementAt(offset - block.textRange.startOffset)?.treeParent
            return SmartyPsiUtil.isType(tag, MIDDLE_TAG) && tag?.treeParent === block.node
        }

        /** The offset is in the text of the block, not in a tag, a comment or a nested block that has its closing tag. */
        private fun isContentOf(block: PsiElement, offset: Int): Boolean {
            val leaf = block.node.findLeafElementAt(offset - block.textRange.startOffset) ?: return false
            if (leaf.elementType !== SmartyTokenTypes.TEMPLATE_TEXT) return false
            var node = leaf.treeParent
            while (node != null && node !== block.node) {
                if (node.elementType === BLOCK && SmartyPsiUtil.closeTag(node) != null) return false
                node = node.treeParent
            }
            return true
        }

        private fun indentOf(document: Document, line: Int): String =
            document.charsSequence.subSequence(document.getLineStartOffset(line), document.getLineEndOffset(line))
                .takeWhile { it == ' ' || it == '\t' }.toString()

        private fun isBlank(text: CharSequence, start: Int, end: Int) = text.subSequence(start, end).isBlank()
    }

    /** "Closing tag {/if} has no matching opening tag": removes it. */
    class RemoveTag(tag: PsiElement) : IntentionAction {
        private val pointer = SmartPointerManager.createPointer(tag)

        override fun getText() = "Remove ${pointer.element?.text ?: "closing tag"}"
        override fun getFamilyName() = "Remove closing tag"
        override fun isAvailable(project: Project, editor: Editor?, file: PsiFile?) = pointer.element != null
        override fun startInWriteAction() = true

        override fun invoke(project: Project, editor: Editor?, file: PsiFile?) {
            val tag = pointer.element ?: return
            val document = PsiDocumentManager.getInstance(project).getDocument(tag.containingFile) ?: return
            document.deleteString(tag.textRange.startOffset, tag.textRange.endOffset)
        }
    }
}

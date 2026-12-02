package com.smartyplugin.lang

import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.UIUtil
import org.jetbrains.annotations.Nls
import javax.swing.JComponent
import javax.swing.JPanel

/** Settings | Languages & Frameworks | Smarty */
class SmartyConfigurable(private val project: Project) : Configurable {
    private var left: JBTextField? = null
    private var right: JBTextField? = null
    private var version: ComboBox<VersionChoice>? = null

    /** An entry of the version list; [version] null: detect it from composer.lock. */
    private class VersionChoice(val version: SmartyVersion?, val label: String) {
        override fun toString(): String = label // shown by the combo box
    }

    private val choices = listOf(
        VersionChoice(null, "Detect from composer.lock"),
        VersionChoice(SmartyVersion(3, 0), "Smarty 3"),
        VersionChoice(SmartyVersion(4, 0), "Smarty 4"),
        VersionChoice(SmartyVersion(5, 0), "Smarty 5.0 – 5.4"),
        VersionChoice(SmartyVersion(5, 5), "Smarty 5.5 or later"),
    )

    override fun getDisplayName(): @Nls String = "Smarty"

    override fun createComponent(): JComponent {
        val l = JBTextField(8)
        val r = JBTextField(8)
        left = l
        right = r
        val hint = small("Smarty's left_delimiter and right_delimiter. Comments use them too, e.g. {{* ... *}}.")
        val v = ComboBox(choices.toTypedArray())
        version = v
        val detected = SmartyVersion.detected(project)
        val versionHint = small(
            (if (detected != null) "Found Smarty $detected in composer.lock. " else "No smarty/smarty in composer.lock. ") +
                "Some checks depend on the version, e.g. trailing commas in arrays (Smarty 5.5)."
        )
        reset()
        return FormBuilder.createFormBuilder()
            .addLabeledComponent("Left delimiter:", l)
            .addLabeledComponent("Right delimiter:", r)
            .addComponent(hint)
            .addLabeledComponent("Smarty version:", v)
            .addComponent(versionHint)
            .addComponentFillVertically(JPanel(), 0)
            .panel
    }

    private fun small(text: String): JBLabel {
        val label = JBLabel(text)
        label.componentStyle = UIUtil.ComponentStyle.SMALL
        label.fontColor = UIUtil.FontColor.BRIGHTER
        return label
    }

    private fun selectedVersion(): SmartyVersion? = (version?.selectedItem as? VersionChoice)?.version

    override fun isModified(): Boolean {
        val settings = SmartySettings.getInstance(project)
        return current() != settings.delimiters() || selectedVersion() != choiceFor(settings.smartyVersion()).version
    }

    @Throws(ConfigurationException::class)
    override fun apply() {
        val l = left?.text.orEmpty()
        val r = right?.text.orEmpty()
        if (l.isEmpty() || r.isEmpty()) throw ConfigurationException("Both delimiters are required.")
        if (l.trim(Character::isWhitespace) != l || r.trim(Character::isWhitespace) != r) {
            throw ConfigurationException("Delimiters must not start or end with whitespace.")
        }
        val settings = SmartySettings.getInstance(project)
        settings.setDelimiters(SmartyDelimiters(l, r))
        settings.setSmartyVersion(selectedVersion())
    }

    override fun reset() {
        val settings = SmartySettings.getInstance(project)
        val d = settings.delimiters()
        left?.text = d.left
        right?.text = d.right
        version?.selectedItem = choiceFor(settings.smartyVersion())
    }

    /** The entry a version falls under: also a version written by hand into smarty.xml ("4.3"). */
    private fun choiceFor(chosen: SmartyVersion?): VersionChoice =
        choices.lastOrNull { it.version != null && chosen != null && it.version <= chosen } ?: choices[0]

    private fun current(): SmartyDelimiters {
        val l = left?.text.orEmpty()
        val r = right?.text.orEmpty()
        return if (l.isEmpty() || r.isEmpty()) SmartyDelimiters(" ", " ") else SmartyDelimiters(l, r)
    }
}

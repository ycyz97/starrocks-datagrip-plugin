package com.github.ycyz.starrocks.datagrip.settings

import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.FormBuilder
import javax.swing.JComponent
import javax.swing.JPanel

class StarRocksConfigurable : SearchableConfigurable {
    private var panel: JPanel? = null
    private var completionLogging: JBCheckBox? = null

    override fun getId(): String = "settings.starrocks"
    override fun getDisplayName(): String = "StarRocks"

    override fun createComponent(): JComponent {
        panel?.let { return it }
        val checkbox = JBCheckBox("Enable completion diagnostic logging")
        completionLogging = checkbox
        reset()
        return FormBuilder.createFormBuilder()
            .addComponent(JBLabel("Diagnostics"))
            .addComponent(checkbox)
            .addComponent(JBLabel("Writes diagnostic events to the IDE log. Turn off after troubleshooting."))
            .addComponentFillVertically(JPanel(), 0)
            .panel.also { panel = it }
    }

    override fun isModified(): Boolean = completionLogging?.let {
        it.isSelected != StarRocksSettings.getInstance().completionDiagnosticsEnabled
    } ?: false

    override fun apply() {
        completionLogging?.let { StarRocksSettings.getInstance().completionDiagnosticsEnabled = it.isSelected }
    }

    override fun reset() {
        completionLogging?.isSelected = StarRocksSettings.getInstance().completionDiagnosticsEnabled
    }

    override fun disposeUIResources() {
        completionLogging = null
        panel = null
    }
}

package com.github.ycyz.starrocks.datagrip.settings

import com.intellij.l10n.LocalizationUtil
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.FormBuilder
import java.util.ResourceBundle
import javax.swing.JComponent
import javax.swing.JPanel

class StarRocksConfigurable : SearchableConfigurable {
    private var panel: JPanel? = null
    private var diagnosticLogging: JBCheckBox? = null

    override fun getId(): String = "settings.starrocks"
    override fun getDisplayName(): String = "StarRocks"

    override fun createComponent(): JComponent {
        panel?.let { return it }
        val messages = ResourceBundle.getBundle(
            "messages.StarRocksSettingsBundle",
            LocalizationUtil.getLocale(),
            javaClass.classLoader,
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES),
        )
        val checkbox = JBCheckBox(messages.getString("settings.diagnostics.enable"))
        diagnosticLogging = checkbox
        reset()
        return FormBuilder.createFormBuilder()
            .addComponent(JBLabel(messages.getString("settings.diagnostics.title")))
            .addComponent(checkbox)
            .addComponent(JBLabel(messages.getString("settings.diagnostics.description")))
            .addComponentFillVertically(JPanel(), 0)
            .panel.also { panel = it }
    }

    override fun isModified(): Boolean = diagnosticLogging?.let {
        it.isSelected != StarRocksSettings.getInstance().completionDiagnosticsEnabled
    } ?: false

    override fun apply() {
        diagnosticLogging?.let { StarRocksSettings.getInstance().completionDiagnosticsEnabled = it.isSelected }
    }

    override fun reset() {
        diagnosticLogging?.isSelected = StarRocksSettings.getInstance().completionDiagnosticsEnabled
    }

    override fun disposeUIResources() {
        diagnosticLogging = null
        panel = null
    }
}

package com.github.ycyz.starrocks.datagrip.settings

import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Category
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
    private val checkboxes = linkedMapOf<Category, JBCheckBox>()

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
        val form = FormBuilder.createFormBuilder()
            .addComponent(JBLabel(messages.getString("settings.diagnostics.title")))
            .addComponent(JBLabel(messages.getString("settings.diagnostics.description")))
        for (category in Category.entries) {
            val checkbox = JBCheckBox(messages.getString("settings.diagnostics.${category.id}"))
            checkboxes[category] = checkbox
            form.addComponent(checkbox)
        }
        reset()
        return form
            .addComponentFillVertically(JPanel(), 0)
            .panel.also { panel = it }
    }

    private fun selection(): Set<Category> = checkboxes.filterValues { it.isSelected }.keys

    override fun isModified(): Boolean =
        checkboxes.isNotEmpty() && selection() != StarRocksSettings.getInstance().enabledDiagnostics

    override fun apply() {
        if (checkboxes.isNotEmpty()) StarRocksSettings.getInstance().enabledDiagnostics = selection()
    }

    override fun reset() {
        val enabled = StarRocksSettings.getInstance().enabledDiagnostics
        for ((category, checkbox) in checkboxes) {
            checkbox.isSelected = category in enabled
        }
    }

    override fun disposeUIResources() {
        checkboxes.clear()
        panel = null
    }
}

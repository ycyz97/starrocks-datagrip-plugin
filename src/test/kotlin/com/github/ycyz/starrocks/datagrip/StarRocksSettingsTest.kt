package com.github.ycyz.starrocks.datagrip

import com.github.ycyz.starrocks.datagrip.settings.StarRocksConfigurable
import com.github.ycyz.starrocks.datagrip.settings.StarRocksSettings
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.xmlb.XmlSerializer
import java.awt.Container
import javax.swing.JCheckBox

class StarRocksSettingsTest : BasePlatformTestCase() {
    fun testApplyResetAndUnappliedChanges() {
        val settings = StarRocksSettings.getInstance()
        val previous = settings.completionDiagnosticsEnabled
        val configurable = StarRocksConfigurable()
        try {
            settings.completionDiagnosticsEnabled = false
            val component = configurable.createComponent()
            fun checkbox(root: Container): JCheckBox = root.components.filterIsInstance<JCheckBox>().firstOrNull()
                ?: root.components.filterIsInstance<Container>().firstNotNullOf { child ->
                    runCatching { checkbox(child) }.getOrNull()
                }
            val toggle = checkbox(component as Container)
            assertFalse(toggle.isSelected)
            assertFalse(configurable.isModified())
            toggle.isSelected = true
            assertTrue(configurable.isModified())
            assertFalse("Editing must not change live settings before Apply", settings.completionDiagnosticsEnabled)
            configurable.reset()
            assertFalse(toggle.isSelected)
            toggle.isSelected = true
            configurable.apply()
            assertTrue(settings.completionDiagnosticsEnabled)
            assertFalse(configurable.isModified())
            toggle.isSelected = false
            configurable.disposeUIResources()
            assertTrue("Closing without Apply must preserve the applied value", settings.completionDiagnosticsEnabled)
        } finally {
            configurable.disposeUIResources()
            settings.completionDiagnosticsEnabled = previous
        }
    }

    fun testDiagnosticStateRoundTripsThroughXml() {
        val settings = StarRocksSettings()
        assertFalse(settings.completionDiagnosticsEnabled)
        val options = StarRocksSettings.Options().also { it.completionDiagnosticsEnabled = true }
        val restored = XmlSerializer.deserialize(XmlSerializer.serialize(options), StarRocksSettings.Options::class.java)
        settings.loadState(restored)
        assertTrue(settings.completionDiagnosticsEnabled)
        restored.completionDiagnosticsEnabled = false
        assertTrue("Loaded state must not share the caller's mutable options", settings.completionDiagnosticsEnabled)
    }

    fun testSettingsPageIsRegisteredUnderToolsAndReplacesLegacyAction() {
        val page = com.intellij.openapi.extensions.ExtensionPointName
            .create<com.intellij.openapi.options.ConfigurableEP<*>>("com.intellij.applicationConfigurable")
            .extensionList.single { it.id == "settings.starrocks" }
        assertEquals("tools", page.parentId)
        assertTrue(page.createConfigurable() is StarRocksConfigurable)
        assertNull(ActionManager.getInstance().getAction("StarRocks.ToggleCompletionDiagnostics"))
    }
}

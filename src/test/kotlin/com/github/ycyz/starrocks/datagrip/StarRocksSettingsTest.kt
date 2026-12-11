package com.github.ycyz.starrocks.datagrip

import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Area
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Category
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
        val previous = settings.enabledDiagnostics
        val configurable = StarRocksConfigurable()
        try {
            settings.enabledDiagnostics = emptySet()
            val component = configurable.createComponent()
            fun checkboxes(root: Container): List<JCheckBox> = root.components.flatMap {
                when (it) {
                    is JCheckBox -> listOf(it)
                    is Container -> checkboxes(it)
                    else -> emptyList()
                }
            }
            val controls = checkboxes(component as Container)
            assertEquals(Category.entries.size, controls.size)
            assertTrue(controls.none { it.isSelected })
            val toggle = controls[Category.SESSION.ordinal]
            assertFalse(configurable.isModified())
            toggle.isSelected = true
            assertTrue(configurable.isModified())
            assertFalse(StarRocksDiagnostics.enabled(Area.SESSION))
            configurable.reset()
            assertFalse(toggle.isSelected)
            toggle.isSelected = true
            configurable.apply()
            assertEquals(setOf(Category.SESSION), settings.enabledDiagnostics)
            assertTrue(StarRocksDiagnostics.enabled(Area.SESSION))
            assertTrue(Area.entries.filter { it != Area.SESSION }.none { StarRocksDiagnostics.enabled(it) })
            assertFalse(configurable.isModified())
            toggle.isSelected = false
            configurable.disposeUIResources()
            assertTrue("Closing without Apply must preserve the applied value", StarRocksDiagnostics.enabled(Area.SESSION))
        } finally {
            configurable.disposeUIResources()
            settings.enabledDiagnostics = previous
        }
    }

    fun testDiagnosticStateRoundTripsThroughXml() {
        val settings = StarRocksSettings()
        assertTrue(settings.enabledDiagnostics.isEmpty())
        settings.enabledDiagnostics = setOf(Category.SESSION, Category.METADATA)
        val restored = XmlSerializer.deserialize(XmlSerializer.serialize(settings.getState()), StarRocksSettings.Options::class.java)
        settings.loadState(restored)
        assertEquals(setOf(Category.SESSION, Category.METADATA), settings.enabledDiagnostics)
        restored.diagnosticCategories = emptySet()
        assertEquals(setOf(Category.SESSION, Category.METADATA), settings.enabledDiagnostics)
    }

    fun testLegacyCheckboxEnablesOnlyCompletionAfterUpgrade() {
        val settings = StarRocksSettings()
        settings.loadState(StarRocksSettings.Options().also { it.completionDiagnosticsEnabled = true })
        assertEquals(setOf(Category.COMPLETION), settings.enabledDiagnostics)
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

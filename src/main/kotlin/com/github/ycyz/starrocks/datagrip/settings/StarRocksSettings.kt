package com.github.ycyz.starrocks.datagrip.settings

import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Category
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

@Service(Service.Level.APP)
@State(name = "StarRocksSettings", storages = [Storage("starrocks.xml")])
class StarRocksSettings : PersistentStateComponent<StarRocksSettings.Options> {
    class Options {
        var completionDiagnosticsEnabled: Boolean = false
        var diagnosticCategories: Set<String> = emptySet()
    }

    @Volatile
    private var options = Options()

    internal var enabledDiagnostics: Set<Category>
        get() {
            val current = options
            return Category.entries.filterTo(linkedSetOf()) { current.isEnabled(it) }
        }
        set(categories) {
            options = Options().also { updated ->
                // The old checkbox is persisted under this key.
                updated.completionDiagnosticsEnabled = Category.COMPLETION in categories
                updated.diagnosticCategories = categories.filter { it != Category.COMPLETION }
                    .mapTo(linkedSetOf()) { it.id }
            }
        }

    internal fun isEnabled(category: Category): Boolean = options.isEnabled(category)

    private fun Options.isEnabled(category: Category): Boolean =
        if (category == Category.COMPLETION) completionDiagnosticsEnabled else category.id in diagnosticCategories

    override fun getState(): Options = options

    override fun loadState(state: Options) {
        options = Options().also {
            it.completionDiagnosticsEnabled = state.completionDiagnosticsEnabled
            it.diagnosticCategories = state.diagnosticCategories.toSet()
        }
    }

    companion object {
        fun getInstance(): StarRocksSettings = ApplicationManager.getApplication().getService(StarRocksSettings::class.java)
    }
}

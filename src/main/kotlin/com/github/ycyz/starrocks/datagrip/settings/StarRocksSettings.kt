package com.github.ycyz.starrocks.datagrip.settings

import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

@Service(Service.Level.APP)
@State(name = "StarRocksSettings", storages = [Storage("starrocks.xml")])
class StarRocksSettings : PersistentStateComponent<StarRocksSettings.Options> {
    class Options {
        @Volatile
        var completionDiagnosticsEnabled: Boolean = false
    }

    @Volatile
    private var options = Options()

    // Keep the option name so existing installations retain their selection.
    var completionDiagnosticsEnabled: Boolean
        get() = options.completionDiagnosticsEnabled
        set(value) {
            if (options.completionDiagnosticsEnabled == value) return
            options.completionDiagnosticsEnabled = value
            StarRocksDiagnostics.log(StarRocksDiagnostics.Area.COMPLETION, "logging enabled=$value")
        }

    override fun getState(): Options = options

    override fun loadState(state: Options) {
        options = Options().also { it.completionDiagnosticsEnabled = state.completionDiagnosticsEnabled }
    }

    companion object {
        fun getInstance(): StarRocksSettings = ApplicationManager.getApplication().getService(StarRocksSettings::class.java)
    }
}

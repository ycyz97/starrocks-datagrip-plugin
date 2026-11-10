package com.github.ycyz.starrocks.datagrip.diagnostics

import com.github.ycyz.starrocks.datagrip.settings.StarRocksSettings
import com.intellij.openapi.diagnostic.Logger

/** Shared logging and bounded SQL redaction; each diagnostic module owns its context and sampling. */
internal object StarRocksDiagnostics {
    enum class Area(val marker: String) { COMPLETION("SR-COMP") }

    private val logger = Logger.getInstance(StarRocksDiagnostics::class.java)
    private val literals = Regex("""'(?:''|\\.|[^'\\])*(?:'|$)|"(?:""|\\.|[^"\\])*(?:"|$)|/\*[\s\S]*?(?:\*/|$)|--[^\r\n]*""")

    fun enabled(area: Area): Boolean = when (area) {
        Area.COMPLETION -> StarRocksSettings.getInstance().completionDiagnosticsEnabled
    }

    fun log(area: Area, message: String) = logger.info("[${area.marker}] $message")
    fun redact(value: String): String = literals.replace(value, "?").take(260)
}

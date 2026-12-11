package com.github.ycyz.starrocks.datagrip.diagnostics

import com.github.ycyz.starrocks.datagrip.settings.StarRocksSettings
import com.intellij.openapi.diagnostic.Logger
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

/** Shared logging and bounded SQL redaction; each diagnostic module owns its context and sampling. */
internal object StarRocksDiagnostics {
    enum class Area(val marker: String) {
        COMPLETION("SR-COMP"),
        ANALYSIS("SR-ANALYSIS"),
        PARSER("SR-PARSER"),
        METADATA("SR-METADATA"),
        DEFINITION("SR-DDL"),
        EXPLAIN("SR-EXPLAIN"),
        FORMAT("SR-FORMAT"),
        DOCUMENTATION("SR-DOC"),
    }

    private val logger = Logger.getInstance(StarRocksDiagnostics::class.java)
    private val literals = Regex("""'(?:''|\\.|[^'\\])*(?:'|$)|"(?:""|\\.|[^"\\])*(?:"|$)|/\*[\s\S]*?(?:\*/|$)|--[^\r\n]*""")

    @JvmStatic
    fun enabled(): Boolean = StarRocksSettings.getInstance().completionDiagnosticsEnabled

    @JvmStatic
    fun log(area: Area, message: String) = logger.info("[${area.marker}] $message")

    @JvmStatic
    fun elapsedMs(start: Long): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

    @JvmStatic
    fun label(value: String): String = value.take(120).replace('\r', ' ').replace('\n', ' ').replace('\t', ' ')

    inline fun <T> operation(
        area: Area,
        name: String,
        details: () -> String = { "" },
        result: (T) -> String = { "" },
        run: () -> T,
    ): T {
        if (!enabled()) return run()
        val start = System.nanoTime()
        val context = details()
        log(area, "$name status=started $context")
        val value = try {
            run()
        } catch (error: CancellationException) {
            log(area, "$name status=cancelled elapsedMs=${elapsedMs(start)} $context")
            throw error
        } catch (error: Exception) {
            log(area, "$name status=failed elapsedMs=${elapsedMs(start)} exception=${error.javaClass.name} $context")
            throw error
        }
        log(area, "$name status=finished elapsedMs=${elapsedMs(start)} $context ${result(value)}")
        return value
    }

    fun redact(value: String): String = literals.replace(value, "?").take(260)
}

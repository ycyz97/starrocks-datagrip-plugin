package com.github.ycyz.starrocks.datagrip.diagnostics

import com.github.ycyz.starrocks.datagrip.settings.StarRocksSettings
import com.intellij.openapi.diagnostic.Logger
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

/** Shared logging and bounded SQL redaction; each diagnostic module owns its context and sampling. */
internal object StarRocksDiagnostics {
    enum class Category(val id: String) {
        SESSION("session"),
        ANALYSIS("analysis"),
        COMPLETION("completion"),
        METADATA("metadata"),
        DOCUMENTATION("documentation"),
        EXPLAIN("explain"),
        FORMAT("format"),
    }

    enum class Area(val marker: String, val category: Category) {
        SESSION("SR-SESSION", Category.SESSION),
        COMPLETION("SR-COMP", Category.COMPLETION),
        ANALYSIS("SR-ANALYSIS", Category.ANALYSIS),
        PARSER("SR-PARSER", Category.ANALYSIS),
        METADATA("SR-METADATA", Category.METADATA),
        DEFINITION("SR-DDL", Category.DOCUMENTATION),
        EXPLAIN("SR-EXPLAIN", Category.EXPLAIN),
        FORMAT("SR-FORMAT", Category.FORMAT),
        DOCUMENTATION("SR-DOC", Category.DOCUMENTATION),
    }

    private val logger = Logger.getInstance(StarRocksDiagnostics::class.java)
    private val literals = Regex("""'(?:''|\\.|[^'\\])*(?:'|$)|"(?:""|\\.|[^"\\])*(?:"|$)|/\*[\s\S]*?(?:\*/|$)|--[^\r\n]*""")

    @JvmStatic
    fun enabled(area: Area): Boolean = StarRocksSettings.getInstance().isEnabled(area.category)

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
        if (!enabled(area)) return run()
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

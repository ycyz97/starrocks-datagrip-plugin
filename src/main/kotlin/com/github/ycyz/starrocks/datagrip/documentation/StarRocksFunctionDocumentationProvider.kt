package com.github.ycyz.starrocks.datagrip.documentation

import com.github.ycyz.starrocks.datagrip.database.StarRocksDbms
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Area.DOCUMENTATION
import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.intellij.lang.documentation.DocumentationProvider
import com.intellij.l10n.LocalizationUtil
import com.intellij.psi.PsiElement
import com.intellij.sql.dialects.BuiltinFunction
import com.intellij.sql.symbols.DasSymbolUtil
import java.util.Locale

/** Localize built-ins only; the SQL provider continues to handle all other documentation. */
class StarRocksFunctionDocumentationProvider(
    private val locale: () -> Locale = { LocalizationUtil.getLocale() }
) : DocumentationProvider {
    override fun generateDoc(element: PsiElement, originalElement: PsiElement?): String? {
        if (locale().language != "zh") return null
        val function = DasSymbolUtil.getOrResolveSymbol(element)?.dasObject as? BuiltinFunction ?: return null
        if (function.dbms != StarRocksDbms.INSTANCE) return null
        return StarRocksDiagnostics.operation(
            DOCUMENTATION, "localizedFunction",
            details = { "function=${StarRocksDiagnostics.label(function.name)}" },
            result = { "found=${it != null}" },
        ) { localizedDocumentation(function.name) }
    }

    companion object {
        internal fun localizedDocumentation(name: String): String? {
            val normalized = name.lowercase(Locale.ROOT)
            if (!normalized.matches(Regex("[a-z][a-z0-9_]*"))) return null
            // Keep the platform help archive and English fallback intact.
            val resource = StarRocksDialect::class.java.getResourceAsStream("/help/zh/functions/$normalized.html")
                ?: return null
            return resource.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }
}

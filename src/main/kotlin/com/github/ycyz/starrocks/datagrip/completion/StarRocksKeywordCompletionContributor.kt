package com.github.ycyz.starrocks.datagrip.completion

import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionResult
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.codeInsight.lookup.LookupElementPresentation
import com.intellij.openapi.project.DumbAware
import com.intellij.sql.psi.SqlCompositeElementTypes
import com.intellij.sql.psi.impl.SqlImplUtil
import java.util.Locale

/** Expand only keyword candidates already accepted by the platform's SQL context. */
class StarRocksKeywordCompletionContributor : CompletionContributor(), DumbAware {
    override fun fillCompletionVariants(parameters: CompletionParameters, result: CompletionResultSet) {
        if (SqlImplUtil.getSqlDialectSafe(parameters.originalFile) != StarRocksDialect.INSTANCE) return
        result.runRemainingContributors(parameters) { candidate ->
            val element = candidate.lookupElement
            val keyword = element.lookupString
            val suffix = mandatorySuffixes[keyword.uppercase(Locale.ROOT)] ?: if (
                keyword.equals("PARTITION", ignoreCase = true) &&
                generateSequence(parameters.position) { it.parent }.any { it.node?.elementType in partitionByContexts }
            ) "BY" else null
            if (suffix == null || element.`object` !is String) {
                result.passResult(candidate)
                return@runRemainingContributors
            }
            val presentation = LookupElementPresentation()
            element.renderElement(presentation)
            // SQL keyword lookups are bold strings. Symbols, functions and snippets
            // must retain their own insertion handlers, even when their names match.
            if (!presentation.isItemTextBold) {
                result.passResult(candidate)
            } else {
                val tail = if (keyword == keyword.lowercase(Locale.ROOT)) suffix.lowercase(Locale.ROOT) else suffix
                val phrase = "$keyword $tail"
                val expanded = LookupElementBuilder.create(phrase)
                    .withCaseSensitivity(element.isCaseSensitive)
                    .withBoldness(true)
                    .withInsertHandler { context, _ ->
                        // Completing before an existing BY/KEY/NULLS must not duplicate it.
                        val following = context.document.charsSequence.subSequence(
                            context.tailOffset, context.document.textLength
                        )
                        val existing = Regex("(?i)^\\s+${Regex.escape(tail)}\\b").find(following)
                        if (existing != null) {
                            context.document.deleteString(context.tailOffset, context.tailOffset + existing.value.length)
                        }
                        val end = context.tailOffset
                        if (end == context.document.textLength || !context.document.charsSequence[end].isWhitespace()) {
                            context.document.insertString(end, " ")
                        }
                        context.tailOffset = end + 1
                        context.editor.caretModel.moveToOffset(context.tailOffset)
                        if (context.completionChar == ' ') context.setAddCompletionChar(false)
                    }
                CompletionResult.wrap(expanded, candidate.prefixMatcher, candidate.sorter)?.let(result::passResult)
            }
        }
    }

    companion object {
        // PARTITION, IF, NOT, LEFT, etc. have alternative continuations; do not
        // turn those ambiguous prefixes into a single mandatory phrase.
        private val mandatorySuffixes = mapOf(
            "GROUP" to "BY",
            "ORDER" to "BY",
            "DISTRIBUTED" to "BY",
            "PRIMARY" to "KEY",
            "DUPLICATE" to "KEY",
            "UNIQUE" to "KEY",
            "AGGREGATE" to "KEY",
            "IGNORE" to "NULLS",
            "RESPECT" to "NULLS",
            "CURRENT" to "ROW",
            "IDENTIFIED" to "BY"
        )
        private val partitionByContexts = setOf(
            SqlCompositeElementTypes.SQL_ANALYTIC_CLAUSE,
            SqlCompositeElementTypes.SQL_WINDOW_CLAUSE,
            SqlCompositeElementTypes.SQL_CREATE_TABLE_STATEMENT,
            SqlCompositeElementTypes.SQL_CREATE_MATERIALIZED_VIEW_STATEMENT
        )
    }
}

package com.github.ycyz.starrocks.datagrip.dialect

import com.github.ycyz.starrocks.datagrip.StarRocksIcons
import com.github.ycyz.starrocks.datagrip.database.StarRocksDataType
import com.github.ycyz.starrocks.datagrip.database.StarRocksDbms
import com.github.ycyz.starrocks.datagrip.lang.StarRocksElementTypes
import com.github.ycyz.starrocks.datagrip.lang.StarRocksTokens
import com.intellij.database.Dbms
import com.intellij.database.model.ObjectKind
import com.intellij.database.model.ObjectName
import com.intellij.database.psi.DbDataSource
import com.intellij.database.symbols.DasSymbol
import com.intellij.database.util.TreePattern
import com.intellij.database.util.TreePatternNode
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiElement
import com.intellij.psi.ResolveState
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.sql.dialects.BuiltinFunction
import com.intellij.sql.dialects.base.SqlLanguageDialectBase
import com.intellij.sql.dialects.base.TokensHelper
import com.intellij.sql.dialects.functions.SqlFunctionsUtil
import com.intellij.sql.dialects.SqlDialectImplUtilCore
import com.intellij.sql.psi.SqlGroupByClause
import com.intellij.sql.psi.SqlAsExpression
import com.intellij.sql.psi.SqlColumnAliasDefinition
import com.intellij.sql.psi.SqlReferenceExpression
import com.intellij.sql.psi.SqlHavingClause
import com.intellij.sql.psi.SqlOrderByClause
import com.intellij.sql.psi.SqlQualifyClause
import com.intellij.sql.psi.SqlQueryExpression
import com.intellij.sql.psi.SqlScopeProcessor
import com.intellij.psi.tree.IElementType
import javax.swing.Icon

class StarRocksDialect private constructor() : SqlLanguageDialectBase("StarRocks") {
    override fun getDbms(): Dbms = StarRocksDbms.INSTANCE
    override fun getIcon(): Icon = StarRocksIcons.Dialect
    override fun createTokensHelper(): TokensHelper = TokensHelper(
        StarRocksTokens::class.java,
        SqlFunctionsUtil.loadFunctionDefinition(this)
    )

    override fun addTypes(types: MutableMap<String, BuiltinFunction.Type>) {
        super.addTypes(types)
        StarRocksDataType.entries.forEach { type ->
            SqlFunctionsUtil.addSimpleType(types, type.sqlName, type.sqlName, this)
        }
        // Additional types used by built-in function signatures.
        listOf("GEOMETRY", "GEOGRAPHY", "DECIMAL256").forEach { name ->
            SqlFunctionsUtil.addSimpleType(types, name, name, this)
        }
    }
    override fun isOperatorSupported(token: IElementType?): Boolean = true
    override fun getSystemVariables(): Set<String> = emptySet()

    override fun allowsAggregateCalls(element: PsiElement): Boolean =
        element.node.elementType == StarRocksElementTypes.PIVOT_AGGREGATE_CALL ||
            super.allowsAggregateCalls(element)

    override fun shouldSkipResolveNameCheck(
        symbol: DasSymbol?,
        kind: ObjectKind,
        expectedKinds: Set<ObjectKind>,
        place: PsiElement?
    ): Boolean {
        // Connected SQL uses the model's casing provider instead of the dialect's
        // NamingService. Accept only equal column names here; the platform still
        // checks scope, target kind and ambiguity for these candidates.
        val reference = place as? SqlReferenceExpression
        if (symbol != null && reference?.kind == ObjectKind.COLUMN &&
            symbol.name.equals(reference.name, ignoreCase = true)) {
            if (kind == ObjectKind.COLUMN || symbol.psiDeclarations.any {
                it is SqlAsExpression || it is SqlColumnAliasDefinition
            }) return true
        }
        return super.shouldSkipResolveNameCheck(symbol, kind, expectedKinds, place)
    }

    override fun <T : MutableCollection<ObjectKind>> getParentDbTypes(result: T, type: ObjectKind): T {
        super.getParentDbTypes(result, type)
        val parentType = when (type) {
            ObjectKind.MAT_VIEW, ObjectKind.VIEW -> ObjectKind.SCHEMA
            ObjectKind.SCHEMA -> ObjectKind.DATABASE
            else -> null
        }
        if (parentType != null && parentType !in result) {
            result.add(parentType)
        }
        return result
    }

    override fun getBaseImports(dataSource: DbDataSource?, path: Array<out ObjectName?>?): TreePattern {
        if (dataSource == null || path == null) {
            return super.getBaseImports(dataSource, path)
        }
        val defaultNamespace = getDefaultNamespace(dataSource, null)
        return if (defaultNamespace != null) {
            SqlDialectImplUtilCore.createObjectPattern(
                path,
                defaultNamespace,
                *emptyArray<TreePatternNode.Group>()
            )
        } else {
            getSchemaBaseImports(dataSource, path, false)
        }
    }

    override fun processUnqualifiedResolve(
        processor: SqlScopeProcessor,
        state: ResolveState,
        reference: PsiReference
    ): Boolean {
        // Platform issue in DataGrip 2026.2.6.1 (DB-262.11879.103): JOIN prediction
        // can mistake a derived SELECT-list comma for a table-list comma. Native
        // MySQL/PostgreSQL models reproduce it (StarRocksNativeJoinPredictionTest).
        // An attempted guard here was removed on 2026-11-09: real IDE traces still
        // took ~2.83 s because NameBasedRelationProvider precomputes relations in
        // SqlJoinSmartCompletionProvider.collectTablesForJoin() BEFORE this hook,
        // twice via the binary-expression and reference completion providers.
        // Even two source-table queries can scan an entire schema. Do not restore
        // that guard based only on small-model timing or fewer relation calls;
        // wait for an upstream query-boundary fix or an earlier supported hook.
        if (PsiTreeUtil.getParentOfType(reference.element, SqlQueryExpression::class.java) == null) {
            return super.processUnqualifiedResolve(processor, state, reference)
        }
        val resolveAliases = SELECT_ALIAS_CLAUSES.any { clause ->
            PsiTreeUtil.getParentOfType(reference.element, clause, false, SqlQueryExpression::class.java) != null
        }
        return (!resolveAliases || processAliases(processor, state, reference)) &&
            super.processUnqualifiedResolve(processor, state, reference)
    }

    companion object {
        private val SELECT_ALIAS_CLAUSES = listOf(
            SqlGroupByClause::class.java,
            SqlHavingClause::class.java,
            SqlQualifyClause::class.java,
            SqlOrderByClause::class.java
        )

        @JvmField
        val INSTANCE: StarRocksDialect = StarRocksDialect()
    }
}

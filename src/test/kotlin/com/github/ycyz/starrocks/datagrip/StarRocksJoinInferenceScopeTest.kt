package com.github.ycyz.starrocks.datagrip

import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.intellij.database.symbols.DasSymbol
import com.intellij.database.types.DasType
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.ResolveState
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.sql.psi.SqlReferenceExpression
import com.intellij.sql.psi.impl.SqlReferenceImpl
import com.intellij.sql.psi.impl.SqlScopeProcessorBase
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class StarRocksJoinInferenceScopeTest : BasePlatformTestCase() {
    private val ddl = "CREATE TABLE outer_table (store_id INT); CREATE TABLE inner_table (store_id INT, probe_col INT);"

    fun testPlatformDialectsHaveTheSameSelectCommaContext() {
        val sql = "SELECT q.store_id FROM outer_table a LEFT JOIN (SELECT store_id, probe_col FROM inner_table t) q ON 1=1;"
        for (dialect in listOf(StarRocksDialect.INSTANCE, com.intellij.sql.dialects.mysql.MysqlDialect.INSTANCE,
            com.intellij.sql.dialects.postgres.PgDialect.INSTANCE)) {
            val file = PsiFileFactory.getInstance(project).createFileFromText("join-context.sql", dialect, sql)
            val ref = PsiTreeUtil.findChildrenOfType(file, SqlReferenceExpression::class.java).single { it.text == "probe_col" }
            val previous = com.intellij.psi.formatter.FormatterUtil.getPreviousNonWhitespaceSibling(ref.node)
            assertSame("${dialect.id}: the shared predictor sees the SELECT comma", com.intellij.sql.psi.SqlTokens.SQL_COMMA, previous?.elementType)
            assertNotNull("${dialect.id}: an enclosing JOIN exists outside the subquery",
                PsiTreeUtil.getParentOfType(ref, com.intellij.sql.psi.SqlJoinExpression::class.java))
            assertTrue("${dialect.id}: this comma belongs to SELECT", ref.parent is com.intellij.sql.psi.SqlSelectClause)
        }
    }

    fun testOrdinaryColumnLookupAndRealJoinTableLookupStillWalkTheirScopes() {
        val column = reference("$ddl SELECT q.store_id FROM outer_table a LEFT JOIN (SELECT store_id, probe_col FROM inner_table t) q ON 1=1;", "probe_col")
        assertFalse("Normal column candidates must remain available", visit(column, false).isEmpty())
        val table = reference("$ddl SELECT * FROM outer_table a JOIN inner_table ON a.store_id = inner_table.store_id;", "inner_table", true)
        assertFalse("Real JOIN table lookup must remain available", visit(table, true).isEmpty())
    }

    private fun reference(sql: String, text: String, table: Boolean = false): SqlReferenceExpression {
        val file = PsiFileFactory.getInstance(project).createFileFromText("join-scope.sql", StarRocksDialect.INSTANCE, sql)
        return PsiTreeUtil.findChildrenOfType(file, SqlReferenceExpression::class.java).last {
            it.text == text && if (table) it.kind == com.intellij.database.model.ObjectKind.TABLE
            else it.kind == com.intellij.database.model.ObjectKind.COLUMN
        }
    }

    private fun visit(ref: SqlReferenceExpression, speculative: Boolean): List<String> {
        val visited = mutableListOf<String>()
        // Match the flags and ANY expected-kind policy used by the platform's JOIN collector.
        val processor = object : SqlScopeProcessorBase(null, StarRocksDialect.INSTANCE, emptyList(), ref) {
            override fun shouldIncludeAllNamespaces(): Boolean = true
            override fun suppressQualifier(): Boolean = speculative
            override fun isResultEmpty(): Boolean = visited.isEmpty()
            override fun executeTarget(symbol: DasSymbol, type: DasType?, preserveCase: Boolean?, state: ResolveState): Boolean {
                visited += "${symbol.kind}:${symbol.name}"
                return true
            }
        }
        (ref.reference as SqlReferenceImpl).processResolveVariants(processor)
        return visited
    }
}

package com.github.ycyz.starrocks.datagrip

import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.intellij.codeInsight.lookup.LookupElementPresentation
import com.intellij.codeInsight.lookup.LookupManager
import com.intellij.codeInsight.lookup.Lookup
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.sql.SqlFileType
import com.intellij.sql.dialects.SqlDialectMappings
import com.intellij.sql.inspections.SqlSignatureInspection
import com.intellij.sql.psi.SqlFunctionCallExpression
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.FileContentUtil

class StarRocksFunctionSignatureTest : BasePlatformTestCase() {
    fun testCatalogHasNoPlaceholderSignatures() {
        val catalog = StarRocksDialect::class.java.getResourceAsStream("functions.xml")!!.use {
            it.bufferedReader().readText()
        }
        assertFalse("All callable functions must declare their argument shape", catalog.contains("(arg:ANY...):ANY"))
    }

    fun testCompletionShowsDateParameterNamesAndTypes() {
        configure("SELECT date_<caret>")
        val items = myFixture.completeBasic().orEmpty()
        for ((name, parameters) in mapOf(
            "DATE_FORMAT" to listOf("date", "format", "varchar"),
            "DATE_TRUNC" to listOf("fmt", "datetime"),
            "DATE_SLICE" to listOf("dt", "interval", "boundary")
        )) {
            val candidates = items.filter { it.lookupString.equals(name, true) }
            assertTrue("Missing $name", candidates.isNotEmpty())
            val rendered = candidates.joinToString("\n") { item ->
                val presentation = LookupElementPresentation()
                item.renderElement(presentation)
                "${presentation.itemText} ${presentation.tailText} ${presentation.typeText}".lowercase()
            }
            parameters.forEach { assertTrue("Missing $it in $rendered", rendered.contains(it)) }
            assertFalse("Generic placeholder in $rendered", rendered.contains("arg:any"))
        }
    }

    fun testCompletionInsertionKeepsParenthesesAndCaret() {
        configure("SELECT date_for<caret>")
        val item = myFixture.completeBasic().orEmpty().firstOrNull { it.lookupString.equals("DATE_FORMAT", true) }
        if (item != null) {
            LookupManager.getActiveLookup(myFixture.editor)!!.currentItem = item
            myFixture.finishLookup(Lookup.NORMAL_SELECT_CHAR)
        }
        val text = myFixture.editor.document.text
        assertTrue(text, text.contains("date_format(", true))
        assertEquals(text, '(', text[myFixture.editor.caretModel.offset - 1])
        assertFalse(text, text.contains("(("))
    }

    fun testTypedOptionalVariadicAndIntervalCalls() {
        myFixture.enableInspections(SqlSignatureInspection())
        val valid = listOf(
            "DATE_FORMAT('2026-01-01', '%Y-%m')", "DATE('2026-01-01')",
            "DATEDIFF('2026-01-02', '2026-01-01')", "DATE_TRUNC('month', CAST('2026-01-01' AS DATE))",
            "DATE_ADD('2026-01-01', INTERVAL 1 MONTH)", "DATE_SUB('2026-01-01', INTERVAL 1 DAY)",
            "DATE_SLICE(CAST('2026-01-01' AS DATE), INTERVAL 7 DAY)",
            "TIME_SLICE(CAST('2026-01-01' AS DATETIME), INTERVAL 1 HOUR, 'FLOOR')",
            "CONCAT('a', 'b', 'c')", "SUBSTRING('abc', 2)", "SUBSTRING('abc', 1, 2)",
            "ROUND(1.23)", "ROUND(1.23, 1)", "ARRAY_GENERATE(3)", "ARRAY_GENERATE(1, 3)",
            "ARRAY_LENGTH([1, 2])", "PERCENTILE_APPROX_WEIGHTED(10, 2, [0.5, 0.9])",
            "PERCENTILE_CONT(CAST('2026-01-01' AS DATE), 0.5)"
        )
        configure("SELECT " + valid.joinToString(", "))
        val diagnostics = com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(
            myFixture.file, com.intellij.sql.psi.SqlFunctionCallExpression::class.java
        ).joinToString("\n") { call ->
            "${call.text}: ${call.parameterList?.expressionList?.map { "${it.text}:${it.javaClass.simpleName}:${it.dasType}" }}"
        }
        assertEquals(diagnostics, emptyList<String>(), warnings())
    }

    fun testMinAndMaxAcceptDateColumns() {
        myFixture.enableInspections(SqlSignatureInspection())
        configure(
            """
            CREATE TABLE activity_dates (min_date DATE, is_end TINYINT);
            SELECT MIN(min_date), MAX(min_date) FROM activity_dates;
            SET @start_date = (SELECT MIN(min_date) FROM activity_dates WHERE is_end = 0);
            """.trimIndent()
        )
        val calls = PsiTreeUtil.findChildrenOfType(myFixture.file, SqlFunctionCallExpression::class.java)
        val highlights = myFixture.doHighlighting().filter { it.inspectionToolId == "SqlSignatureInspection" }
        val diagnostics = calls.joinToString("\n") { call ->
            "${call.text}: ${call.parameterList?.expressionList?.map { it.dasType }} -> ${call.dasType}"
        }
        assertEquals(diagnostics, 3, calls.size)
        println(diagnostics)
        assertEquals(diagnostics, emptyList<String>(), highlights.mapNotNull { it.description })
    }

    fun testWrongArityIsReported() {
        myFixture.enableInspections(SqlSignatureInspection())
        for (call in listOf("DATE_FORMAT('2026-01-01')", "DATE_FORMAT('2026-01-01', '%Y', 1)",
            "DATEDIFF('2026-01-01')", "ACOS()", "ARRAY_LENGTH([1], [2])", "ROUND(1, 2, 3)")) {
            configure("SELECT $call")
            assertTrue("Expected argument warning for $call", warnings().isNotEmpty())
        }
    }

    private fun warnings() = myFixture.doHighlighting().mapNotNull { it.description }
        .filter { it.contains("take such arguments", true) }

    private fun configure(sql: String) {
        myFixture.configureByText(SqlFileType.INSTANCE, sql)
        SqlDialectMappings.getInstance(project).setMapping(myFixture.file.virtualFile, StarRocksDialect.INSTANCE)
        FileContentUtil.reparseFiles(project, listOf(myFixture.file.virtualFile), true)
    }
}

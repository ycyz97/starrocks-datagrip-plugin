package com.github.ycyz.starrocks.datagrip

import com.github.ycyz.starrocks.datagrip.completion.StarRocksCompletionDiagnostics
import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.github.ycyz.starrocks.datagrip.settings.StarRocksSettings
import com.intellij.sql.SqlFileType
import com.intellij.sql.dialects.SqlDialectMappings
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.FileContentUtil

class StarRocksCompletionDiagnosticsTest : BasePlatformTestCase() {
    fun testEnabledDiagnosticsPreservePlatformCandidatesAndInsertion() {
        val settings = StarRocksSettings.getInstance()
        val previous = settings.completionDiagnosticsEnabled
        try {
            for (query in listOf(
                "SELECT det<caret> FROM (SELECT 1 AS detail_id, 2 AS detail_other) t",
                "SELECT 1, det<caret> FROM (SELECT 1 AS detail_id, 2 AS detail_other) t",
                "SELECT t.det<caret> FROM (SELECT 1 AS detail_id, 2 AS detail_other) t",
                "SELECT * FROM inner_table t wh<caret>"
            )) {
                settings.completionDiagnosticsEnabled = false
                val baseline = complete(query)
                settings.completionDiagnosticsEnabled = true
                assertEquals("Diagnostic forwarding changed completion for $query", baseline, complete(query))
            }
        } finally {
            settings.completionDiagnosticsEnabled = previous
        }
    }

    fun testLiteralRedactionAlsoHandlesEscapesAndTruncatedSlices() {
        assertEquals("t.password = ?", StarRocksCompletionDiagnostics.redact("t.password = 'private value'"))
        assertEquals("FILES(?)", StarRocksCompletionDiagnostics.redact("FILES(\"private value\")"))
        assertEquals("t.password = ?", StarRocksCompletionDiagnostics.redact("t.password = 'truncated private value"))
        assertEquals("?", StarRocksCompletionDiagnostics.redact("'escaped\\' private value'"))
        assertEquals("?", StarRocksCompletionDiagnostics.redact("/* truncated private comment"))
        assertTrue(StarRocksCompletionDiagnostics.redact("x".repeat(2000)).length <= 260)
    }

    private fun complete(sql: String): Pair<Set<String>, String> {
        myFixture.configureByText(SqlFileType.INSTANCE, sql)
        val file = myFixture.file.virtualFile
        SqlDialectMappings.getInstance(project).setMapping(file, StarRocksDialect.INSTANCE)
        FileContentUtil.reparseFiles(project, listOf(file), true)
        val items = myFixture.completeBasic()?.flatMap { it.allLookupStrings }?.toSet().orEmpty()
        assertTrue("The platform must produce a completion result", items.isNotEmpty() || myFixture.editor.document.text != sql.replace("<caret>", ""))
        return items to myFixture.editor.document.text
    }
}

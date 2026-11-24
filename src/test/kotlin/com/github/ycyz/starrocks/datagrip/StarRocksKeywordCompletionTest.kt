package com.github.ycyz.starrocks.datagrip

import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.sql.SqlFileType
import com.intellij.sql.dialects.SqlDialectMappings
import com.intellij.sql.psi.SqlFromClause
import com.intellij.sql.psi.SqlSelectClause
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.FileContentUtil

class StarRocksKeywordCompletionTest : BasePlatformTestCase() {
    fun testCompoundKeywordsInsertCompletePhrases() {
        for ((sql, phrase) in listOf(
            "SELECT id FROM inner_table t gr<caret>" to "GROUP BY",
            "SELECT id FROM inner_table t ord<caret>" to "ORDER BY",
            "SELECT id FROM inner_table t GROUP BY id ord<caret>" to "ORDER BY",
            "SELECT row_number() OVER (ord<caret>) FROM inner_table" to "ORDER BY",
            "SELECT row_number() OVER (part<caret>) FROM inner_table" to "PARTITION BY",
            "SELECT sum(id) OVER (ORDER BY id ROWS curr<caret>) FROM inner_table" to "CURRENT ROW",
            "SELECT first_value(id) ign<caret> OVER () FROM inner_table" to "IGNORE NULLS",
            "SELECT first_value(id) resp<caret> OVER () FROM inner_table" to "RESPECT NULLS",
            "CREATE USER u ident<caret>" to "IDENTIFIED BY",
            "SELECT id FROM inner_table t gr<caret> BY id" to "GROUP BY",
            "SELECT id FROM inner_table t ord<caret> by id" to "ORDER BY"
        )) {
            configureSql(sql)
            val items = myFixture.completeBasic()
            if (!items.isNullOrEmpty()) {
                val item = items.firstOrNull { it.lookupString.equals(phrase, ignoreCase = true) }
                assertNotNull("Missing $phrase for $sql: ${items.map { it.lookupString }}", item)
                com.intellij.codeInsight.lookup.LookupManager.getActiveLookup(myFixture.editor)!!.currentItem = item
                myFixture.finishLookup(com.intellij.codeInsight.lookup.Lookup.NORMAL_SELECT_CHAR)
            }
            val text = myFixture.editor.document.text
            assertTrue("Incomplete insertion for $sql: $text", text.contains(phrase, ignoreCase = true))
            assertFalse("Duplicate suffix for $sql: $text", Regex("(?i)\\b(BY|KEY)\\s+\\1\\b").containsMatchIn(text))
            val offset = myFixture.editor.caretModel.offset
            assertTrue("Caret must follow the complete phrase for $sql: $text",
                text.substring(0, offset).trimEnd().endsWith(phrase, ignoreCase = true))
        }
    }

    fun testKeywordNamedColumnsKeepTheirInsertion() {
        configureSql("SELECT t.ord<caret> FROM (SELECT 1 AS `order_value`) t")
        val items = myFixture.completeBasic()
        if (!items.isNullOrEmpty()) {
            val item = items.first { it.lookupString.contains("order_value", ignoreCase = true) }
            com.intellij.codeInsight.lookup.LookupManager.getActiveLookup(myFixture.editor)!!.currentItem = item
            myFixture.finishLookup(com.intellij.codeInsight.lookup.Lookup.NORMAL_SELECT_CHAR)
        }
        assertTrue(myFixture.editor.document.text.contains("order_value"))
        assertFalse(myFixture.editor.document.text.contains("ORDER BY", ignoreCase = true))
    }

    private fun configureSql(sql: String) {
        myFixture.configureByText(SqlFileType.INSTANCE, sql)
        SqlDialectMappings.getInstance(project).setMapping(myFixture.file.virtualFile, StarRocksDialect.INSTANCE)
        FileContentUtil.reparseFiles(project, listOf(myFixture.file.virtualFile), true)
    }

    fun testKeywordsAfterAliasedFromAndJoin() {
        assertCompletions(listOf(
            Triple("SELECT store_id FROM inner_table t ", "wh", "where"),
            Triple("SELECT store_id FROM inner_table t ", "gr", "group by"),
            Triple("SELECT store_id FROM inner_table t ", "ord", "order by"),
            Triple("SELECT store_id FROM inner_table t ", "li", "limit"),
            Triple("SELECT store_id FROM inner_table t ", "jo", "join"),
            Triple("SELECT store_id FROM inner_table t ", "un", "union"),
            Triple("SELECT store_id FROM inner_table t ", "wi", "window"),
            Triple("SELECT store_id FROM inner_table t ", "qu", "qualify"),
            Triple("SELECT * FROM inner_table t JOIN other_table o ", "on", "on"),
            Triple("SELECT * FROM inner_table t JOIN other_table o ON t.id = o.id ", "wh", "where")
        ))
    }

    fun testKeywordsAtOtherQueryClauseBoundaries() {
        assertCompletions(listOf(
            Triple("SELECT id AS selected_id ", "fr", "from"),
            Triple("SELECT id FROM inner_table t WHERE t.id > 0 ", "gr", "group by"),
            Triple("SELECT id FROM inner_table t WHERE t.id > 0 ", "ord", "order by"),
            Triple("SELECT id FROM inner_table t GROUP BY id ", "hav", "having"),
            Triple("SELECT id FROM inner_table t GROUP BY id ", "ord", "order by"),
            Triple("SELECT id FROM inner_table t HAVING count(*) > 0 ", "ord", "order by"),
            Triple("SELECT id FROM inner_table t QUALIFY row_number() OVER () = 1 ", "ord", "order by"),
            Triple("SELECT id FROM inner_table t WINDOW w AS (PARTITION BY id) ", "ord", "order by"),
            Triple("SELECT id FROM inner_table t ORDER BY id ", "li", "limit"),
            Triple("SELECT id FROM inner_table t LIMIT 10 ", "un", "union"),
            Triple("VALUES (1) ", "ord", "order by")
        ))
    }

    fun testWhereInsideSubqueriesAndCtes() {
        assertCompletions(listOf(
            Triple("SELECT * FROM outer_table a LEFT JOIN (SELECT * FROM inner_table t ", "wh", "where"),
            Triple("WITH q AS (SELECT id FROM inner_table t ", "wh", "where"),
            Triple("WITH q AS (SELECT 1 AS id) ", "se", "select"),
            Triple("WITH q AS (SELECT 1 AS id) SELECT * FROM q t ", "wh", "where"),
            Triple("SELECT * FROM (SELECT id FROM inner_table t) q ", "wh", "where"),
            Triple("SELECT * FROM inner_table ", "wh", "where"),
            Triple("SELECT * FROM inner_table t ", "", "where")
        ))
    }

    fun testUnfinishedKeywordStaysOutsideFromAndPreservesNextStatement() {
        val file = PsiFileFactory.getInstance(project).createFileFromText(
            "unfinished.sql", StarRocksDialect.INSTANCE,
            "SELECT id FROM inner_table t wh; SELECT 42;"
        )
        val from = PsiTreeUtil.findChildrenOfType(file, SqlFromClause::class.java).single()
        assertEquals("FROM must end at the source table, before a partial clause keyword",
            "FROM inner_table t", from.text)
        val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
        assertFalse("Invalid SQL must still report an error", errors.isEmpty())
        assertTrue("Clause recovery must not swallow the following statement",
            PsiTreeUtil.findChildrenOfType(file, SqlSelectClause::class.java).any { it.text == "SELECT 42" })
    }

    private fun assertCompletions(cases: List<Triple<String, String, String>>) {
        val failures = mutableListOf<String>()
        for ((before, prefix, keyword) in cases) {
            myFixture.configureByText(SqlFileType.INSTANCE, "$before$prefix<caret>")
            val virtualFile = myFixture.file.virtualFile
            SqlDialectMappings.getInstance(project).setMapping(virtualFile, StarRocksDialect.INSTANCE)
            FileContentUtil.reparseFiles(project, listOf(virtualFile), true)
            assertTrue("The fixture must load SQL PSI", myFixture.file is com.intellij.sql.psi.SqlFile)
            val offset = before.length
            val lookups = myFixture.completeBasic()?.filter {
                val presentation = com.intellij.codeInsight.lookup.LookupElementPresentation()
                it.renderElement(presentation)
                presentation.typeText != "snippet"
            }?.flatMap { it.allLookupStrings }.orEmpty()
            // A unique completion is inserted directly and returns no lookup.
            val inserted = myFixture.editor.document.text.substring(offset).trimStart()
            val insertedSnippet = com.github.ycyz.starrocks.datagrip.completion.StarRocksCompletionCatalog.SNIPPETS
                .any { inserted.startsWith(it.insertText, ignoreCase = true) }
            val keywordPattern = Regex("(?i)^" + Regex.escape(keyword) + "(?:\\s|$)")
            if (lookups.none { keywordPattern.containsMatchIn(it) } &&
                (insertedSnippet || !keywordPattern.containsMatchIn(inserted))) {
                failures += "$before$prefix -> expected $keyword; candidates=$lookups; inserted=$inserted"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}

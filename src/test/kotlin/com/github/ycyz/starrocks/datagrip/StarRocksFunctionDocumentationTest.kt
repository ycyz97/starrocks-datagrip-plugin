package com.github.ycyz.starrocks.datagrip

import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.github.ycyz.starrocks.datagrip.documentation.StarRocksFunctionDocumentationProvider
import com.intellij.lang.LanguageDocumentation
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.sql.SqlDocumentationProvider
import com.intellij.sql.SqlFileType
import com.intellij.sql.dialects.SqlDialectMappings
import com.intellij.sql.psi.SqlReferenceExpression
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.FileContentUtil
import java.util.Locale

class StarRocksFunctionDocumentationTest : BasePlatformTestCase() {
    fun testChineseHoverAndQuickDocumentation() {
        val ref = configure("SELECT abs<caret>(-1)")
        val provider = StarRocksFunctionDocumentationProvider { Locale.SIMPLIFIED_CHINESE }
        val html = provider.generateDoc(ref, ref)!!
        assertTrue(html, html.contains("绝对值"))
        assertTrue(html, html.contains("ABS(x)"))
        assertEquals(html, provider.generateHoverDoc(ref, ref))
    }

    fun testTraditionalChineseUsesChineseDocumentation() {
        val ref = configure("SELECT abs<caret>(-1)")
        assertTrue(StarRocksFunctionDocumentationProvider { Locale.TRADITIONAL_CHINESE }
            .generateDoc(ref, ref)!!.contains("绝对值"))
    }

    fun testOtherLanguagesFallBackToPlatformEnglish() {
        val ref = configure("SELECT abs<caret>(-1)")
        for (locale in listOf(Locale.ENGLISH, Locale.JAPANESE)) {
            assertNull(StarRocksFunctionDocumentationProvider { locale }.generateDoc(ref, ref))
        }
        assertTrue(SqlDocumentationProvider().generateDoc(ref, ref)!!.contains("absolute value"))
    }

    fun testLanguageIsEvaluatedForEachRequest() {
        val ref = configure("SELECT abs<caret>(-1)")
        var language = Locale.ENGLISH
        val provider = StarRocksFunctionDocumentationProvider { language }
        assertNull(provider.generateDoc(ref, ref))
        language = Locale.SIMPLIFIED_CHINESE
        assertTrue(provider.generateDoc(ref, ref)!!.contains("绝对值"))
    }

    fun testCompletionDocumentationUsesResolvedBuiltin() {
        configure("SELECT abs<caret>")
        val lookup = myFixture.completeBasic().orEmpty().first { it.lookupString.equals("ABS", true) }
        val original = myFixture.file.findElementAt(myFixture.caretOffset - 1)!!
        val target = SqlDocumentationProvider().getDocumentationElementForLookupItem(
            PsiManager.getInstance(project), lookup.`object`, original
        )!!
        assertTrue(StarRocksFunctionDocumentationProvider { Locale.SIMPLIFIED_CHINESE }
            .generateDoc(target, original)!!.contains("绝对值"))
    }

    fun testUnresolvedNamesAndColumnsHaveNoFunctionDocumentation() {
        for (sql in listOf("SELECT abs<caret> FROM missing_table", "SELECT unknown_func<caret>(1)")) {
            val ref = configure(sql)
            assertNull(StarRocksFunctionDocumentationProvider { Locale.SIMPLIFIED_CHINESE }.generateDoc(ref, ref))
        }
    }

    fun testProviderIsRegisteredBeforePlatformProvider() {
        val providers = LanguageDocumentation.INSTANCE.allForLanguage(StarRocksDialect.INSTANCE)
        assertTrue(providers.toString(), providers.first() is StarRocksFunctionDocumentationProvider)
    }

    private fun configure(sql: String): SqlReferenceExpression {
        myFixture.configureByText(SqlFileType.INSTANCE, sql)
        SqlDialectMappings.getInstance(project).setMapping(myFixture.file.virtualFile, StarRocksDialect.INSTANCE)
        FileContentUtil.reparseFiles(project, listOf(myFixture.file.virtualFile), true)
        return PsiTreeUtil.getParentOfType(
            myFixture.file.findElementAt(myFixture.caretOffset - 1), SqlReferenceExpression::class.java, false
        )!!
    }
}

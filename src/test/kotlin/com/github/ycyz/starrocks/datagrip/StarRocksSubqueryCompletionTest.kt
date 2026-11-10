package com.github.ycyz.starrocks.datagrip

import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.sql.dialects.SqlDialectMappings
import com.intellij.sql.dialects.mysql.MysqlDialect
import com.intellij.sql.psi.SqlColumnDefinition
import com.intellij.sql.psi.SqlReferenceExpression
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.FileContentUtil

class StarRocksSubqueryCompletionTest : BasePlatformTestCase() {
    private val ddl = """
        CREATE TABLE outer_probe (outer_id BIGINT);
        CREATE TABLE inner_probe (store_id BIGINT, detail_id BIGINT, other_value BIGINT);
    """.trimIndent()

    fun testUnfinishedSelectItemKeepsCommaAndInnerFrom() {
        for (projection in listOf("store_id,", "store_id, t.", "store_id, id,")) {
            val sql = """
                SELECT uuid, page_id FROM ads.ads_jms_page_ra a1
                LEFT JOIN (
                    SELECT $projection
                    FROM ads.ads_end_shelf_store_window_di t
                ) a2;
                SELECT 42;
            """.trimIndent()
            val file = com.intellij.psi.PsiFileFactory.getInstance(project)
                .createFileFromText("unfinished.sql", StarRocksDialect.INSTANCE, sql)
            val query = PsiTreeUtil.findChildrenOfType(file, com.intellij.sql.psi.SqlQueryExpression::class.java)
                .single { it.selectClause?.text?.startsWith("SELECT store_id") == true }
            val from = query.tableExpression?.fromClause
            assertEquals("Inner FROM must survive incomplete input: $projection",
                "ads.ads_end_shelf_store_window_di t", from?.fromExpression?.text)
            val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            assertFalse("An unfinished item must still report an error: $projection", errors.isEmpty())
            val commaOffset = sql.indexOf(projection) + projection.lastIndexOf(',')
            assertTrue("The comma must not be rolled back into an error: $projection",
                errors.all { it.textOffset > commaOffset })
            assertTrue("The following statement must survive: $projection",
                PsiTreeUtil.findChildrenOfType(file, com.intellij.sql.psi.SqlSelectClause::class.java)
                    .any { it.text == "SELECT 42" })
        }
    }

    fun testSecondUnqualifiedColumnResolvesInsideJoinSubquery() {
        val file = com.intellij.psi.PsiFileFactory.getInstance(project).createFileFromText(
            "query.sql", StarRocksDialect.INSTANCE, """
            $ddl
            SELECT q.detail_id FROM outer_probe o
            LEFT JOIN (SELECT store_id, detail_id FROM inner_probe) q ON o.outer_id = q.detail_id;
        """.trimIndent())
        assertEmpty(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java))
        val target = PsiTreeUtil.findChildrenOfType(file, SqlColumnDefinition::class.java)
            .single { it.name == "detail_id" }
        val reference = PsiTreeUtil.findChildrenOfType(file, SqlReferenceExpression::class.java)
            .single { it.text == "detail_id" }
        assertSame(target, reference.resolve())
    }

    fun testFirstAndSecondColumnCompletionComparedWithMysql() {
        val cases = listOf(
            "first" to "SELECT det<caret> FROM inner_probe",
            "second" to "SELECT store_id, det<caret> FROM inner_probe",
            "empty-first" to "SELECT <caret> FROM inner_probe",
            "empty-second" to "SELECT store_id, <caret> FROM inner_probe",
            "qualified-second" to "SELECT t.store_id, t.det<caret> FROM inner_probe t"
        )
        val missing = mutableListOf<String>()
        for (dialect in listOf(StarRocksDialect.INSTANCE, MysqlDialect.INSTANCE)) {
            for ((label, select) in cases) {
                configure("$ddl\nSELECT q.detail_id FROM outer_probe o LEFT JOIN ($select) q ON o.outer_id = q.detail_id;", dialect)
                val start = System.nanoTime()
                val variants = myFixture.completeBasic()?.flatMap { it.allLookupStrings }?.toSet().orEmpty()
                val elapsed = (System.nanoTime() - start) / 1_000_000
                // A single matching item can be inserted without leaving a lookup open.
                val inserted = myFixture.editor.document.text.contains("detail_id FROM inner_probe")
                println("SUBQUERY_COMPLETION ${dialect.id} $label ${elapsed}ms candidates=${variants.size} detail_id=${"detail_id" in variants} inserted=$inserted")
                if ("detail_id" !in variants && !inserted) missing += "${dialect.id}/$label: $variants"
            }
        }
        assertTrue(missing.joinToString("\n"), missing.isEmpty())
    }

    fun testTypingSecondColumnKeepsSqlContextWithCompleteFrom() {
        configure("$ddl\nSELECT * FROM outer_probe o LEFT JOIN (SELECT <caret> FROM inner_probe) q ON o.outer_id = q.store_id;")
        myFixture.type("store_id, det")
        com.intellij.psi.PsiDocumentManager.getInstance(project).commitAllDocuments()
        val variants = myFixture.completeBasic()?.flatMap { it.allLookupStrings }?.toSet().orEmpty()
        assertTrue("Incremental typing lost column completion: $variants",
            "detail_id" in variants || myFixture.editor.document.text.contains("store_id, detail_id FROM inner_probe"))
    }

    fun testSecondColumnCompletionWithLoadedDataSourceModel() {
        val model = com.intellij.database.model.ModelFactory.BLACK_HOLE.createModel(
            com.github.ycyz.starrocks.datagrip.database.StarRocksDbms.INSTANCE,
            com.intellij.database.dialects.generic.model.GenericModel::class.java
        )
        val database = model.root.databases.createOrGet("") as com.intellij.database.dialects.generic.model.GenericDatabase
        database.isCurrent = true
        val schema = database.schemas.createOrGet("ads") as com.intellij.database.dialects.generic.model.GenericSchema
        val table = schema.tables.createOrGet("inner_probe") as com.intellij.database.dialects.generic.model.GenericTable
        listOf("store_id", "detail_id", "other_value").forEach { table.columns.createOrGet(it) }
        val outer = schema.tables.createOrGet("outer_probe") as com.intellij.database.dialects.generic.model.GenericTable
        outer.columns.createOrGet("outer_id")
        val page = schema.tables.createOrGet("ads_jms_page_ra") as com.intellij.database.dialects.generic.model.GenericTable
        listOf("uuid", "page_id").forEach { page.columns.createOrGet(it) }
        val shelf = schema.tables.createOrGet("ads_end_shelf_store_window_di") as com.intellij.database.dialects.generic.model.GenericTable
        listOf("store_id", "id").forEach { shelf.columns.createOrGet(it) }
        val unrelated = schema.tables.createOrGet("unrelated_scope_probe") as com.intellij.database.dialects.generic.model.GenericTable
        unrelated.columns.createOrGet("id_unrelated_probe")
        val dataSource = com.intellij.database.dataSource.LocalDataSource.temporary().also {
            it.name = "Subquery completion probe"
            it.model = model
            it.introspectionScope = com.intellij.database.util.TreePattern(
                com.intellij.database.util.TreePatternUtils.create(
                    null as Array<com.intellij.database.model.ObjectName>?,
                    com.intellij.database.model.ObjectKind.DATABASE,
                    com.intellij.database.util.TreePatternUtils.create(
                        null as Array<com.intellij.database.model.ObjectName>?,
                        com.intellij.database.model.ObjectKind.SCHEMA
                    )
                )
            )
        }
        com.intellij.database.dataSource.LocalDataSourceManager.getInstance(project).addDataSource(dataSource)
        com.intellij.testFramework.PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
        assertNotNull(com.intellij.database.psi.DbPsiFacade.getInstance(project)
            .findDataSource(dataSource.uniqueId)?.findElement(table))
        com.intellij.database.util.VirtualFileDataSourceProvider.EP.point.registerExtension(
            object : com.intellij.database.util.VirtualFileDataSourceProvider() {
                override fun getDataSource(project: com.intellij.openapi.project.Project, file: com.intellij.openapi.vfs.VirtualFile): com.intellij.database.psi.DbDataSource? =
                    com.intellij.database.psi.DbPsiFacade.getInstance(project).findDataSource(dataSource.uniqueId)
            }, testRootDisposable
        )
        // Trace the shared platform lookup algorithm directly. No timing assertion:
        // unrelated table/column visits are recorded before prefix filtering.
        val scopeTraces = linkedMapOf<String, Set<String>>()
        var activeProbe = ""
        val actualContexts = linkedMapOf<String, String>()
        val observer = object : com.intellij.codeInsight.completion.CompletionContributor(), com.intellij.openapi.project.DumbAware {
            override fun fillCompletionVariants(parameters: com.intellij.codeInsight.completion.CompletionParameters,
                                                result: com.intellij.codeInsight.completion.CompletionResultSet) {
                if (activeProbe.isEmpty()) return
                val position = parameters.position
                val ref = PsiTreeUtil.getParentOfType(position, SqlReferenceExpression::class.java)
                val query = PsiTreeUtil.getParentOfType(position, com.intellij.sql.psi.SqlQueryExpression::class.java)
                actualContexts[activeProbe] = "language=${position.language.id} reference=${ref?.node?.elementType} text=${ref?.text} " +
                    "parent=${ref?.parent?.node?.elementType} from=${query?.tableExpression?.fromClause?.fromExpression?.text}"
                println("ACTUAL_COPY $activeProbe ${actualContexts[activeProbe]}")
            }
        }
        val ep = com.intellij.codeInsight.completion.CompletionContributorEP().also {
            it.language = "any"
            it.implementationClass = observer.javaClass.name
            it.pluginDescriptor = com.intellij.ide.plugins.PluginManagerCore.getPlugin(
                com.intellij.openapi.extensions.PluginId.getId("com.github.ycyz.starrocks.support"))!!
        }
        com.intellij.serviceContainer.LazyExtensionInstance::class.java.getDeclaredField("instance")
            .also { it.isAccessible = true }.set(ep, observer)
        com.intellij.codeInsight.completion.CompletionContributor.EP.point.registerExtension(
            ep, com.intellij.openapi.extensions.LoadingOrder.FIRST, testRootDisposable)
        for (dialect in listOf(StarRocksDialect.INSTANCE, MysqlDialect.INSTANCE)) {
            for ((label, projection) in listOf("first" to "id<caret>", "second" to "store_id, id<caret>", "qualified" to "store_id, t.id<caret>")) {
                configure("SELECT uuid, page_id FROM ads.ads_jms_page_ra a1 LEFT JOIN (SELECT $projection FROM ads.ads_end_shelf_store_window_di t) a2;", dialect)
                val position = myFixture.file.findElementAt(myFixture.caretOffset - 1)!!
                val ref = PsiTreeUtil.getParentOfType(position, SqlReferenceExpression::class.java)!!
                val query = PsiTreeUtil.getParentOfType(ref, com.intellij.sql.psi.SqlQueryExpression::class.java)!!
                val reference = ref.reference as com.intellij.sql.psi.impl.SqlReferenceImpl
                val seen = linkedSetOf<String>()
                val parameters = com.intellij.codeInsight.completion.CompletionParameters(
                    position, myFixture.file, com.intellij.codeInsight.completion.CompletionType.BASIC,
                    myFixture.caretOffset, 0, myFixture.editor, { true }
                )
                com.intellij.sql.completion.SqlCompletionUtil.addReferenceCompletionVariants(
                    reference, com.intellij.codeInsight.completion.impl.CamelHumpMatcher("id"), false, {}, parameters,
                    { obj, qualifier -> seen += "${obj.kind}:${obj.name}@${qualifier?.text}" }
                )
                scopeTraces["${dialect.id}/$label"] = seen
                println("SCOPE_PROBE ${dialect.id}/$label ref=${ref.node.elementType} parent=${ref.parent.node.elementType} " +
                    "expected=${reference.getExpectedTargetTypes(false, false)} strict=${reference.getExpectedTargetTypesStrict(com.intellij.sql.psi.impl.SqlImplUtil.getSqlDialectSafe(ref))} " +
                    "from=${query.tableExpression?.fromClause?.fromExpression?.text} missingFrom=${com.intellij.sql.completion.SqlCompletionUtil.hasMissingFrom(ref)} visited=$seen")
                activeProbe = "${dialect.id}/$label"
                myFixture.completeBasic()
                assertTrue("Actual-copy observer must run: $activeProbe", actualContexts.containsKey(activeProbe))
                activeProbe = ""
            }
            assertEquals("Moving the same identifier must retain its completion context",
                actualContexts["${dialect.id}/first"], actualContexts["${dialect.id}/second"])
            assertEquals("Moving the same identifier must retain its candidate-processing scope",
                scopeTraces["${dialect.id}/first"], scopeTraces["${dialect.id}/second"])
            assertFalse("An unrelated table's columns must not be offered",
                scopeTraces.getValue("${dialect.id}/second").any { "id_unrelated_probe" in it })
        }
        for (projection in listOf("det<caret>", "store_id, det<caret>", "t.store_id, t.det<caret>")) {
            configure("SELECT q.detail_id FROM ads.outer_probe o LEFT JOIN (SELECT $projection FROM ads.inner_probe t) q ON o.outer_id = q.detail_id;")
            val start = System.nanoTime()
            val variants = myFixture.completeBasic()?.flatMap { it.allLookupStrings }?.toSet().orEmpty()
            val inserted = myFixture.editor.document.text.contains("detail_id FROM ads.inner_probe")
            println("CONNECTED_COMPLETION $projection ${(System.nanoTime() - start) / 1_000_000}ms variants=$variants inserted=$inserted")
            assertTrue("$projection: $variants", "detail_id" in variants || inserted)
        }
        // Preserve the reported editing state: trailing comma and no outer ON yet.
        for (typed in listOf("", "i", "id", "t.i")) {
            configure("""
                SELECT uuid, page_id
                FROM ads.ads_jms_page_ra a1
                LEFT JOIN (
                    SELECT store_id, <caret>
                    FROM ads.ads_end_shelf_store_window_di t
                ) a2;
            """.trimIndent())
            myFixture.type(typed)
            com.intellij.psi.PsiDocumentManager.getInstance(project).commitAllDocuments()
            val start = System.nanoTime()
            val variants = myFixture.completeBasic()?.flatMap { it.allLookupStrings }?.toSet().orEmpty()
            val inserted = Regex("(?s)store_id,\\s+(?:t\\.)?id\\s+FROM").containsMatchIn(myFixture.editor.document.text)
            println("REPORTED_COMPLETION '$typed' ${(System.nanoTime() - start) / 1_000_000}ms id=${"id" in variants} inserted=$inserted candidates=${variants.size}")
            assertTrue("Reported SQL '$typed': $variants", "id" in variants || inserted)
        }
    }

    private fun configure(sql: String, dialect: com.intellij.sql.dialects.SqlLanguageDialect = StarRocksDialect.INSTANCE) {
        myFixture.configureByText(com.intellij.sql.SqlFileType.INSTANCE, sql)
        val file = myFixture.file.virtualFile
        SqlDialectMappings.getInstance(project).setMapping(file, dialect)
        FileContentUtil.reparseFiles(project, listOf(file), true)
        assertTrue("Completion must run on SQL PSI: ${myFixture.file.javaClass.name}", myFixture.file is com.intellij.sql.psi.SqlFile)
    }
}

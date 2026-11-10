package com.github.ycyz.starrocks.datagrip

import com.github.ycyz.starrocks.datagrip.database.StarRocksDbms
import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.intellij.database.dataSource.LocalDataSource
import com.intellij.database.dataSource.LocalDataSourceManager
import com.intellij.database.dialects.generic.model.*
import com.intellij.database.model.*
import com.intellij.database.psi.DbDataSource
import com.intellij.database.psi.DbPsiFacade
import com.intellij.database.util.*
import com.intellij.openapi.extensions.ExtensionPointName
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.sql.completion.providers.SqlJoinSmartCompletionProvider
import com.intellij.sql.psi.SqlReferenceExpression
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.containers.JBIterable

/** Counts actual platform relation-provider calls; no elapsed-time assertions. */
class StarRocksNativeJoinPredictionTest : BasePlatformTestCase() {
    fun testNativeJoinPredictionAcrossDialectsOnTheSameCatalog() {
        val model = ModelFactory.BLACK_HOLE.createModel(StarRocksDbms.INSTANCE, GenericModel::class.java)
        val database = model.root.databases.createOrGet("") as GenericDatabase
        database.isCurrent = true
        val schema = database.schemas.createOrGet("probe") as GenericSchema
        for (name in listOf("outer_table", "inner_table") + (1..20).map { "unrelated_$it" }) {
            val table = schema.tables.createOrGet(name) as GenericTable
            table.columns.createOrGet("store_id")
            table.columns.createOrGet("probe_col")
        }
        compare(model, listOf(StarRocksDialect.INSTANCE, com.intellij.sql.dialects.mysql.MysqlDialect.INSTANCE,
            com.intellij.sql.dialects.postgres.PgDialect.INSTANCE))
    }

    fun testMysqlWithItsNativeModel() {
        val model = ModelFactory.BLACK_HOLE.createModel(com.intellij.database.Dbms.MYSQL,
            com.intellij.database.dialects.mysql.model.MysqlModel::class.java)
        val schema = model.root.schemas.createOrGet("probe")
        for (name in listOf("outer_table", "inner_table") + (1..20).map { "unrelated_$it" }) {
            val table = schema.tables.createOrGet(name)
            table.columns.createOrGet("store_id")
            table.columns.createOrGet("probe_col")
        }
        compare(model, listOf(com.intellij.sql.dialects.mysql.MysqlDialect.INSTANCE), false)
    }

    fun testPostgresWithItsNativeModel() {
        val model = ModelFactory.BLACK_HOLE.createModel(com.intellij.database.Dbms.POSTGRES,
            com.intellij.database.dialects.postgres.model.PgModel::class.java)
        val database = model.root.databases.createOrGet("comparison")
        database.isCurrent = true
        val schema = database.schemas.createOrGet("probe")
        for (name in listOf("outer_table", "inner_table") + (1..20).map { "unrelated_$it" }) {
            val table = schema.tables.createOrGet(name)
            table.columns.createOrGet("store_id")
            table.columns.createOrGet("probe_col")
        }
        compare(model, listOf(com.intellij.sql.dialects.postgres.PgDialect.INSTANCE))
    }

    private fun compare(model: com.intellij.database.model.basic.BasicModel,
                        dialects: List<com.intellij.sql.dialects.SqlLanguageDialectEx>, databaseLayer: Boolean = true) {
        val ds = LocalDataSource.temporary().also {
            it.name = "Join prediction comparison"
            it.model = model
            val schemas = TreePatternUtils.create(null as Array<ObjectName>?, ObjectKind.SCHEMA)
            it.introspectionScope = TreePattern(if (databaseLayer)
                TreePatternUtils.create(null as Array<ObjectName>?, ObjectKind.DATABASE, schemas) else schemas)
        }
        LocalDataSourceManager.getInstance(project).addDataSource(ds)
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
        VirtualFileDataSourceProvider.EP.point.registerExtension(object : VirtualFileDataSourceProvider() {
            override fun getDataSource(project: Project, file: VirtualFile): DbDataSource? =
                DbPsiFacade.getInstance(project).findDataSource(ds.uniqueId)
        }, testRootDisposable)
        val calls = mutableListOf<String>()
        ExtensionPointName.create<ModelRelationManager.ModelRelationProvider>("com.intellij.database.modelRelationProvider")
            .point.registerExtension(object : ModelRelationManager.ModelRelationProvider {
                override fun getId(): String = "StarRocksJoinTrace"
                override fun getForeignKeys(project: Project?, table: DasTable, target: DasTable?): JBIterable<DasForeignKey> {
                    calls += "${table.name}->${target?.name}"
                    return JBIterable.empty()
                }
            }, testRootDisposable)
        val traces = linkedMapOf<String, List<String>>()
        for (dialect in dialects) {
            for ((label, projection) in listOf("first" to "probe_col", "second" to "store_id, probe_col", "qualified" to "store_id, t.probe_col")) {
                calls.clear()
                val file = PsiFileFactory.getInstance(project).createFileFromText("join-comparison.sql", dialect,
                    "SELECT * FROM probe.outer_table a LEFT JOIN (SELECT $projection FROM probe.inner_table t) b ON 1=1;")
                val ref = PsiTreeUtil.findChildrenOfType(file, SqlReferenceExpression::class.java)
                    .single { it.text == if (label == "qualified") "t.probe_col" else "probe_col" }
                val source = PsiTreeUtil.findChildrenOfType(file, SqlReferenceExpression::class.java)
                    .single { it.text == "probe.inner_table" }
                assertNotNull("The native model must resolve the source table before comparison", source.resolve())
                val leaf = file.findElementAt(ref.textRange.endOffset - 1)!!
                myFixture.configureByText(com.intellij.sql.SqlFileType.INSTANCE, "SELECT 1")
                val parameters = com.intellij.codeInsight.completion.CompletionParameters(leaf, file,
                    com.intellij.codeInsight.completion.CompletionType.BASIC, ref.textRange.endOffset, 0, myFixture.editor, { true })
                val tables = SqlJoinSmartCompletionProvider.collectTablesForJoinIfAny(parameters)
                println("NATIVE_JOIN model=${model.javaClass.simpleName} ${dialect.id}/$label relationCalls=${calls.size} unrelatedCalls=${calls.count { "unrelated_" in it }} tables=${tables.size} calls=$calls")
                traces["${dialect.id}/$label"] = calls.toList()
            }
        }
        if (dialects.size > 1) {
            for (label in listOf("first", "second", "qualified")) {
                assertEquals("Use the platform's relation lookup policy after reverting the ineffective guard",
                    traces["MySQL/$label"]?.groupingBy { it }?.eachCount(),
                    traces["StarRocks/$label"]?.groupingBy { it }?.eachCount())
            }
        }
    }
}

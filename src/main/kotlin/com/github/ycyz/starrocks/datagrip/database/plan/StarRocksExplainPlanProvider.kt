package com.github.ycyz.starrocks.datagrip.database.plan

import com.github.ycyz.starrocks.datagrip.database.StarRocksDbms
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Area.EXPLAIN
import com.github.ycyz.starrocks.datagrip.lang.StarRocksParserLexer
import com.intellij.database.dataSource.DatabaseConnectionCore
import com.intellij.database.dataSource.LocalDataSource
import com.intellij.database.datagrid.DataRequest
import com.intellij.database.plan.ExplainPlanProvider
import com.intellij.database.plan.PlanModel
import com.intellij.database.util.DdlBuilder
import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.TokenType
import com.intellij.sql.psi.SqlTokens
import com.intellij.util.Consumer

class StarRocksExplainPlanProvider : ExplainPlanProvider(StarRocksDbms.INSTANCE) {
    override fun createExplainRequest(
        owner: DataRequest.OwnerEx,
        consumer: Consumer<in PlanModel>,
        dataSource: LocalDataSource,
        statement: String,
        run: Boolean,
    ): DataRequest.RawRequest {
        val sql = prepareExplain(dataSource, statement, run)
        return object : DataRequest.RawRequest(owner) {
            override fun processRaw(context: DataRequest.Context, connection: DatabaseConnectionCore) {
                val planText = StarRocksDiagnostics.operation(
                    EXPLAIN, "request",
                    details = { "source=${StarRocksDiagnostics.label(dataSource.name)}" },
                    result = { "characters=${it.length}" },
                ) { readPlan(connection, sql) }
                val plan = StarRocksDiagnostics.operation(EXPLAIN, "parsePlan") {
                    StarRocksExplainPlan.parse(planText)
                }
                plan.dataSourceId = dataSource.uniqueId
                plan.searchPath = context.searchPath
                consumer.consume(plan)
            }
        }
    }

    override fun createRawExplainTask(dataSource: LocalDataSource, run: Boolean): RawExplainTask =
        object : RawExplainTask() {
            override fun sqlExplainPlan(builder: DdlBuilder, statement: String): DdlBuilder =
                builder.plain(prepareExplain(dataSource, statement, run))
        }

    private fun prepareExplain(dataSource: LocalDataSource, statement: String, run: Boolean): String =
        StarRocksDiagnostics.operation(
            EXPLAIN, "prepare",
            details = { "source=${StarRocksDiagnostics.label(dataSource.name)} analyze=$run" },
        ) { explainSql(statement, run) }

    private fun readPlan(connection: DatabaseConnectionCore, sql: String): String {
        val statement = connection.remoteConnection.createStatement()
        try {
            val rows = statement.executeQuery(sql)
            try {
                return buildList {
                    while (rows.next()) {
                        ProgressManager.checkCanceled()
                        add(rows.getString(1).orEmpty())
                    }
                }.joinToString("\n")
            } finally {
                rows.close()
            }
        } finally {
            statement.close()
        }
    }

    companion object {
        internal fun explainSql(statement: String, run: Boolean): String {
            require(!run) { "StarRocks Explain Plan supports static plans." }
            val lexer = StarRocksParserLexer()
            lexer.start(statement)
            var startsWithQuery = false
            var terminated = false
            while (lexer.tokenType != null) {
                when (lexer.tokenType) {
                    TokenType.WHITE_SPACE, SqlTokens.SQL_LINE_COMMENT, SqlTokens.SQL_BLOCK_COMMENT -> Unit
                    SqlTokens.SQL_SEMICOLON -> terminated = true
                    else -> {
                        require(!terminated) { "Explain Plan expects a single query." }
                        if (!startsWithQuery && lexer.tokenText != "(") {
                            require(lexer.tokenText.equals("SELECT", true) || lexer.tokenText.equals("WITH", true)) {
                                "StarRocks Explain Plan expects a SELECT query."
                            }
                            startsWithQuery = true
                        }
                    }
                }
                lexer.advance()
            }
            require(startsWithQuery) { "StarRocks Explain Plan expects a SELECT query." }
            return "EXPLAIN COSTS $statement"
        }
    }
}

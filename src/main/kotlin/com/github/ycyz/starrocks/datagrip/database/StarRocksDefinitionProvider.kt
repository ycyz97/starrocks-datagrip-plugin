package com.github.ycyz.starrocks.datagrip.database

import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Area.DEFINITION
import com.intellij.database.dataSource.DatabaseConnectionCore
import com.intellij.database.dialects.AbstractDefinitionProvider
import com.intellij.database.model.DasObject
import com.intellij.database.model.ObjectKind
import com.intellij.database.util.DasUtil
import com.intellij.util.PairConsumer

class StarRocksDefinitionProvider : AbstractDefinitionProvider() {
    override fun isSupported(obj: DasObject): Boolean {
        return obj.kind in SUPPORTED_KINDS
    }

    override fun fetchSources(
        objects: Iterable<DasObject>,
        connection: DatabaseConnectionCore,
        consumer: PairConsumer<DasObject, Any>
    ) {
        val remoteConnection = connection.remoteConnection
        objects.filter(::isSupported).forEach { obj ->
            val name = qualifiedName(obj)
            StarRocksDiagnostics.operation(
                DEFINITION, "showCreate",
                details = { "kind=${obj.kind} object=${StarRocksDiagnostics.label(name)}" },
                result = { "found=$it" },
            ) {
                val statementText = StarRocksDdlStatements.showCreateStatement(obj.kind, name)
                val statement = remoteConnection.createStatement()
                try {
                    val resultSet = statement.executeQuery(statementText)
                    try {
                        val found = resultSet.next()
                        if (found) consumer.consume(obj, resultSet.getString(2) ?: resultSet.getString(1))
                        found
                    } finally {
                        resultSet.close()
                    }
                } finally {
                    statement.close()
                }
            }
        }
    }

    private fun qualifiedName(obj: DasObject): String {
        val schema = DasUtil.getSchema(obj).takeIf { it.isNotBlank() }
        val catalog = DasUtil.getCatalog(obj).takeIf { it.isNotBlank() && it != schema }
        return listOfNotNull(catalog, schema, obj.name)
            .joinToString(".") { quoteIdentifier(it) }
    }

    companion object {
        private val SUPPORTED_KINDS: Set<ObjectKind> = setOf(
            ObjectKind.TABLE,
            ObjectKind.VIEW,
            ObjectKind.MAT_VIEW
        )

        fun quoteIdentifier(identifier: String): String {
            if (identifier.startsWith("`") && identifier.endsWith("`")) {
                return identifier
            }
            return "`" + identifier.replace("`", "``") + "`"
        }
    }
}

object StarRocksDdlStatements {
    fun showCreateStatement(kind: ObjectKind, qualifiedName: String): String {
        return when (kind) {
            ObjectKind.MAT_VIEW -> "SHOW CREATE MATERIALIZED VIEW $qualifiedName"
            // SHOW CREATE TABLE preserves native DDL for both types grouped as VIEW.
            // SHOW CREATE VIEW would downgrade an MV to a plain CREATE VIEW string.
            ObjectKind.VIEW -> "SHOW CREATE TABLE $qualifiedName"
            else -> "SHOW CREATE TABLE $qualifiedName"
        }
    }
}

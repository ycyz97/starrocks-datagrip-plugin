package com.github.ycyz.starrocks.datagrip.diagnostics

import com.intellij.database.util.ObjectPath
import com.intellij.database.util.SearchPath

internal object StarRocksSessionDiagnostics {
    @JvmStatic
    fun describe(path: SearchPath?): String {
        if (path == null) return "<absent>"
        return SearchPath.getElements(path).take(5).joinToString(",") { element ->
            generateSequence(element) { it.parent }.take(4).toList().asReversed()
                .joinToString("/") { part -> "${part.kind}:${StarRocksDiagnostics.label(part.name)}" }
        }.ifEmpty { "<empty>" }
    }
}

package com.github.ycyz.starrocks.datagrip.diagnostics

import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Area.ANALYSIS
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Area.SESSION
import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.codeInsight.daemon.impl.DaemonCodeAnalyzerEx
import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.codeInsight.daemon.impl.HighlightInfoType
import com.intellij.database.console.JdbcConsoleProviderCore
import com.intellij.database.psi.DbDataSource
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import com.intellij.sql.database.SqlDataSource
import com.intellij.sql.psi.SqlCompositeElementTypes
import com.intellij.sql.psi.SqlReferenceExpression
import com.intellij.sql.psi.impl.SqlImplUtil
import java.util.WeakHashMap

/** Observes the IDE's completed checks without running a second SQL inspection or resolving any references. */
class StarRocksAnalysisDiagnostics(private val project: Project) : DaemonCodeAnalyzer.DaemonListener {
    private class FileAnalysis {
        var startedAt = 0L
        var lastStart = 0L
        var lastReport = 0L
        var lastResult: List<String>? = null
        var lastSessionContext: String? = null
    }

    private val files = WeakHashMap<VirtualFile, FileAnalysis>()

    override fun daemonStarting(fileEditors: Collection<FileEditor>) {
        if (!StarRocksDiagnostics.enabled(ANALYSIS) || project.isDisposed) return
        val now = System.nanoTime()
        for ((editor, file) in starRocksFiles(fileEditors)) {
            val state = files.getOrPut(editor.file) { FileAnalysis() }
            state.startedAt = now
            if (state.lastStart == 0L || StarRocksDiagnostics.elapsedMs(state.lastStart) >= REPEAT_INTERVAL_MS) {
                state.lastStart = now
                StarRocksDiagnostics.log(ANALYSIS, "status=started file=${StarRocksDiagnostics.label(file.name)}")
            }
        }
    }

    override fun daemonFinished(fileEditors: Collection<FileEditor>) {
        if (project.isDisposed) return
        val analysisEnabled = StarRocksDiagnostics.enabled(ANALYSIS)
        val sessionEnabled = StarRocksDiagnostics.enabled(SESSION)
        if (!analysisEnabled && !sessionEnabled) {
            files.clear()
            return
        }
        for ((editor, file) in starRocksFiles(fileEditors)) {
            val state = files.getOrPut(editor.file) { FileAnalysis() }
            val elapsed = state.startedAt.takeUnless { it == 0L }?.let(StarRocksDiagnostics::elapsedMs)
            state.startedAt = 0L
            ReadAction.computeBlocking<Unit, RuntimeException> {
                if (!file.isValid) return@computeBlocking
                val sources = SqlImplUtil.getDataSources(file).take(5)
                if (sessionEnabled) reportSession(editor, file, sources, state)
                else state.lastSessionContext = null
                if (analysisEnabled) report(editor, file, sources, state, elapsed)
                else state.lastResult = null
            }
        }
    }

    override fun daemonCanceled(reason: String, fileEditors: Collection<FileEditor>) {
        if (!StarRocksDiagnostics.enabled(ANALYSIS) || project.isDisposed) return
        for (editor in fileEditors) {
            val state = files[editor.file] ?: continue
            val elapsed = state.startedAt.takeUnless { it == 0L }?.let(StarRocksDiagnostics::elapsedMs)
            state.startedAt = 0L
            if (elapsed != null && elapsed >= SLOW_ANALYSIS_MS) {
                StarRocksDiagnostics.log(ANALYSIS, "status=cancelled file=${StarRocksDiagnostics.label(editor.file.name)} elapsedMs=$elapsed")
            }
        }
    }

    private fun starRocksFiles(editors: Collection<FileEditor>): List<Pair<TextEditor, PsiFile>> =
        ReadAction.computeBlocking<List<Pair<TextEditor, PsiFile>>, RuntimeException> {
            val manager = PsiDocumentManager.getInstance(project)
            editors.filterIsInstance<TextEditor>().distinctBy { it.file }.mapNotNull { editor ->
                val file = manager.getCachedPsiFile(editor.editor.document) ?: return@mapNotNull null
                if (SqlImplUtil.getSqlDialectSafe(file) == StarRocksDialect.INSTANCE) editor to file else null
            }
        }

    private fun reportSession(editor: TextEditor, file: PsiFile, sources: List<DbDataSource>, state: FileAnalysis) {
        val topLevelFile = SqlImplUtil.getTopLevelFile(file) ?: editor.file
        val console = JdbcConsoleProviderCore.getValidConsole(project, topLevelFile)
        val source = console?.dataSource?.name?.let(StarRocksDiagnostics::label) ?: "-"
        val parents = sources.mapNotNull { dataSource ->
            val ddl = dataSource.delegateDataSource as? SqlDataSource ?: return@mapNotNull null
            val parent = ddl.parentDataSource?.name?.let(StarRocksDiagnostics::label) ?: "<absent>"
            "${StarRocksDiagnostics.label(dataSource.name)}->$parent"
        }.joinToString(",")
        val context = "sources=[${describeSources(sources)}] parents=[$parents] " +
            "attached=${console != null} sessionSource=$source searchPath=${StarRocksSessionDiagnostics.describe(console?.searchPath)}"
        if (state.lastSessionContext == context) return
        state.lastSessionContext = context
        StarRocksDiagnostics.log(SESSION, "editorContext file=${StarRocksDiagnostics.label(file.name)} " +
            "documentStamp=${editor.editor.document.modificationStamp} $context")
    }

    private fun describeSources(sources: List<DbDataSource>): String = sources.joinToString(",") {
        val type = if (it.delegateDataSource is SqlDataSource) "ddl" else "db"
        "$type:${StarRocksDiagnostics.label(it.name)}"
    }

    private fun report(editor: TextEditor, file: PsiFile, dataSources: List<DbDataSource>, state: FileAnalysis, elapsed: Long?) {
        val document = editor.editor.document
        val syntax = linkedSetOf<String>()
        val references = linkedSetOf<String>()
        DaemonCodeAnalyzerEx.processHighlights(
            document, project, HighlightSeverity.WEAK_WARNING, 0, document.textLength,
        ) { info ->
            val toolId = info.inspectionToolId
            if (toolId != "SqlResolveInspection" && (toolId != null || info.type != HighlightInfoType.ERROR)) {
                return@processHighlights true
            }
            val problems = if (toolId == null) syntax else references
            if (problems.size < MAX_PROBLEMS) {
                problems.add(describeProblem(file, document, info))
            }
            syntax.size < MAX_PROBLEMS || references.size < MAX_PROBLEMS
        }

        val sources = describeSources(dataSources)
        val problems = (syntax + references).sorted()
        val result = listOf(sources) + problems
        val slow = elapsed != null && elapsed >= SLOW_ANALYSIS_MS
        val repeatedSlow = slow && StarRocksDiagnostics.elapsedMs(state.lastReport) >= REPEAT_INTERVAL_MS
        if (result == state.lastResult && !repeatedSlow) return
        state.lastResult = result
        state.lastReport = System.nanoTime()
        val context = "file=${StarRocksDiagnostics.label(file.name)} documentStamp=${document.modificationStamp} sources=[$sources]"
        StarRocksDiagnostics.log(ANALYSIS, "status=finished $context elapsedMs=${elapsed ?: "-"} slow=$slow" +
            " syntax=${syntax.size} resolve=${references.size} sampleLimit=$MAX_PROBLEMS")
        problems.forEach { StarRocksDiagnostics.log(ANALYSIS, "problem $context $it") }
    }

    companion object {
        private const val SLOW_ANALYSIS_MS = 1_000L
        private const val REPEAT_INTERVAL_MS = 30_000L
        private const val MAX_PROBLEMS = 6

        internal fun describeProblem(file: PsiFile, document: Document, info: HighlightInfo): String {
            val offset = info.startOffset.coerceIn(0, document.textLength)
            val line = document.getLineNumber(offset)
            val position = "${line + 1}:${offset - document.getLineStartOffset(line) + 1}"
            if (info.inspectionToolId == null) return "kind=syntax position=$position"

            val reference = generateSequence(file.findElementAt(offset)) { it.parent }
                .filterIsInstance<SqlReferenceExpression>()
                .firstOrNull { referenceKind(it) != "reference" }
            val name = generateSequence(reference) { it.qualifierExpression as? SqlReferenceExpression }
                .take(4).mapNotNull { it.name }.toList().asReversed().joinToString(".")
            return "kind=${referenceKind(reference)} position=$position" +
                " name=${StarRocksDiagnostics.label(name.ifEmpty { "-" })} severity=${info.severity}"
        }

        private fun referenceKind(reference: SqlReferenceExpression?): String = when (reference?.node?.elementType) {
            SqlCompositeElementTypes.SQL_TABLE_REFERENCE -> "table"
            SqlCompositeElementTypes.SQL_COLUMN_REFERENCE -> "column"
            else -> "reference"
        }
    }
}

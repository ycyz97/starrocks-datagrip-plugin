package com.github.ycyz.starrocks.datagrip.completion

import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics
import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionInitializationContext
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.lookup.Lookup
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.Key
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.sql.psi.SqlQueryExpression
import com.intellij.sql.psi.SqlReferenceExpression
import com.intellij.sql.psi.impl.SqlImplUtil
import com.intellij.util.concurrency.AppExecutorUtil
import java.lang.management.ManagementFactory
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Opt-in observation of the existing completion pipeline; never resolves extra symbols. */
class StarRocksCompletionDiagnostics : CompletionContributor(), DumbAware {
    override fun beforeCompletion(context: CompletionInitializationContext) {
        if (!enabled() || !applies(context.file)) return
        val id = sequence.incrementAndGet()
        context.editor.putUserData(initializationId, id)
        log("init id=$id editor=${System.identityHashCode(context.editor)} offset=${context.startOffset} " +
            "stamp=${context.editor.document.modificationStamp}")
    }

    override fun fillCompletionVariants(parameters: CompletionParameters, result: CompletionResultSet) {
        if (!enabled() || !applies(parameters.originalFile)) return
        val id = sequence.incrementAndGet()
        val start = System.nanoTime()
        val worker = Thread.currentThread()
        val finished = AtomicBoolean(false)
        val sampleCount = AtomicInteger()
        val phase = AtomicReference("context")
        val count = AtomicInteger()
        var status = "completed"
        val names = ArrayList<String>(12)
        log("start id=$id init=${parameters.editor.getUserData(initializationId)} " +
            "auto=${parameters.isAutoPopup} invocation=${parameters.invocationCount} " +
            "offset=${parameters.offset} prefix=${redact(result.prefixMatcher.prefix)} " +
            "thread=${worker.name} stamp=${parameters.editor.document.modificationStamp}")
        val watchdog = AppExecutorUtil.getAppScheduledExecutorService().scheduleWithFixedDelay({
            if (!finished.get() && sampleCount.incrementAndGet() <= 4) {
                // Platform providers can run in parallel. Include their SQL/lookup
                // workers, not just the caller waiting for the parallel pipeline.
                @Suppress("DEPRECATION")
                val threads = ManagementFactory.getThreadMXBean().dumpAllThreads(false, false, 60)
                    .filter { info -> info.threadId == worker.id || info.stackTrace.any {
                        it.className.startsWith("com.intellij.sql.") ||
                            it.className.startsWith("com.intellij.codeInsight.completion.") ||
                            it.className.startsWith("com.intellij.codeInsight.lookup.")
                    } }
                    .sortedBy { if (it.threadId == worker.id) 0 else 1 }.take(6)
                if (!finished.get()) {
                    for (info in threads) {
                        log("slow id=$id elapsedMs=${elapsed(start)} phase=${phase.get()} " +
                            "thread=${info.threadName} state=${info.threadState} " +
                            "lock=${info.lockName} owner=${info.lockOwnerName}\n" +
                            info.stackTrace.joinToString("\n") { "    at $it" })
                    }
                }
            }
        }, 500, 1500, TimeUnit.MILLISECONDS)
        try {
            val position = parameters.position
            val ancestors = generateSequence(position) { it.parent }.take(24).toList()
            val ref = ancestors.filterIsInstance<SqlReferenceExpression>().firstOrNull()
            val query = ancestors.filterIsInstance<SqlQueryExpression>().firstOrNull()
            val select = query?.selectClause
            val item = select?.expressions?.indexOfFirst { PsiTreeUtil.isAncestor(it, position, false) }
            log("context id=$id language=${position.language.id} ref=${ref?.node?.elementType} " +
                "kind=${ref?.kind} qualifier=${text(ref?.qualifierExpression)} item=${item?.plus(1)} " +
                "queryDepth=${ancestors.count { it is SqlQueryExpression }} " +
                "from=${text(query?.tableExpression?.fromClause?.fromExpression)} " +
                "parents=${ancestors.take(12).joinToString("/") { it.node?.elementType.toString() }}")
            phase.set("remainingContributors")
            result.runRemainingContributors(parameters, { candidate ->
                val index = count.incrementAndGet()
                if (index == 1) log("first id=$id elapsedMs=${elapsed(start)}")
                if (index <= 12) synchronized(names) { names += redact(candidate.lookupElement.lookupString) }
                result.passResult(candidate)
            })
        } catch (error: Throwable) {
            status = if (error is ProcessCanceledException || error is CancellationException) "cancelled" else "failed"
            log("exception id=$id type=${error.javaClass.name}")
            throw error
        } finally {
            finished.set(true)
            watchdog.cancel(false)
            val sampleNames = synchronized(names) { names.toList() }
            log("end id=$id status=$status elapsedMs=${elapsed(start)} count=${count.get()} samples=$sampleNames")
        }
    }

    companion object {
        private val sequence = AtomicLong()
        private val initializationId = Key.create<Long>("starrocks.completion.diagnostic.init")
        fun enabled(): Boolean = StarRocksDiagnostics.enabled(StarRocksDiagnostics.Area.COMPLETION)
        fun log(message: String) = StarRocksDiagnostics.log(StarRocksDiagnostics.Area.COMPLETION, message)

        internal fun lookupEvent(lookup: Lookup, event: String) {
            if (!accepts(lookup)) return
            log("lookup event=$event lookup=${System.identityHashCode(lookup)} " +
                "init=${lookup.editor.getUserData(initializationId)} editor=${System.identityHashCode(lookup.editor)}")
        }

        internal fun accepts(lookup: Lookup): Boolean = enabled() && lookup.psiFile?.let(::applies) == true

        private fun applies(file: PsiFile): Boolean = SqlImplUtil.getSqlDialectSafe(file) == StarRocksDialect.INSTANCE
        private fun elapsed(start: Long): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
        internal fun redact(value: String): String = StarRocksDiagnostics.redact(value)

        private fun text(element: PsiElement?): String {
            if (element == null) return "<none>"
            // Read a bounded slice, rather than materializing a potentially large derived query.
            val range = element.textRange
            val chars = element.containingFile.viewProvider.document?.immutableCharSequence ?: return "<no-document>"
            val end = minOf(range.endOffset, range.startOffset + 520, chars.length)
            return redact(chars.subSequence(range.startOffset, end).toString()).replace('\n', ' ').replace('\r', ' ')
        }
    }
}

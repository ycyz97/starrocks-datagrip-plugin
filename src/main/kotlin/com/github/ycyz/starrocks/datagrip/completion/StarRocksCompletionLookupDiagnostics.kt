package com.github.ycyz.starrocks.datagrip.completion

import com.intellij.codeInsight.lookup.Lookup
import com.intellij.codeInsight.lookup.LookupEvent
import com.intellij.codeInsight.lookup.LookupListener
import com.intellij.codeInsight.lookup.LookupManagerListener
import java.util.concurrent.atomic.AtomicBoolean

/** UI events distinguish candidate generation from a popup which never shows results. */
class StarRocksCompletionLookupDiagnostics : LookupManagerListener {
    override fun activeLookupChanged(oldLookup: Lookup?, newLookup: Lookup?) {
        if (newLookup == null || !StarRocksCompletionDiagnostics.accepts(newLookup)) return
        StarRocksCompletionDiagnostics.lookupEvent(newLookup, "created")
        val first = AtomicBoolean()
        newLookup.addLookupListener(object : LookupListener {
            override fun lookupShown(event: LookupEvent) {
                StarRocksCompletionDiagnostics.lookupEvent(newLookup, "shown")
            }

            override fun firstElementShown() {
                if (first.compareAndSet(false, true)) {
                    StarRocksCompletionDiagnostics.lookupEvent(newLookup, "firstElementShown")
                }
            }

            override fun itemSelected(event: LookupEvent) {
                StarRocksCompletionDiagnostics.lookupEvent(newLookup, "selected")
            }

            override fun lookupCanceled(event: LookupEvent) {
                StarRocksCompletionDiagnostics.lookupEvent(newLookup, "cancelled")
            }
        })
    }
}

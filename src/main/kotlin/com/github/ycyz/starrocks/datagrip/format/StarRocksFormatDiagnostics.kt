package com.github.ycyz.starrocks.datagrip.format

import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics
import com.github.ycyz.starrocks.datagrip.diagnostics.StarRocksDiagnostics.Area.FORMAT
import com.github.ycyz.starrocks.datagrip.dialect.StarRocksDialect
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.codeStyle.CodeStyleSettings
import com.intellij.psi.impl.source.codeStyle.PostFormatProcessor
import com.intellij.sql.psi.impl.SqlImplUtil

class StarRocksFormatDiagnostics : PostFormatProcessor {
    override fun processElement(element: PsiElement, settings: CodeStyleSettings): PsiElement {
        if (StarRocksDiagnostics.enabled(FORMAT)) report(element.containingFile, element.textLength)
        return element
    }

    override fun processText(file: PsiFile, range: TextRange, settings: CodeStyleSettings): TextRange {
        if (StarRocksDiagnostics.enabled(FORMAT)) report(file, range.length)
        return range
    }

    private fun report(file: PsiFile?, length: Int) {
        if (file == null || SqlImplUtil.getSqlDialectSafe(file) != StarRocksDialect.INSTANCE) return
        StarRocksDiagnostics.log(FORMAT, "status=formatted file=${StarRocksDiagnostics.label(file.name)} characters=$length")
    }
}

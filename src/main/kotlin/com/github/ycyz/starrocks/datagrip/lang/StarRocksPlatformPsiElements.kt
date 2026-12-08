package com.github.ycyz.starrocks.datagrip.lang

import com.intellij.database.types.DasType
import com.intellij.database.types.DasTypeSystemBase
import com.intellij.database.model.ObjectKind
import com.intellij.psi.PsiElement
import com.intellij.psi.ResolveState
import com.intellij.psi.tree.IElementType
import com.intellij.sql.psi.SqlColumnAliasDefinition
import com.intellij.sql.psi.SqlFromClause
import com.intellij.sql.psi.SqlIdentifier
import com.intellij.sql.psi.SqlNameElement
import com.intellij.sql.psi.SqlScopeProcessor
import com.intellij.sql.psi.SqlTypeElement
import com.intellij.sql.psi.impl.SqlAsExpressionImpl
import com.intellij.sql.psi.impl.SqlColumnAliasListImpl
import com.intellij.sql.psi.impl.SqlCompositeElementImpl
import com.intellij.sql.psi.impl.SqlDefinitionImpl
import com.intellij.sql.psi.impl.SqlImplUtil

internal class StarRocksAsExpression(type: IElementType) : SqlAsExpressionImpl(type)

internal class StarRocksPivotClause(type: IElementType) : SqlCompositeElementImpl(type) {
    override fun processDeclarations(
        processor: SqlScopeProcessor,
        state: ResolveState,
        lastParent: PsiElement?,
        place: PsiElement
    ): Boolean {
        // The platform hides the FROM source from its own children by default.
        // PIVOT expressions read the source columns from that same FROM clause.
        val fromClause = parent as? SqlFromClause
        return super.processDeclarations(processor, state, lastParent, place) &&
            (fromClause == null || SqlImplUtil.processFromReferences(processor, state, fromClause.fromExpression, place, this))
    }
}

/**
 * Column aliases in a table alias list are ordinary AST PSI in this dialect.
 * The platform implementation is stub-backed and cannot be constructed for a
 * Grammar-Kit element type, so expose the same SQL PSI contract without a stub.
 */
internal class StarRocksColumnAliasDefinition(type: IElementType) :
    SqlDefinitionImpl(type),
    SqlColumnAliasDefinition {

    override fun getNameElement(): SqlIdentifier =
        findChildByClass(SqlIdentifier::class.java)
            ?: error("A column alias definition must contain an SQL identifier")

    override fun isPlainIdentifier(): Boolean = nameElement.isPlainIdentifier

    override fun isQuotedIdentifier(): Boolean = nameElement.isQuotedIdentifier

    override fun setName(name: String): SqlNameElement = nameElement.setName(name)

    override fun getTypeElement(): SqlTypeElement? = null

    override fun getKind(): ObjectKind = ObjectKind.COLUMN

    override fun isNotNull(): Boolean = false

    override fun getDefault(): String? = null

    override fun getDasType(): DasType =
        (parent as? SqlColumnAliasListImpl)?.getAliasedDasType(this)
            ?: DasTypeSystemBase.UNKNOWN
}

package com.github.ycyz.starrocks.datagrip.database.plan

import com.intellij.database.plan.PlanModel
import com.intellij.database.plan.PlanModel.Feature
import com.intellij.database.plan.PlanModel.GenericNode
import com.intellij.database.plan.PlanModel.NodeType
import java.util.EnumSet

internal object StarRocksExplainPlan {
    private val fragmentHeader = Regex("""^\s*PLAN FRAGMENT\b""", RegexOption.IGNORE_CASE)
    private val operatorHeader = Regex("""^[\s|+-]*(\d+):([\p{Alnum}_]+)(?:\s|$)""")
    private val table = Regex("""^\s*table:\s*(.+?)(?:\s*,\s*rollup:|$)""", RegexOption.IGNORE_CASE)
    private val rollup = Regex("""(?:^\s*|,\s*)rollup:\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val partitions = Regex("""\bpartitions?(?:Ratio)?\s*[=:]\s*(\d+\s*/\s*\d+)""", RegexOption.IGNORE_CASE)
    private val tablets = Regex("""\btablets?(?:Ratio)?\s*[=:]\s*(\d+\s*/\s*\d+)""", RegexOption.IGNORE_CASE)
    private val cardinality = Regex("""^\s*cardinality\s*[=:]\s*(\d+)\s*$""", RegexOption.IGNORE_CASE)

    fun parse(raw: String): PlanModel {
        val root = PlanModel.createNode(NodeType.ROOT, "StarRocks plan")
        val scans = mutableListOf<GenericNode>()
        var scanId: String? = null
        val lines = mutableListOf<String>()
        for (line in raw.lineSequence()) {
            val operator = operatorHeader.find(line)
            if (operator != null || fragmentHeader.containsMatchIn(line)) {
                scanId?.let { scans.add(scanNode(it, lines)) }
                lines.clear()
                scanId = operator?.takeIf { "scan" in it.groupValues[2].lowercase() }?.groupValues?.get(1)
            }
            if (scanId != null) lines.add(line)
        }
        scanId?.let { scans.add(scanNode(it, lines)) }
        if (scans.isEmpty()) root.rawDescription = raw
        root.children = scans.toTypedArray()
        val unsupported = EnumSet.of(Feature.STARTUP_COST, Feature.TOTAL_COST)
        if (scans.none { it.planNumRows != null }) unsupported.add(Feature.NUM_ROWS)
        return PlanModel(root, false, unsupported).apply { rawData = raw }
    }

    private fun scanNode(id: String, lines: List<String>): GenericNode {
        val description = lines.joinToString("\n").trimEnd()
        val detail = lines.drop(1).map { it.trimStart(' ', '\t', '|') }
        val relation = detail.firstMatch(table) ?: "Scan"
        val title = buildList {
            add("$id · $relation")
            detail.firstMatch(partitions)?.let { add("partitions $it") }
            detail.firstMatch(tablets)?.let { add("tablets $it") }
            detail.firstMatch(rollup)?.let { add("rollup $it") }
        }.joinToString(" · ")
        return PlanModel.createNode(NodeType.SEQ_SCAN, title).apply {
            planNumRows = detail.firstMatch(cardinality)?.toBigDecimal()
            rawDescription = description
        }
    }

    private fun List<String>.firstMatch(pattern: Regex): String? =
        firstNotNullOfOrNull { pattern.find(it)?.groupValues?.get(1)?.trim() }
}

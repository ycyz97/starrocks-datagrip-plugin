package com.github.ycyz.starrocks.datagrip.database.plan

import com.intellij.database.plan.PlanModel
import com.intellij.database.plan.PlanModel.Feature
import com.intellij.database.plan.PlanModel.GenericNode
import com.intellij.database.plan.PlanModel.NodeType
import com.intellij.database.plan.PlanModel.RefNode
import java.util.EnumSet

internal object StarRocksExplainPlan {
    private val fragmentHeader = Regex("""^\s*PLAN FRAGMENT\b.*""", RegexOption.IGNORE_CASE)
    private val operatorHeader = Regex("""^[ \t]*((?:\|    )*)(\|----)?(\d+):(\S.*)""")
    private val exchangeDestination = Regex("""^\s*(?:output\s+)?exchange id:\s*(\d+)\s*$""", RegexOption.IGNORE_CASE)
    private val table = Regex("""^table:\s*(.+?)(?:\s*,\s*rollup:|$)""", RegexOption.IGNORE_CASE)
    private val rollup = Regex("""^(?:table:.*?,\s*)?rollup:\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val partitions = Regex("""^partitions?(?:Ratio)?\s*[=:]\s*(\d+\s*/\s*\d+)""", RegexOption.IGNORE_CASE)
    private val tablets = Regex("""^(?:partitions?(?:Ratio)?\s*[=:][^,]+,\s*)?tablets?(?:Ratio)?\s*[=:]\s*(\d+\s*/\s*\d+)""", RegexOption.IGNORE_CASE)
    private val cardinality = Regex("""^cardinality\s*[=:]\s*(\d+)\s*$""", RegexOption.IGNORE_CASE)
    private val distribution = Regex("""^distribution type:\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val joinOperation = Regex("""^join op:\s*(.+)$""", RegexOption.IGNORE_CASE)

    fun parse(raw: String): PlanModel {
        val fragments = readFragments(raw)
        val root = PlanModel.createNode(NodeType.ROOT, "StarRocks plan")
        val unsupported = EnumSet.of(Feature.STARTUP_COST, Feature.TOTAL_COST, Feature.NUM_ROWS)
        val producers = fragments.flatMap { fragment -> fragment.exchangeIds.map { it to fragment } }
            .groupBy({ it.first }, { it.second })
        for (fragment in fragments) {
            fragment.node.rawDescription = fragment.header.joinToString("\n").trimEnd()
            for (operator in fragment.operators) {
                val inputs = operator.inputs.map { it.node }.toMutableList()
                if (operator.type == NodeType.NETWORK) {
                    for (producer in producers[operator.id.exchangeId()].orEmpty()) {
                        // Skip links back to the receiving fragment or its ancestors.
                        if (generateSequence(fragment) { it.parent }.any { it === producer }) continue
                        if (producer.parent == null) {
                            producer.parent = fragment
                            inputs.add(producer.node)
                        } else {
                            inputs.add(RefNode(producer.node, NodeType.REUSE))
                        }
                    }
                }
                operator.node.children = inputs.toTypedArray()
                if (operator.node.planNumRows != null) unsupported.remove(Feature.NUM_ROWS)
            }
            fragment.node.children = fragment.roots.map { it.node }.toTypedArray()
        }
        root.children = fragments.filter { it.parent == null }.map { it.node }.toTypedArray()
        if (fragments.isEmpty()) root.rawDescription = raw
        return PlanModel(root, false, unsupported).apply { rawData = raw }
    }

    private fun readFragments(raw: String): List<Fragment> {
        val fragments = mutableListOf<Fragment>()
        var fragment: Fragment? = null
        var operator: Operator? = null
        for (line in raw.lineSequence()) {
            if (fragmentHeader.matches(line.trimEnd())) {
                fragment = Fragment(line.trim()).also(fragments::add)
                operator = null
                fragment.header.add(line)
                continue
            }
            val match = operatorHeader.matchEntire(line.trimEnd())
            if (match != null) {
                val (prefix, branch, id, name) = match.destructured
                val current = fragment ?: Fragment("Plan operators").also {
                    fragments.add(it)
                    fragment = it
                }
                operator = Operator(id, name, mutableListOf(line))
                current.addOperator(operator, prefix.count { it == '|' }, branch.isNotEmpty())
            } else if (operator != null) {
                operator.lines.add(line)
            } else if (fragment != null) {
                fragment.header.add(line)
                exchangeDestination.matchEntire(line)?.groupValues?.get(1)?.exchangeId()?.let(fragment.exchangeIds::add)
            }
        }
        return fragments.filter { it.operators.isNotEmpty() }
    }

    private class Fragment(title: String) {
        val node: GenericNode = PlanModel.createNode(NodeType.SUBPLAN, title)
        val header = mutableListOf<String>()
        val roots = mutableListOf<Operator>()
        val operators = mutableListOf<Operator>()
        val exchangeIds = linkedSetOf<String>()
        var parent: Fragment? = null
        private val lastAtDepth = mutableListOf<Operator>()

        fun addOperator(operator: Operator, prefixDepth: Int, branch: Boolean) {
            // StarRocks prints side inputs at |----, then input 0 at the parent's indentation.
            val depth = if (branch) prefixDepth + 1 else prefixDepth
            val parentDepth = if (branch) prefixDepth else depth
            val inputParent = lastAtDepth.getOrNull(parentDepth)
            val index = depth.coerceAtMost(lastAtDepth.size)
            while (lastAtDepth.size > index) lastAtDepth.removeAt(lastAtDepth.lastIndex)
            lastAtDepth.add(operator)
            operators.add(operator)
            if (inputParent == null) {
                roots.add(operator)
            } else {
                inputParent.inputs.add(if (branch) inputParent.inputs.size else 0, operator)
            }
        }
    }

    private class Operator(val id: String, private val name: String, val lines: MutableList<String>) {
        val inputs = mutableListOf<Operator>()
        val type = operatorType(name)
        val node: GenericNode by lazy {
            val detail = lines.drop(1).map { it.trimStart(' ', '\t', '|') }
            val title = buildList {
                if (type == NodeType.SEQ_SCAN) {
                    val relation = detail.firstMatch(table) ?: name
                    add("$id · $relation")
                    detail.firstMatch(partitions)?.let { add("partitions $it") }
                    detail.firstMatch(tablets)?.let { add("tablets $it") }
                    detail.firstMatch(rollup)?.let { add("rollup $it") }
                } else {
                    add("$id · $name")
                    detail.firstMatch(distribution)?.let(::add)
                    detail.firstMatch(joinOperation)?.let(::add)
                }
            }.joinToString(" · ")
            PlanModel.createNode(type, title).apply {
                planNumRows = detail.firstMatch(cardinality)?.toBigDecimal()
                rawDescription = lines.joinToString("\n").trimEnd()
            }
        }
    }

    private fun operatorType(name: String): NodeType {
        val label = name.uppercase()
        return when {
            label == "EXCHANGE" || label == "MERGING-EXCHANGE" -> NodeType.NETWORK
            label.startsWith("AGGREGATE") -> NodeType.AGGREGATE
            label.startsWith("HASH JOIN") -> NodeType.HASH_JOIN
            "JOIN" in label -> NodeType.JOIN
            "SCAN" in label -> NodeType.SEQ_SCAN
            label.startsWith("SORT") -> NodeType.SORT
            label.startsWith("UNION") -> NodeType.UNION
            label.startsWith("FILTER") -> NodeType.FILTER
            else -> NodeType.OPERATION
        }
    }

    private fun String.exchangeId(): String = trimStart('0').ifEmpty { "0" }

    private fun List<String>.firstMatch(pattern: Regex): String? =
        firstNotNullOfOrNull { pattern.find(it)?.groupValues?.get(1)?.trim() }
}

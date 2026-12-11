package com.github.ycyz.starrocks.datagrip.database.plan

import com.github.ycyz.starrocks.datagrip.database.StarRocksDbms
import com.intellij.database.dataSource.LocalDataSource
import com.intellij.database.plan.ExplainPlanProvider
import com.intellij.database.plan.PlanModel.NodeType
import com.intellij.database.plan.PlanModel.RefNode
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.junit.Assert.assertThrows

class StarRocksExplainPlanTest : BasePlatformTestCase() {
    fun testNativeExplainActionFindsStarRocksProvider() {
        val source = LocalDataSource.temporary().apply { info.setDbms(StarRocksDbms.INSTANCE) }
        assertInstanceOf(ExplainPlanProvider.getDefaultProvider(source), StarRocksExplainPlanProvider::class.java)
    }

    fun testExplainsOneQueryWithoutChangingItsText() {
        val query = "/* hint */ WITH src AS (SELECT ';' AS value) SELECT value FROM src; -- comment"
        assertEquals("EXPLAIN COSTS $query", StarRocksExplainPlanProvider.explainSql(query, false))
        val requests = listOf("SELECT 1; SET CATALOG fake", "EXPLAIN ANALYZE SELECT 1", "INSERT INTO t VALUES (1)")
        for (request in requests) {
            assertRejected(request, false)
        }
        assertRejected("SELECT 1", true)
    }

    fun testJoinAndAggregationKeepInputsAcrossFragments() {
        val raw = """
            PLAN FRAGMENT 0(F01)
              5:AGGREGATE (merge finalize)
              3:HASH JOIN
              |  join op: INNER JOIN (BROADCAST)
              |
              |----0:EXCHANGE
              |       distribution type: BROADCAST
              |
              4:OlapScanNode
                 table: orders, rollup: orders_daily
                 Predicates: 1: order_date = '2026-12-07'
                 partitionsRatio=1/90, tabletsRatio=8/8
                 actualRows=90, avgRowSize=12.0
                 cardinality: 42

            PLAN FRAGMENT 1(F00)
              OutPut Exchange Id: 00
              2:OlapScanNode
                 TABLE: orders
                 partitions=7/90
                 rollup: orders
                 tabletRatio=56/56
        """.trimIndent()
        val plan = StarRocksExplainPlan.parse(raw)
        val fragment = plan.root.children.single()
        val aggregate = fragment.children.single()
        val join = aggregate.children.single()
        val (left, exchange) = join.children
        val right = exchange.children.single().children.single()

        assertEquals(raw, plan.rawData)
        assertFalse(plan.isActual)
        assertEquals(NodeType.AGGREGATE, aggregate.type)
        assertEquals(NodeType.HASH_JOIN, join.type)
        assertEquals("3 · HASH JOIN · INNER JOIN (BROADCAST)", join.title)
        assertEquals(2, join.children.size)
        assertEquals("4 · orders · partitions 1/90 · tablets 8/8 · rollup orders_daily", left.title)
        assertEquals(42.toBigDecimal(), left.planNumRows)
        assertNull(left.actualNumRows)
        assertTrue(left.rawDescription.contains("Predicates: 1: order_date"))
        assertEquals(NodeType.NETWORK, exchange.type)
        assertEquals("0 · EXCHANGE · BROADCAST", exchange.title)
        assertEquals("PLAN FRAGMENT 1(F00)", exchange.children.single().title)
        assertEquals("2 · orders · partitions 7/90 · tablets 56/56 · rollup orders", right.title)
        assertNull(right.planNumRows)
    }

    fun testNestedBranchesAndSharedExchangeProducer() {
        val raw = """
            PLAN FRAGMENT 0
              9:HASH JOIN
              |----8:HASH JOIN
              |    |----7:EXCHANGE
              |    6:MERGING-EXCHANGE
              5:OlapScanNode
            PLAN FRAGMENT 1
              MULTI CAST DATA SINK
                EXCHANGE ID: 06
                EXCHANGE ID: 07
              4:AGGREGATE
              3:OlapScanNode
        """.trimIndent()
        val plan = StarRocksExplainPlan.parse(raw)
        val outerJoin = plan.root.children.single().children.single()
        val (left, innerJoin) = outerJoin.children
        val (firstInput, secondInput) = innerJoin.children
        val reuse = assertInstanceOf(firstInput.children.single(), RefNode::class.java)
        val producer = secondInput.children.single()

        assertEquals("5 · OlapScanNode", left.title)
        assertEquals("6 · MERGING-EXCHANGE", firstInput.title)
        assertEquals("7 · EXCHANGE", secondInput.title)
        assertEquals("PLAN FRAGMENT 1", producer.title)
        assertSame(producer, reuse.ref)
        assertEquals("3 · OlapScanNode", producer.children.single().children.single().title)
    }

    fun testUnknownPlanStillShowsOriginalText() {
        val raw = "PLAN NOT AVAILABLE"
        val plan = StarRocksExplainPlan.parse(raw)

        assertEquals(0, plan.root.children.size)
        assertEquals(raw, plan.root.rawDescription)
        assertEquals(raw, plan.rawData)
    }

    private fun assertRejected(request: String, run: Boolean) {
        assertThrows(IllegalArgumentException::class.java) { StarRocksExplainPlanProvider.explainSql(request, run) }
    }
}

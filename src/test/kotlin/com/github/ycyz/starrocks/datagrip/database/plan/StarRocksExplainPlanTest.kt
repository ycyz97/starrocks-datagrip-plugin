package com.github.ycyz.starrocks.datagrip.database.plan

import com.github.ycyz.starrocks.datagrip.database.StarRocksDbms
import com.intellij.database.dataSource.LocalDataSource
import com.intellij.database.plan.ExplainPlanProvider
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

    fun testScanSummariesKeepEachOperatorAndTheRawPlan() {
        val raw = """
            PLAN FRAGMENT 0(F01)
              5:AGGREGATE (merge finalize)
              4:OlapScanNode
                 table: orders, rollup: orders_daily
                 Predicates: 1: order_date = '2026-12-07'
                 partitionsRatio=1/90, tabletsRatio=8/8
                 actualRows=90, avgRowSize=12.0
                 cardinality: 42

            PLAN FRAGMENT 1(F00)
              |----2:OlapScanNode
              |    TABLE: orders
              |    partitions=7/90
              |    rollup: orders
              |    tabletRatio=56/56
              0:EXCHANGE
        """.trimIndent()
        val plan = StarRocksExplainPlan.parse(raw)
        val scans = plan.root.children

        assertEquals(raw, plan.rawData)
        assertFalse(plan.isActual)
        assertEquals(2, scans.size)
        assertEquals("4 · orders · partitions 1/90 · tablets 8/8 · rollup orders_daily", scans[0].title)
        assertEquals(42.toBigDecimal(), scans[0].planNumRows)
        assertNull(scans[0].actualNumRows)
        assertTrue(scans[0].rawDescription.contains("Predicates: 1: order_date"))
        assertEquals("2 · orders · partitions 7/90 · tablets 56/56 · rollup orders", scans[1].title)
        assertNull(scans[1].planNumRows)
    }

    fun testPlanWithoutScansStillShowsOriginalText() {
        val raw = "PLAN FRAGMENT 0\n  0:UNION"
        val plan = StarRocksExplainPlan.parse(raw)

        assertEquals(0, plan.root.children.size)
        assertEquals(raw, plan.root.rawDescription)
        assertEquals(raw, plan.rawData)
    }

    private fun assertRejected(request: String, run: Boolean) {
        assertThrows(IllegalArgumentException::class.java) { StarRocksExplainPlanProvider.explainSql(request, run) }
    }
}

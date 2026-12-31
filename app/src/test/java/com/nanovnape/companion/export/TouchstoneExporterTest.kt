package com.nanovnape.companion.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchstoneExporterTest {

    @Test
    fun formatsS1pHeaderAndRows() {
        val sweep = SweepData(
            frequenciesHz = listOf(144_000_000.0, 146_000_000.0),
            s11 = listOf(ComplexS(0.1, -0.2), ComplexS(-0.05, 0.02))
        )

        val text = TouchstoneExporter.formatS1p(sweep)
        val lines = text.lines().filter { it.isNotBlank() }

        assertTrue(lines.contains("# Hz S RI R 50"))
        assertEquals(4, lines.size)
        assertTrue(lines[2].startsWith("144000000.000000 0.10000000 -0.20000000"))
    }

    @Test
    fun formatsS2pWithZeroPlaceholderForS12AndS22() {
        val sweep = SweepData(
            frequenciesHz = listOf(432_000_000.0),
            s11 = listOf(ComplexS(0.25, -0.1)),
            s21 = listOf(ComplexS(0.8, 0.15))
        )

        val text = TouchstoneExporter.formatS2p(sweep)
        val dataLine = text.lines().last { it.isNotBlank() }

        assertTrue(text.contains("# Hz S RI R 50"))
        assertTrue(dataLine.endsWith("0.80000000 0.15000000 0 0 0 0"))
    }
}

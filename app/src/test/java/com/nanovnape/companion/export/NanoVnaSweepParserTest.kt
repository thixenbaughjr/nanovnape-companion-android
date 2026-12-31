package com.nanovnape.companion.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NanoVnaSweepParserTest {

    @Test
    fun parsesFrequenciesAndStripsPrompts() {
        val raw = """
            frequencies
            140000000
            145000000
            150000000
            ch>
        """.trimIndent()

        val freqs = NanoVnaSweepParser.parseFrequencies(raw)
        assertEquals(listOf(140e6, 145e6, 150e6), freqs)
    }

    @Test
    fun parsesComplexPairsWithScientificNotation() {
        val raw = """
            data 0
            0.5 -0.25
            1.2e-1 3.4e-2
            -0.8 0.1
            ch>
        """.trimIndent()

        val pairs = NanoVnaSweepParser.parseComplexPairs(raw)
        assertEquals(3, pairs.size)
        assertEquals(ComplexS(0.5, -0.25), pairs[0])
        assertEquals(ComplexS(0.12, 0.034), pairs[1])
        assertEquals(ComplexS(-0.8, 0.1), pairs[2])
    }

    @Test
    fun buildsOnePortSweepData() {
        val freqOut = "144000000\n146000000\nch>"
        val s11Out = "0.1 0.2\n-0.1 0.05\nch>"

        val result = NanoVnaSweepParser.buildSweepData(freqOut, s11Out)
        assertTrue(result.isSuccess)
        val sweep = result.getOrThrow()
        assertEquals(2, sweep.frequenciesHz.size)
        assertEquals(2, sweep.s11.size)
        assertTrue(sweep.s21.isEmpty())
    }

    @Test
    fun rejectsMismatchedS11Count() {
        val freqOut = "144000000\n146000000\nch>"
        val s11Out = "0.1 0.2\nch>"

        val result = NanoVnaSweepParser.buildSweepData(freqOut, s11Out)
        assertTrue(result.isFailure)
    }

    @Test
    fun requiresMatchingS21WhenTwoPortRequested() {
        val freqOut = "144000000\n146000000\nch>"
        val s11Out = "0.1 0.2\n-0.1 0.05\nch>"
        val s21Out = "0.9 0.0\nch>"

        val result = NanoVnaSweepParser.buildSweepData(
            frequenciesOutput = freqOut,
            data0Output = s11Out,
            data1Output = s21Out,
            requireTwoPort = true
        )
        assertTrue(result.isFailure)
    }
}

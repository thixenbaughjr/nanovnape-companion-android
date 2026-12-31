package com.nanovnape.companion.export

import java.util.Locale

data class ComplexS(val real: Double, val imag: Double)

data class SweepData(
    val frequenciesHz: List<Double>,
    val s11: List<ComplexS>,
    val s21: List<ComplexS> = emptyList()
) {
    init {
        require(frequenciesHz.isNotEmpty()) { "Sweep must contain at least one frequency point" }
        require(s11.size == frequenciesHz.size) { "s11 length (${s11.size}) must match frequencies (${frequenciesHz.size})" }
    }
}

/**
 * Formats calibrated NanoVNA sweep arrays into Touchstone v1.0 (# Hz S RI R 50)
 * files per docs/Req_V1.md (FR-18, FR-19).
 */
object TouchstoneExporter {

    fun formatS1p(sweep: SweepData): String = buildString {
        appendLine("! Exported by NanoVNApe Companion (Android)")
        appendLine("# Hz S RI R 50")
        for (i in sweep.frequenciesHz.indices) {
            val f = sweep.frequenciesHz[i]
            val p = sweep.s11[i]
            appendLine(
                String.format(
                    Locale.US,
                    "%.6f %.8f %.8f",
                    f,
                    p.real,
                    p.imag
                )
            )
        }
    }

    fun formatS2p(sweep: SweepData): String = buildString {
        appendLine("! Exported by NanoVNApe Companion (Android)")
        appendLine("! Unmeasured S12 and S22 populated as 0 0 0 0 per FR-19")
        appendLine("# Hz S RI R 50")
        for (i in sweep.frequenciesHz.indices) {
            val f = sweep.frequenciesHz[i]
            val s11 = sweep.s11[i]
            val s21 = sweep.s21.getOrElse(i) { ComplexS(0.0, 0.0) }
            appendLine(
                String.format(
                    Locale.US,
                    "%.6f %.8f %.8f %.8f %.8f 0 0 0 0",
                    f,
                    s11.real,
                    s11.imag,
                    s21.real,
                    s21.imag
                )
            )
        }
    }
}

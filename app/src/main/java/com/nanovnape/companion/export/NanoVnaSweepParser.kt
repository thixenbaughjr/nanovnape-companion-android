package com.nanovnape.companion.export

object NanoVnaSweepParser {

    private val numberTokenRegex = Regex("""[-+]?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?""")

    fun parseFrequencies(output: String): List<Double> =
        extractNumbers(output).filter { it > 0.0 }

    fun parseComplexPairs(output: String): List<ComplexS> {
        val nums = extractNumbers(output)
        if (nums.size < 2) return emptyList()
        val count = nums.size / 2
        return ArrayList<ComplexS>(count).apply {
            for (i in 0 until count) {
                add(ComplexS(real = nums[i * 2], imag = nums[i * 2 + 1]))
            }
        }
    }

    fun buildSweepData(
        frequenciesOutput: String,
        data0Output: String,
        data1Output: String? = null,
        requireTwoPort: Boolean = false
    ): Result<SweepData> = runCatching {
        val freqs = parseFrequencies(frequenciesOutput)
        require(freqs.isNotEmpty()) { "No frequency points returned by NanoVNA" }

        val s11 = parseComplexPairs(data0Output)
        require(s11.size == freqs.size) {
            "S11 count (${s11.size}) does not match frequency count (${freqs.size})"
        }

        val s21 = if (data1Output != null) {
            val parsed = parseComplexPairs(data1Output)
            if (requireTwoPort) {
                require(parsed.size == freqs.size) {
                    "S21 count (${parsed.size}) does not match frequency count (${freqs.size})"
                }
            }
            parsed
        } else {
            emptyList()
        }

        SweepData(frequenciesHz = freqs, s11 = s11, s21 = s21)
    }

    private fun extractNumbers(raw: String): List<Double> {
        val cleaned = raw
            .replace("\r", "\n")
            .lines()
            .filterNot { line ->
                val trimmed = line.trim()
                trimmed.isEmpty() ||
                    trimmed.startsWith("ch>") ||
                    trimmed.endsWith("ch>") ||
                    trimmed.startsWith("data ") ||
                    trimmed.equals("frequencies", ignoreCase = true)
            }
            .joinToString("\n")
        return numberTokenRegex.findAll(cleaned)
            .mapNotNull { it.value.toDoubleOrNull() }
            .toList()
    }
}

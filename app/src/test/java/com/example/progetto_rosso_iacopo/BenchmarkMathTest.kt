package com.example.progetto_rosso_iacopo.debug // <-- stesso package di GenerationBenchmark.kt

import org.junit.Assert.assertEquals
import org.junit.Test

// Posizione: app/src/test/java/.../BenchmarkMathTest.kt  (test locali JVM, nessun dispositivo, nessuna chiamata di rete)
class BenchmarkMathTest {

    private val pricing = PricingConfig(
        inputUsdPerMillionTokens = 2.0,
        outputUsdPerMillionTokens = 10.0,
        charsPerToken = 4.0
    )

    @Test
    fun percentile_su_lista_ordinata() {
        val lat = listOf(100L, 200L, 300L, 400L, 500L, 600L, 700L, 800L, 900L, 1000L)
        assertEquals(500L, BenchMath.percentile(lat, 50.0))
        assertEquals(1000L, BenchMath.percentile(lat, 95.0))
        assertEquals(100L, BenchMath.percentile(lat, 1.0))
    }

    @Test
    fun percentile_lista_vuota_e_singolo_elemento() {
        assertEquals(0L, BenchMath.percentile(emptyList(), 95.0))
        assertEquals(42L, BenchMath.percentile(listOf(42L), 50.0))
        assertEquals(42L, BenchMath.percentile(listOf(42L), 99.0))
    }

    @Test
    fun stima_token_arrotonda_per_eccesso() {
        assertEquals(0, BenchMath.estimateTokens(0, 4.0))
        assertEquals(1, BenchMath.estimateTokens(1, 4.0))
        assertEquals(25, BenchMath.estimateTokens(100, 4.0))
        assertEquals(26, BenchMath.estimateTokens(101, 4.0))
    }

    @Test
    fun costo_combina_input_e_output() {
        // 1.000.000 token input a 2 USD + 1.000.000 token output a 10 USD = 12 USD
        assertEquals(12.0, BenchMath.costUsd(1_000_000, 1_000_000, pricing), 1e-9)
        // 2.000 input + 1.000 output = 0.004 + 0.010 = 0.014 USD
        assertEquals(0.014, BenchMath.costUsd(2_000, 1_000, pricing), 1e-9)
        assertEquals(0.0, BenchMath.costUsd(0, 0, pricing), 1e-9)
    }

    @Test
    fun report_su_lista_vuota_non_crasha() {
        assertEquals("nessun campione", GenerationBenchmark.report(emptyList()))
    }
}

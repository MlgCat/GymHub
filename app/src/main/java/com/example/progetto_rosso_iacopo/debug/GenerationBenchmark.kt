package com.example.progetto_rosso_iacopo.debug // <-- adatta al tuo package

import android.os.SystemClock
import android.util.Log
import com.example.progetto_rosso_iacopo.ui.generation.WorkoutGenerationRequest
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlin.math.ceil

// import ...WorkoutGenerationRequest   // <-- la tua data class esistente

// Dipendenze:
//   implementation("com.google.firebase:firebase-functions-ktx")
//   implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services")

/** Prezzi del provider: COMPILALI TU con il listino aggiornato del modello che usi. */
data class PricingConfig(
    val inputUsdPerMillionTokens: Double,
    val outputUsdPerMillionTokens: Double,
    /** Stima grezza usata solo se il server non restituisce i token reali. */
    val charsPerToken: Double = 4.0
)

val pricingList: Map<String,PricingConfig> = mapOf(
    "" to PricingConfig(1.0,1.0),
)
data class BenchScenario(val name: String, val request: WorkoutGenerationRequest)

data class BenchSample(
    val scenario: String,
    val index: Int,
    val ok: Boolean,
    val latencyMs: Long,          // end-to-end misurata sul client
    val serverTotalMs: Long?,     // se la funzione restituisce meta.totalMs
    val serverLlmMs: Long?,       // se la funzione restituisce meta.llmMs
    val inputTokens: Int?,
    val outputTokens: Int?,
    val tokensEstimated: Boolean,
    val costUsd: Double?,         // null se la chiamata è fallita
    val errorCode: String?
)

/** Funzioni pure: testabili con JUnit (vedi BenchmarkMathTest.kt). */
object BenchMath {
    fun percentile(sortedAsc: List<Long>, p: Double): Long {
        if (sortedAsc.isEmpty()) return 0
        val rank = ceil(p / 100.0 * sortedAsc.size).toInt().coerceIn(1, sortedAsc.size)
        return sortedAsc[rank - 1]
    }

    fun estimateTokens(chars: Int, charsPerToken: Double): Int =
        ceil(chars / charsPerToken).toInt()

    fun costUsd(inputTokens: Int, outputTokens: Int, pricing: PricingConfig): Double =
        inputTokens / 1_000_000.0 * pricing.inputUsdPerMillionTokens +
                outputTokens / 1_000_000.0 * pricing.outputUsdPerMillionTokens
}

object BenchScenarios {
    // ADATTA le etichette ai valori reali dei tuoi enum (toMuscleGroup()/toEquipment()/toDifficulty()).
    val minimal = BenchScenario(
        "minimal",
        WorkoutGenerationRequest(
            goal = "Forza",
            experienceLevel = "principiante",
            muscleGroups = listOf("petto"),
            equipment = listOf("manubri"),
            limitations = emptyList(),
            additionalRequests = ""
        )
    )

    val typical = BenchScenario(
        "typical",
        WorkoutGenerationRequest(
            goal = "Ipertrofia, 4 giorni a settimana",
            experienceLevel = "intermedio",
            muscleGroups = listOf("petto", "schiena", "spalle", "gambe"),
            equipment = listOf("manubri", "bilanciere", "panca"),
            limitations = listOf("Fastidio alla spalla destra"),
            additionalRequests = "Sessioni da circa 60 minuti, preferisco i multiarticolari."
        )
    )

    // Prompt e output più lunghi possibile entro i limiti dello schema: caso peggiore per costo e latenza.
    val maximal = BenchScenario(
        "maximal",
        WorkoutGenerationRequest(
            goal = "g".repeat(200),
            experienceLevel = "avanzato",
            muscleGroups = listOf(
                "petto", "schiena", "spalle", "bicipiti", "tricipiti",
                "gambe", "core", "glutei", "cardio"
            ),
            equipment = listOf(
                "manubri", "bilanciere", "macchinari", "cavi",
                "corpo libero", "kettlebell", "elastici", "panca"
            ),
            limitations = List(10) { "Limitazione numero ${it + 1}".padEnd(100, '.') },
            additionalRequests = "Voglio una scheda molto dettagliata con descrizioni complete. ".repeat(20).take(500)
        )
    )

    val all = listOf(minimal, typical, maximal)
}

class GenerationBenchmark(
    private val pricing: PricingConfig,
    /** Caratteri del tuo system prompt lato server (approssimati): servono solo per la stima dei token in input. */
    private val systemPromptChars: Int = 0,
    private val functionName: String = "generateWorkout",
    region: String = "europe-west1",
    /** false = funzione deployata (latenza reale con rete e cold start). true = emulatore locale. */
    useEmulator: Boolean = false
) {
    private val functions = FirebaseFunctions.getInstance(region).also {
        if (useEmulator) it.useEmulator("10.0.2.2", 5001)
    }

    private fun WorkoutGenerationRequest.toMap(): Map<String, Any> = mapOf(
        "goal" to goal,
        "experienceLevel" to experienceLevel,
        "muscleGroups" to muscleGroups,
        "equipment" to equipment,
        "limitations" to limitations,
        "additionalRequests" to additionalRequests
    )

    private fun WorkoutGenerationRequest.inputChars(): Int =
        goal.length + experienceLevel.length + muscleGroups.sumOf { it.length } +
                equipment.sumOf { it.length } + limitations.sumOf { it.length } + additionalRequests.length

    private suspend fun callOnce(s: BenchScenario, index: Int): BenchSample {
        val start = SystemClock.elapsedRealtime()
        return try {
            val res = functions.getHttpsCallable(functionName).call(s.request.toMap()).await()
            val latency = SystemClock.elapsedRealtime() - start

            // Formato opzionale restituito dalla funzione: { ..., meta: { usage: {inputTokens, outputTokens}, llmMs, totalMs } }
            val data = res.data
            val meta = (data as? Map<*, *>)?.get("meta") as? Map<*, *>
            val usage = meta?.get("usage") as? Map<*, *>
            val realIn = (usage?.get("inputTokens") as? Number)?.toInt()
            val realOut = (usage?.get("outputTokens") as? Number)?.toInt()
            val estimated = realIn == null || realOut == null

            val inTok = realIn ?: BenchMath.estimateTokens(
                s.request.inputChars() + systemPromptChars, pricing.charsPerToken
            )
            val outTok = realOut ?: BenchMath.estimateTokens(
                data.toString().length, pricing.charsPerToken
            )

            BenchSample(
                scenario = s.name, index = index, ok = true, latencyMs = latency,
                serverTotalMs = (meta?.get("totalMs") as? Number)?.toLong(),
                serverLlmMs = (meta?.get("llmMs") as? Number)?.toLong(),
                inputTokens = inTok, outputTokens = outTok, tokensEstimated = estimated,
                costUsd = BenchMath.costUsd(inTok, outTok, pricing), errorCode = null
            )
        } catch (e: Exception) {
            val latency = SystemClock.elapsedRealtime() - start
            val code = (e as? FirebaseFunctionsException)?.code?.name ?: e.javaClass.simpleName
            BenchSample(
                scenario = s.name, index = index, ok = false, latencyMs = latency,
                serverTotalMs = null, serverLlmMs = null,
                inputTokens = null, outputTokens = null, tokensEstimated = true,
                costUsd = null, errorCode = code
            )
        }
    }

    /**
     * Esegue i scenari in sequenza.
     * - iterations: chiamate per scenario (costano denaro reale: tienile poche).
     * - pauseMs: pausa tra le chiamate, per non far scattare il tuo rate limit.
     * - maxBudgetUsd: si ferma se la spesa stimata supera il tetto.
     * - La PRIMA chiamata in assoluto è riportata a parte (possibile cold start) ed esclusa dalle statistiche.
     */
    suspend fun run(
        scenarios: List<BenchScenario> = BenchScenarios.all,
        iterations: Int = 5,
        pauseMs: Long = 2000,
        maxBudgetUsd: Double = 1.0
    ): List<BenchSample> {
        val samples = mutableListOf<BenchSample>()
        var spent = 0.0
        outer@ for (s in scenarios) {
            for (i in 0 until iterations) {
                val sample = callOnce(s, i)
                samples += sample
                spent += sample.costUsd ?: 0.0
                Log.d(TAG, "${s.name}#$i ok=${sample.ok} ${sample.latencyMs}ms cost=${sample.costUsd?.let { "%.5f".format(it) }} err=${sample.errorCode}")
                if (spent > maxBudgetUsd) {
                    Log.w(TAG, "Tetto di spesa superato (%.4f USD): interrotto".format(spent))
                    break@outer
                }
                delay(pauseMs)
            }
        }
        Log.i(TAG, report(samples))
        return samples
    }

    companion object {
        const val TAG = "GenBench"

        fun report(samples: List<BenchSample>): String = buildString {
            if (samples.isEmpty()) return "nessun campione"
            val first = samples.first()
            appendLine("=== BENCHMARK GENERAZIONE SCHEDE ===")
            appendLine("Prima chiamata (possibile cold start, esclusa dalle statistiche): ${first.scenario} ${first.latencyMs}ms ok=${first.ok}")
            val rest = samples.drop(1)
            rest.groupBy { it.scenario }.forEach { (name, list) ->
                val okList = list.filter { it.ok }
                val lat = okList.map { it.latencyMs }.sorted()
                val costs = okList.mapNotNull { it.costUsd }
                val meanCost = if (costs.isEmpty()) 0.0 else costs.average()
                val estimated = okList.any { it.tokensEstimated }
                appendLine("--- $name: n=${list.size}, riuscite=${okList.size} (${100 * okList.size / list.size}%)")
                if (lat.isNotEmpty()) {
                    appendLine("  latenza ms: min=${lat.first()} p50=${BenchMath.percentile(lat, 50.0)} p95=${BenchMath.percentile(lat, 95.0)} max=${lat.last()} media=${lat.average().toLong()}")
                }
                val llm = okList.mapNotNull { it.serverLlmMs }
                val tot = okList.mapNotNull { it.serverTotalMs }
                if (llm.isNotEmpty() && tot.isNotEmpty()) {
                    val net = okList.filter { it.serverTotalMs != null }.map { it.latencyMs - it.serverTotalMs!! }
                    appendLine("  server: totale medio=${tot.average().toLong()}ms, chiamata al modello media=${llm.average().toLong()}ms, rete+overhead client medio=${net.average().toLong()}ms")
                }
                appendLine("  costo medio per chiamata: %.5f USD  (≈ %.2f USD ogni 1000 chiamate)%s".format(
                    meanCost, meanCost * 1000, if (estimated) "  [token STIMATI]" else ""
                ))
                val errors = list.filter { !it.ok }.groupingBy { it.errorCode }.eachCount()
                if (errors.isNotEmpty()) appendLine("  errori: $errors")
            }
        }

        fun toCsv(samples: List<BenchSample>): String = buildString {
            appendLine("scenario,index,ok,latencyMs,serverTotalMs,serverLlmMs,inputTokens,outputTokens,tokensEstimated,costUsd,errorCode")
            samples.forEach {
                appendLine("${it.scenario},${it.index},${it.ok},${it.latencyMs},${it.serverTotalMs ?: ""},${it.serverLlmMs ?: ""},${it.inputTokens ?: ""},${it.outputTokens ?: ""},${it.tokensEstimated},${it.costUsd ?: ""},${it.errorCode ?: ""}")
            }
        }
    }
}

/*
 USO (solo build debug, es. da un ViewModel):

 viewModelScope.launch {
     val bench = GenerationBenchmark(
         pricing = PricingConfig(inputUsdPerMillionTokens = X, outputUsdPerMillionTokens = Y), // dal listino del provider
         systemPromptChars = 2000,      // lunghezza approssimata del tuo system prompt
         useEmulator = false            // funzione deployata per latenza reale
     )
     val samples = bench.run(iterations = 5, pauseMs = 3000, maxBudgetUsd = 0.50)
     Log.i("GenBench", GenerationBenchmark.toCsv(samples))   // incollabile in un foglio per i grafici della tesi
 }
*/
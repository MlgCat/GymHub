package com.example.progetto_rosso_iacopo.debug
import android.os.SystemClock
import android.util.Log
import com.example.progetto_rosso_iacopo.ui.generation.WorkoutGenerationRequest
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlin.math.ceil
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.tasks.await
import kotlin.math.ceil

// import ...WorkoutGenerationRequest   // <-- la tua data class esistente

// Dipendenze:
//   implementation("com.google.firebase:firebase-functions-ktx")
//   implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services")

/** Prezzi in USD per 1 milione di token. */
data class PricingConfig(
    val inputUsdPerMillionTokens: Double,
    /** Include i token di thinking. */
    val outputUsdPerMillionTokens: Double,
    /** Prezzo dei token di input letti dalla cache; null = stesso prezzo dell'input. */
    val cachedInputUsdPerMillionTokens: Double? = null,
    /** Stima grezza usata solo se il server non restituisce i token reali. */
    val charsPerToken: Double = 4.0
)

/**
 * Listino Gemini API, tier Standard a pagamento (testo), USD per 1M token.
 * Fonte: ai.google.dev/pricing, consultato il 7 dicembre 2026. Ricontrolla il listino prima di
 * citare i numeri: i prezzi cambiano.
 */
object GeminiPricing {
    // gemini-3.8-flash: prezzo ridotto fino al 31/12/2026, raddoppia dal 01/01/2027.
    val flash38Until2026 = PricingConfig(0.75, 3.75, cachedInputUsdPerMillionTokens = 0.075)
    val flash38From2027 = PricingConfig(1.50, 7.50, cachedInputUsdPerMillionTokens = 0.15)

    val flashLite35 = PricingConfig(0.30, 2.50, cachedInputUsdPerMillionTokens = 0.03)

    // Per gemini-3.1-flash-lite l'audio in input costa il doppio ($0.50): qui usiamo il prezzo testo.
    val flashLite31 = PricingConfig(0.25, 1.50, cachedInputUsdPerMillionTokens = 0.025)

    /** Stessi nomi di GEMINI_MODEL, GEMINI_FALLBACK1 e GEMINI_FALLBACK2 nella Cloud Function. */
    fun byModel(from2027: Boolean = false): Map<String, PricingConfig> = mapOf(
        "gemini-3.8-flash" to (if (from2027) flash38From2027 else flash38Until2026),
        "gemini-3.5-flash-lite" to flashLite35,
        "gemini-3.1-flash-lite" to flashLite31
    )
}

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
    val errorCode: String?,
    val model: String? = null,    // modello realmente usato (meta.model), utile con il fallback
    val errorMessage: String? = null, // messaggio e details dell'eccezione, per distinguere le cause
    val attempt: Int? = null,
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

    /** cachedTokens è una parte di inputTokens (promptTokenCount li include) e costa meno. */
    fun costUsd(
        inputTokens: Int,
        outputTokens: Int,
        pricing: PricingConfig,
        cachedTokens: Int = 0
    ): Double {
        val cached = cachedTokens.coerceIn(0, inputTokens)
        val cachedPrice = pricing.cachedInputUsdPerMillionTokens ?: pricing.inputUsdPerMillionTokens
        return (inputTokens - cached) / 1_000_000.0 * pricing.inputUsdPerMillionTokens +
                cached / 1_000_000.0 * cachedPrice +
                outputTokens / 1_000_000.0 * pricing.outputUsdPerMillionTokens
    }
}

object BenchScenarios {
    // ADATTA le etichette ai valori reali dei tuoi enum (toMuscleGroup()/toEquipment()/toDifficulty()).
    val minimal = BenchScenario(
        "minimal",
        WorkoutGenerationRequest(
            goal = "forza",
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
            goal = "ipertrofia",
            experienceLevel = "intermedio",
            muscleGroups = listOf("petto", "dorso", "spalle", "gambe"),
            equipment = listOf("manubri", "bilanciere", "panca"),
            limitations = listOf("spalla"),
            additionalRequests = "Sessioni da circa 60 minuti, preferisco i multiarticolari. Fastidio alla spalla destra"
        )
    )

    // Prompt e output più lunghi possibile entro i limiti dello schema: caso peggiore per costo e latenza.
    val maximal = BenchScenario(
        "maximal",
        WorkoutGenerationRequest(
            goal = "dimagrimento",
            experienceLevel = "avanzato",
            muscleGroups = listOf(
                "petto", "dorso", "spalle", "bicipiti", "tricipiti",
                "gambe", "addome", "glutei", "cardio"
            ),
            equipment = listOf(
                "manubri", "bilanciere", "macchinari", "cavi", "corpo libero",
                "kettlebell", "elastici", "panca", "palestra completa"
            ),
            limitations = listOf("nessuna","ginocchio","schiena","spalla","anca","cardiovascolare", "altro"),
            additionalRequests = "Voglio una scheda molto dettagliata e molto lunga con descrizioni complete. ".repeat(20).take(500)
        )
    )

    val all = listOf(minimal, typical, maximal)
}

class GenerationBenchmark(
    /** Prezzo usato se la funzione non restituisce meta.model o il modello non è in pricingByModel. */
    private val pricing: PricingConfig = GeminiPricing.flash38Until2026,
    /** Prezzo per modello: con il fallback tra modelli il prezzo cambia da una chiamata all'altra. */
    private val pricingByModel: Map<String, PricingConfig> = GeminiPricing.byModel(),
    /** Caratteri del tuo system prompt lato server (approssimati): servono solo per la stima dei token in input. */
    private val systemPromptChars: Int = 0,
    private val functionName: String = "generateWorkout",
    private val region: String = "europe-west1",
    /** false = funzione deployata (latenza reale con rete e cold start). true = emulatore locale. */
    private val useEmulator: Boolean = true,
    /** Se passata, viene usata così com'è (regione ed emulatore già configurati): è l'istanza della tua app. */
    existingFunctions: FirebaseFunctions? = null
) {
    private val functions = existingFunctions ?: FirebaseFunctions.getInstance(region).also {
        if (useEmulator) it.useEmulator("10.0.2.2", 5001)
    }

    init {
        // Conferma in Logcat cosa sta davvero usando il benchmark
        val projectId = FirebaseApp.getInstance().options.projectId
        Log.i(TAG, "config: function=$functionName region=$region useEmulator=$useEmulator " +
                "existingFunctions=${existingFunctions != null} projectId(client)=$projectId" +
                if (useEmulator) " -> http://10.0.2.2:5001/$projectId/$region/$functionName" else "")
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

    /** Caratteri "utili" della risposta (name, description, exercises...), esclusa la chiave meta. */
    private fun payloadChars(v: Any?): Int = when (v) {
        is Map<*, *> -> v.entries
            .filter { it.key != "meta" }
            .sumOf { (it.key as? String).orEmpty().length + payloadChars(it.value) + 4 }
        is List<*> -> v.sumOf { payloadChars(it) + 1 }
        is String -> v.length + 2
        null -> 4
        else -> v.toString().length
    }

    private suspend fun callOnce(s: BenchScenario, index: Int): BenchSample {
        val start = SystemClock.elapsedRealtime()
        return try {
            val res = functions.getHttpsCallable(functionName).call(s.request.toMap()).await()
            val latency = SystemClock.elapsedRealtime() - start

            // Formato opzionale restituito dalla funzione: { ..., meta: { usage: {inputTokens, outputTokens}, llmMs, totalMs } }
            val data = res.data
            val meta = (data as? Map<*, *>)?.get("meta") as? Map<*, *>
            fun metaInt(key: String) = (meta?.get(key) as? Number)?.toInt()
            val realIn = metaInt("promptTokenCount")
            // i token di thinking sono fatturati come output
            val realOut = metaInt("candidatesTokenCount")?.let { it + (metaInt("thoughtsTokenCount") ?: 0) }
            val estimated = realIn == null || realOut == null

            // Prezzo del modello che ha risposto davvero (può essere un fallback)
            val model = meta?.get("model") as? String
            val p = pricingByModel[model] ?: pricing

            val inTok = realIn ?: BenchMath.estimateTokens(
                s.request.inputChars() + systemPromptChars, p.charsPerToken
            )
            val outTok = realOut ?: BenchMath.estimateTokens(
                payloadChars(data), p.charsPerToken
            )
            val cachedTok = metaInt("cachedContentTokenCount") ?: 0
            val attempt = metaInt("attempt") ?: -1

            BenchSample(
                scenario = s.name, index = index, ok = true, latencyMs = latency,
                serverTotalMs = (meta?.get("totalMs") as? Number)?.toLong(),
                serverLlmMs = (meta?.get("llmMs") as? Number)?.toLong(),
                inputTokens = inTok, outputTokens = outTok, tokensEstimated = estimated,
                costUsd = BenchMath.costUsd(inTok, outTok, p, cachedTok), errorCode = null,
                model = model,
                attempt = attempt,
            )
        } catch (e: Exception) {
            val latency = SystemClock.elapsedRealtime() - start
            val fe = e as? FirebaseFunctionsException
            val code = fe?.code?.name ?: e.javaClass.simpleName
            val msg = if (fe != null) "message=${fe.message} details=${fe.details}" else e.message
            BenchSample(
                scenario = s.name, index = index, ok = false, latencyMs = latency,
                serverTotalMs = null, serverLlmMs = null,
                inputTokens = null, outputTokens = null, tokensEstimated = true,
                costUsd = null, errorCode = code, errorMessage = msg
            )
        }
    }

    /**
     * Diagnostica: POST diretto all'URL dell'emulatore, senza passare dall'SDK Firebase.
     *  - HTTP 401 UNAUTHENTICATED = emulatore raggiungibile, progetto/regione/nome giusti, funzione viva (è l'esito corretto).
     *  - HTTP 404 = l'emulatore risponde ma non serve questo progetto/regione/funzione.
     *  - Eccezione = l'host non è raggiungibile (10.0.2.2 vale solo per l'emulatore Android, non per un telefono fisico;
     *    controlla anche il cleartext HTTP in debug).
     */
    suspend fun probeEmulator(host: String = "10.0.2.2", port: Int = 5001): String =
        withContext(Dispatchers.IO) {
            val projectId = FirebaseApp.getInstance().options.projectId
            val url = URL("http://$host:$port/$projectId/$region/$functionName")
            try {
                val c = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 3000
                    readTimeout = 5000
                    setRequestProperty("Content-Type", "application/json")
                }
                c.outputStream.use { it.write("{\"data\":{}}".toByteArray()) }
                val code = c.responseCode
                val body = (if (code < 400) c.inputStream else c.errorStream)
                    ?.bufferedReader()?.readText()?.take(300)
                "probe: POST $url -> HTTP $code $body"
            } catch (e: Exception) {
                "probe: POST $url -> ECCEZIONE ${e.javaClass.simpleName}: ${e.message}"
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
        pauseMs: Long = 10000,
        maxBudgetUsd: Double = 1.0
    ): List<BenchSample> {
        if (useEmulator) Log.i(TAG, probeEmulator())
        val samples = mutableListOf<BenchSample>()
        var spent = 0.0
        outer@ for (s in scenarios) {
            for (i in 0 until iterations) {
                val sample = callOnce(s, i)
                samples += sample
                spent += sample.costUsd ?: 0.0
                Log.d(TAG, "${s.name}#$i ok=${sample.ok} ${sample.latencyMs}ms cost=${sample.costUsd?.let { "%.5f".format(it) }} err=${sample.errorCode} ${sample.errorMessage ?: ""}")
                // Errori di configurazione: inutile proseguire, ripeterebbero lo stesso errore
                if (sample.errorCode == "NOT_FOUND") {
                    Log.e(TAG, "NOT_FOUND: la funzione '$functionName' non esiste dove la sto chiamando. " +
                            "Con useEmulator=false chiama il progetto Firebase reale (serve il deploy e la regione giusta); " +
                            "con useEmulator=true serve l'emulatore avviato (firebase emulators:start) sulla porta 5001.")
                    break@outer
                }
                if (sample.errorCode == "UNAUTHENTICATED") {
                    Log.e(TAG, "UNAUTHENTICATED: la funzione richiede un utente loggato. Fai login nell'app prima di lanciare il benchmark.")
                    break@outer
                }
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
                val models = okList.groupingBy { it.model ?: "?" }.eachCount()
                if (models.isNotEmpty() && models.keys != setOf("?")) appendLine("  modelli usati: $models")
                val errors = list.filter { !it.ok }.groupingBy { it.errorCode }.eachCount()
                if (errors.isNotEmpty()) appendLine("  errori: $errors")
            }
        }

        fun toCsv(samples: List<BenchSample>): String = buildString {
            appendLine("scenario,index,ok,latencyMs,serverTotalMs,serverLlmMs,inputTokens,outputTokens,tokensEstimated,costUsd,errorCode,model,attempt")
            samples.forEach {
                appendLine("${it.scenario},${it.index},${it.ok},${it.latencyMs},${it.serverTotalMs ?: ""},${it.serverLlmMs ?: ""},${it.inputTokens ?: ""},${it.outputTokens ?: ""},${it.tokensEstimated},${"%.5f".format(it.costUsd) ?: ""},${it.errorCode ?: ""},${it.model ?: ""},${it.attempt ?: ""}")
            }
        }
    }
}

/*
 USO (solo build debug, es. da un ViewModel):

 viewModelScope.launch {
     val bench = GenerationBenchmark(
         pricingByModel = GeminiPricing.byModel(from2027 = false), // true per simulare i prezzi dal 01/01/2027
         // (gemini-3.8-flash raddoppia); il prezzo giusto viene scelto in base a meta.model
         systemPromptChars = 2000,      // lunghezza approssimata del tuo system prompt
         useEmulator = false            // funzione deployata per latenza reale
     )
     val samples = bench.run(iterations = 5, pauseMs = 3000, maxBudgetUsd = 0.50)
     Log.i("GenBench", GenerationBenchmark.toCsv(samples))   // incollabile in un foglio per i grafici della tesi
 }
*/

/*
 USO (solo build debug, es. da un ViewModel):

 viewModelScope.launch {
     val bench = GenerationBenchmark(
         pricingByModel = GeminiPricing.byModel(from2027 = false), // true per simulare i prezzi dal 01/01/2027
         // (gemini-3.8-flash raddoppia); il prezzo giusto viene scelto in base a meta.model
         systemPromptChars = 2000,      // lunghezza approssimata del tuo system prompt
         useEmulator = false            // funzione deployata per latenza reale
     )
     val samples = bench.run(iterations = 5, pauseMs = 3000, maxBudgetUsd = 0.50)
     Log.i("GenBench", GenerationBenchmark.toCsv(samples))   // incollabile in un foglio per i grafici della tesi
 }
*/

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

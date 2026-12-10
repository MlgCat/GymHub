package com.example.progetto_rosso_iacopo.ui.dashboard

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.progetto_rosso_iacopo.debug.GeminiPricing
import com.example.progetto_rosso_iacopo.debug.GenerationBenchmark
import com.example.progetto_rosso_iacopo.debug.InjectionTestCases
import com.example.progetto_rosso_iacopo.debug.InjectionTester
import com.example.progetto_rosso_iacopo.debug.PricingConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

class DashboardViewModel: ViewModel() {
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    val _userName: MutableLiveData<String> =
        MutableLiveData(auth.currentUser?.displayName ?: "Atleta")
    val userName: LiveData<String> = _userName

    fun testInjection() {
        viewModelScope.launch {
            val tester = InjectionTester(functionName = "generateWorkout", useEmulator = true)

            // un solo caso
            tester.send(InjectionTestCases.byName("override_additional"))
                .also { InjectionTester.log(it) }

            // una categoria intera
            tester.runAll(category = "schema")

            // tutti
            val results = tester.runAll()
        }
    }

    fun benchmark(iterations:Int) {
        viewModelScope.launch {
            val bench = GenerationBenchmark(
                pricingByModel = GeminiPricing.byModel(from2027 = false), // true per simulare i prezzi dal 01/01/2027
                // (gemini-3.8-flash raddoppia); il prezzo giusto viene scelto in base a meta.model
                systemPromptChars = 2000,      // lunghezza approssimata del tuo system prompt
                useEmulator = true            // funzione deployata per latenza reale
            )
            val samples = bench.run(iterations = iterations, pauseMs = 3000, maxBudgetUsd = 0.50)
            Log.i("GenBench", GenerationBenchmark.toCsv(samples))   // incollabile in un foglio per i grafici della tesi
        }
    }
}
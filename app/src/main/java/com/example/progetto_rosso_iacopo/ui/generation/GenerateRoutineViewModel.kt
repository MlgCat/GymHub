package com.example.progetto_rosso_iacopo.ui.generation

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.firebase.auth.FirebaseAuth
import androidx.lifecycle.ViewModel
import androidx.work.WorkRequest
import com.example.progetto_rosso_iacopo.data.model.Difficulty
import com.example.progetto_rosso_iacopo.data.model.Exercise
import com.example.progetto_rosso_iacopo.data.model.MuscleGroup
import com.example.progetto_rosso_iacopo.data.model.WorkoutRoutine
import com.example.progetto_rosso_iacopo.data.model.muscleGroupToLabel
import com.example.progetto_rosso_iacopo.data.model.muscleGroupsToList
import com.example.progetto_rosso_iacopo.data.model.toDifficulty
import com.example.progetto_rosso_iacopo.data.model.toMuscleGroup
import com.example.progetto_rosso_iacopo.ui.workout.SaveResult
import com.google.firebase.Firebase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlin.collections.flatMap
import kotlin.enums.enumEntries

class GenerateRoutineViewModel: ViewModel() {

    private val _saveStatus = MutableLiveData<SaveResult>()
    val saveStatus: LiveData<SaveResult> = _saveStatus

    private val muscleGroups: MutableLiveData<MutableList<String>> = MutableLiveData(mutableListOf())
    private val _isLoading: MutableLiveData<Boolean> = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading
    private val goal: MutableLiveData<String> = MutableLiveData()
    private val length: MutableLiveData<Int> = MutableLiveData()
    private val experienceLevel: MutableLiveData<String> = MutableLiveData()
    private val equipment: MutableLiveData<MutableList<String>> = MutableLiveData()
    private val limitations: MutableLiveData<MutableList<String>> = MutableLiveData()
    private val additionalRequests: MutableLiveData<String> = MutableLiveData()
    private val user = FirebaseAuth.getInstance().currentUser

    lateinit var result: WorkoutRoutine


    fun updateGoal(inGoal: String) {
        goal.value = inGoal
    }

    fun updateExperienceLevel(inExperienceLevel: String) {
        experienceLevel.value = inExperienceLevel
    }

    fun updateLimitations(inLimitations: MutableList<String>) {
        limitations.value = inLimitations
    }

    fun updateEquipment(inEquipment: MutableList<String>) {
        equipment.value = inEquipment
    }

    fun updateMuscleGroups(inMuscleGroups: MutableList<String>) {
        muscleGroups.value = inMuscleGroups
    }
    fun updateAdditionalRequests(inAdditionalRequests: String) {
        additionalRequests.value = inAdditionalRequests
    }

    fun buildRequest(): BuildRequestOutcome {
        if(goal.value.isNullOrBlank()){
            return BuildRequestOutcome.Error("obiettivo della scheda nullo")
        }
        if(experienceLevel.value.isNullOrBlank()){
            return BuildRequestOutcome.Error("livello di esperizenza della scheda nullo")
        }
        val request = WorkoutGenerationRequest(
            goal.value!!,
            experienceLevel.value!!,
            muscleGroups.value ?: mutableListOf(),
            equipment.value ?: mutableListOf(),
            limitations.value ?: mutableListOf(),
            additionalRequests.value ?: "",
        )
        return BuildRequestOutcome.Success(request)
    }

    fun WorkoutGenerationRequest.toFunctionData(): Map<String, Any> = mapOf(
        "goal" to goal,
        "experienceLevel" to experienceLevel,
        "muscleGroups" to muscleGroups,
        "equipment" to equipment,
        "limitations" to limitations,
        "additionalRequests" to additionalRequests
    )

    fun onGenerate() {
        val outcome = buildRequest()
        lateinit var workoutRequest: WorkoutGenerationRequest
        when(outcome){
            is BuildRequestOutcome.Error -> {
                _saveStatus.value = SaveResult.ValidationError("errore generico nella generazione della scheda: ${outcome.message}")
                return
            }
            is BuildRequestOutcome.Success -> {
                workoutRequest = outcome.request
            }
        }
        if (user == null) {
            Log.e("AuthenticationError", "richiesta scheda da utente non autenticato")
            _saveStatus.value = SaveResult.ValidationError("autenticati prima di generare la sccheda")
            return
        }
        val functions = Firebase.functions("europe-west1")
        if (true) {
            functions.useEmulator("10.0.2.2", 5001)
        }
       functions.getHttpsCallable("generateWorkout")
             .call(workoutRequest.toFunctionData())
            .addOnSuccessListener { result ->
                parseWorkout(result.data, getRequestMetadata(workoutRequest))
                _isLoading.value = false
            }
            .addOnFailureListener { e ->
                if (e is FirebaseFunctionsException) {
                    Log.e(
                        "GenWorkout",
                        "code=${e.code} message=${e.message} details=${e.details}",
                        e
                    )
                    _saveStatus.value = SaveResult.FirebaseError(e.localizedMessage)
                } else {
                    Log.e("GenWorkout", "errore generico", e)
                    _saveStatus.value = SaveResult.ValidationError("errore generico nella generazione della scheda")
                }
                _isLoading.value = false
            }
        _isLoading.value = true
    }

    fun getRequestMetadata(workoutRequest: WorkoutGenerationRequest): RequestMetadata{
        var groups = workoutRequest.muscleGroups
        if(groups.isEmpty()) {
            groups = MuscleGroup.entries.map{it.muscleGroupToLabel()}
        }
        return RequestMetadata(difficulty=workoutRequest.experienceLevel, muscleGroups=groups, equipment=workoutRequest.equipment)
    }

    fun parseWorkout(data: Any?, requestMetadata: RequestMetadata): WorkoutRoutine? {
        val isPublic = false
        val currentUser = FirebaseAuth.getInstance().currentUser
        val uid = currentUser?.uid ?: "unknown_user"
        val userName = currentUser?.displayName ?: "Allenatore Anonimo"

        val map = data as? Map<String, Any?> ?: return null
        val title = map["name"] as? String ?: return null
        val rawExercises = map["exercises"] as? List<Map<String, Any?>> ?: return null

        val exerciseList = mutableListOf<Exercise>()
        for (rawExercise in rawExercises) {
            val exercise = rawExercise as? Map<String, Any?> ?: return null
            val exerciseName = exercise["name"] as? String ?: return null
            val reps = (exercise["reps"] as? Number)?.toInt() ?: return null
            val sets = (exercise["sets"] as? Number)?.toInt() ?: return null
            val restTime = (exercise["restTime"] as? Number)?.toLong() ?: return null
            val description = exercise["description"] as? String ?: return null

            exerciseList.add(
                Exercise(
                    name = exerciseName,
                    reps = reps,
                    description = description,
                    sets = sets,
                    restTimeSeconds = restTime,
                )
            )
        }
        val db = FirebaseFirestore.getInstance()
        val newDocumentRef = db.collection("workoutroutines").document()
        val id = newDocumentRef.id
        val newRoutine = WorkoutRoutine(
            id = id,
            creatorId = uid,
            creatorName = userName,
            title = title,
            isPublic = false,
            exerciseList = exerciseList,
            muscleGroups = requestMetadata.muscleGroups,
            difficulty = requestMetadata.difficulty,
        )
        newDocumentRef.set(newRoutine)
            .addOnSuccessListener {
                android.util.Log.d(
                    "FIREBASE_DEBUG",
                    "Salvato su Firebase con l'ID di Firestore: $id"
                )
                result = newRoutine
                _saveStatus.value = SaveResult.Success
            }
            .addOnFailureListener { e ->
                android.util.Log.e("FIREBASE_DEBUG", "Errore di salvataggio", e)
                _saveStatus.value = SaveResult.FirebaseError(e.localizedMessage ?: "Errore di salvataggio")
                _isLoading.value = false
            }

        return WorkoutRoutine(
            title = title,
            exerciseList = exerciseList,
            isPublic = isPublic,
            creatorId = uid,
            creatorName = userName,
            muscleGroups = requestMetadata.muscleGroups,
            difficulty = requestMetadata.difficulty,
        )
    }
}

data class WorkoutGenerationRequest(
    val goal: String,
    val experienceLevel: String,
    val muscleGroups: List<String>,
    val equipment: List<String>,
    val limitations: List<String>,
    val additionalRequests: String,
)

sealed class BuildRequestOutcome(){
    data class Success(val request: WorkoutGenerationRequest): BuildRequestOutcome()
    data class Error(val message: String): BuildRequestOutcome()
}

data class RequestMetadata(
    val difficulty: String,
    val muscleGroups: List<String>,
    val equipment: List<String>,
)

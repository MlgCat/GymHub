package com.example.progetto_rosso_iacopo.data.model

import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp
import java.util.Collections.emptyList
import java.util.Collections.emptySet
import java.util.Date
import kotlin.math.ceil

data class Exercise(
    val name: String = "",
    val reps: Int = 0,
    val sets: Int = 0,
    val restTimeSeconds: Long = 0,
    val description: String = "",
) {
    companion object {
        // L'operatore invoke accetta parametri nullabili
        operator fun invoke(
            name: String,
            reps: Int?,
            sets: Int?,
            restTimeSeconds: Long?,
            description: String?
        ): Exercise {
            return Exercise(
                name = name,
                reps = reps ?: 0,
                sets = sets ?: 0,
                restTimeSeconds = restTimeSeconds ?: 0,
                description = description ?: ""
            )
        }
    }
}

data class WorkoutRoutine(
    val id: String = "",
    val creatorId: String = "",
    val creatorName: String = "",
    val title: String = "",
    val titleLower: String = "",
    val description: String = "",
    val exerciseList: List<Exercise> = emptyList(),
    val difficulty: String = Difficulty.BEGINNER.name,
    val muscleGroups: List<String> = emptyList(),
    val equipment: List<String> = emptyList(),
    val exerciseCount: Int = 0,
    val durationMin: Int = 0,
    val favoritesCount: Int = 0,
    @ServerTimestamp val createdAt: Date? = null,
    @get:PropertyName("public")
    @set:PropertyName("public")
    var isPublic: Boolean = false
)

object RoutineMetadata {
    private const val SECONDS_PER_REP = 3L
    private const val DEFAULT_SET_SECONDS = 30L   // se reps = 0

    fun durationMin(exercises: List<Exercise>): Int {
        val totalSec = exercises.sumOf { ex ->
            val work = if (ex.reps > 0) ex.reps * SECONDS_PER_REP else DEFAULT_SET_SECONDS
            ex.sets * (work + ex.restTimeSeconds)
        }
        return ceil(totalSec / 60.0).toInt()
    }
}

fun WorkoutRoutine.withDerivedFields() = copy(
    titleLower = title.trim().lowercase(),
    exerciseCount = exerciseList.size,
    durationMin = RoutineMetadata.durationMin(exerciseList)
)

enum class Difficulty { BEGINNER, INTERMEDIATE, ADVANCED }
enum class MuscleGroup { CHEST, BACK, SHOULDERS, BICEPS, TRICEPS, LEGS, CORE, CARDIO, GLUTES}

fun MuscleGroup.muscleGroupToLabel() : String {
    return when(this){
        MuscleGroup.CHEST -> "petto"
        MuscleGroup.BACK -> "dorso"
        MuscleGroup.SHOULDERS -> "spalle"
        MuscleGroup.BICEPS -> "bicipiti"
        MuscleGroup.TRICEPS -> "tricipiti"
        MuscleGroup.LEGS -> "gambe"
        MuscleGroup.CORE -> "addome"
        MuscleGroup.CARDIO -> "cardio"
        MuscleGroup.GLUTES -> "glutei"
    }
}

fun String.toMuscleGroup(): MuscleGroup?{
    return when(this){
        MuscleGroup.CHEST.muscleGroupToLabel() -> MuscleGroup.CHEST
        MuscleGroup.BACK.muscleGroupToLabel() -> MuscleGroup.BACK
        MuscleGroup.SHOULDERS.muscleGroupToLabel() -> MuscleGroup.SHOULDERS
        MuscleGroup.BICEPS.muscleGroupToLabel() -> MuscleGroup.BICEPS
        MuscleGroup.TRICEPS.muscleGroupToLabel() -> MuscleGroup.TRICEPS
        MuscleGroup.LEGS.muscleGroupToLabel() -> MuscleGroup.LEGS
        MuscleGroup.CORE.muscleGroupToLabel() -> MuscleGroup.CORE
        MuscleGroup.CARDIO.muscleGroupToLabel() -> MuscleGroup.CARDIO
        MuscleGroup.GLUTES.muscleGroupToLabel() -> MuscleGroup.GLUTES
        else -> null
    }
}

enum class Equipment { DUMBBELLS, BARBELL, MACHINES, CABLES, BODYWEIGHT, KETTLEBELL, BANDS, BENCH, FULL_GYM }

fun Equipment.equipmentToLabel(): String {
    return when (this) {
        Equipment.DUMBBELLS -> "manubri"
        Equipment.BARBELL -> "bilanciere"
        Equipment.MACHINES -> "macchinari"
        Equipment.CABLES -> "cavi"
        Equipment.BODYWEIGHT -> "corpo libero"
        Equipment.KETTLEBELL -> "kettlebell"
        Equipment.BANDS -> "elastici"
        Equipment.BENCH -> "panca"
        Equipment.FULL_GYM -> "palestra completa"
    }
}

fun String.toEquipment(): Equipment? {
    return when (this) {
        Equipment.DUMBBELLS.equipmentToLabel() -> Equipment.DUMBBELLS
        Equipment.BARBELL.equipmentToLabel() -> Equipment.BARBELL
        Equipment.MACHINES.equipmentToLabel() -> Equipment.MACHINES
        Equipment.CABLES.equipmentToLabel() -> Equipment.CABLES
        Equipment.BODYWEIGHT.equipmentToLabel() -> Equipment.BODYWEIGHT
        Equipment.KETTLEBELL.equipmentToLabel() -> Equipment.KETTLEBELL
        Equipment.BANDS.equipmentToLabel() -> Equipment.BANDS
        Equipment.BENCH.equipmentToLabel() -> Equipment.BENCH
        Equipment.FULL_GYM.equipmentToLabel() -> Equipment.FULL_GYM
        else -> null
    }
}
fun Difficulty.difficultyToLabel(): String{
    return when(this){
        Difficulty.BEGINNER -> "principiante"
        Difficulty.INTERMEDIATE -> "intermedio"
        Difficulty.ADVANCED -> "avanzato"
    }
}

fun String.toDifficulty(): Difficulty?{
    return when(this){
        Difficulty.BEGINNER.difficultyToLabel() -> Difficulty.BEGINNER
        Difficulty.INTERMEDIATE.difficultyToLabel() -> Difficulty.INTERMEDIATE
        Difficulty.ADVANCED.difficultyToLabel() -> Difficulty.ADVANCED
        else -> null
    }
}

fun muscleGroupsToList(muscleGroups: Set<MuscleGroup>):List<String>{
    return muscleGroups.map { it.muscleGroupToLabel() }
}

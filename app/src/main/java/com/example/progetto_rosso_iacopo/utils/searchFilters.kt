package com.example.progetto_rosso_iacopo.utils

import com.example.progetto_rosso_iacopo.data.model.Difficulty
import com.example.progetto_rosso_iacopo.data.model.difficultyToLabel
import com.example.progetto_rosso_iacopo.data.model.MuscleGroup
import com.example.progetto_rosso_iacopo.data.model.WorkoutRoutine
import com.example.progetto_rosso_iacopo.data.model.muscleGroupToLabel
import kotlin.comparisons.compareByDescending

data class RoutineFilters(
    val query: String = "",
    val muscleGroups: Set<String> = emptySet(),
    val difficulties: Set<String> = emptySet(),
    val maxDurationMin: Int? = null,
    val maxExercises: Int? = null,
    val sortBy: SortBy = SortBy.RECENT
) {
    val activeCount get() = listOf(
        query.isNotBlank(), muscleGroups.isNotEmpty(), difficulties.isNotEmpty(),
        maxDurationMin != null, maxExercises != null
    ).count { it }
}

enum class SortBy { RECENT, POPULAR }
fun List<WorkoutRoutine>.applyFilters(f: RoutineFilters) = asSequence()
    .filter { f.query.isBlank() || it.title.contains(f.query.trim(), ignoreCase = true) }
    .filter { f.muscleGroups.isEmpty() || it.muscleGroups.containsAll(f.muscleGroups) }
    .filter { f.difficulties.isEmpty() || it.difficulty in f.difficulties}
    .filter { f.maxDurationMin == null || it.durationMin <= f.maxDurationMin }
    .filter { f.maxExercises == null || it.exerciseCount <= f.maxExercises }
    .sortedWith(
        when (f.sortBy) {
            SortBy.RECENT -> compareByDescending { it.createdAt }
            SortBy.POPULAR -> compareByDescending { it.favoritesCount }
        }
    )
    .toList()
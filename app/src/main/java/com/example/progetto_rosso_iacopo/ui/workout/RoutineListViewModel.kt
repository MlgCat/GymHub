package com.example.progetto_rosso_iacopo.ui.workout
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.firebase.auth.auth
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.example.progetto_rosso_iacopo.data.Favorites
import com.example.progetto_rosso_iacopo.data.model.Difficulty
import com.example.progetto_rosso_iacopo.data.model.MuscleGroup
import com.example.progetto_rosso_iacopo.data.model.WorkoutRoutine
import com.example.progetto_rosso_iacopo.data.model.withDerivedFields
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.example.progetto_rosso_iacopo.utils.FetchResult
import com.example.progetto_rosso_iacopo.utils.RoutineFilters
import com.example.progetto_rosso_iacopo.utils.SortBy
import com.example.progetto_rosso_iacopo.utils.applyFilters
import com.example.progetto_rosso_iacopo.utils.fetch
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FieldPath

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.count
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.toSet
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.collections.emptyList

class RoutineListViewModel: ViewModel() {
    val db = FirebaseFirestore.getInstance()
    val currentUser = FirebaseAuth.getInstance().currentUser
    val currentUserId = currentUser?.uid
    private val _routines: MutableStateFlow<List<WorkoutRoutine>> = MutableStateFlow<List<WorkoutRoutine>>(emptyList())
    val routines: StateFlow<List<WorkoutRoutine>> = _routines

    private val _result: MutableLiveData<FetchResult> = MutableLiveData()

    val result: LiveData<FetchResult> = _result
    val favoritesRepo: Favorites = Favorites()

    val repo = db.collection("workoutroutines")

    private val _query = MutableStateFlow("")      // anche private: oggi è pubblico
    val query:StateFlow<String> = _query.asStateFlow()

    private val _filters = MutableStateFlow(RoutineFilters())
    val filters: StateFlow<RoutineFilters> = _filters

    fun setQuery(q: String) { _query.value = q }


    @OptIn(FlowPreview::class)
    private val filtersFlow: Flow<RoutineFilters> = combine(
        _filters,
        _query.debounce { if (it.isEmpty()) 0L else 250L }.distinctUntilChanged()
    ) { f, q -> f.copy(query = q) }

    val favorites: StateFlow<Set<String>> = favoritesRepo.observeFavorites()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun onFavoriteClick(routineId: String) = viewModelScope.launch {
        try {
            favoritesRepo.setFavorite(routineId, routineId !in favorites.value)
        } catch (e: Exception) {
            _result.value = FetchResult.FirebaseError("Impossibile aggiornare i preferiti")
        }
    }


    fun fetchPersonalRoutines(){
        repo.whereEqualTo("creatorId", currentUserId).fetch(
            {querySnapShot-> _routines.value = querySnapShot.toObjects(WorkoutRoutine::class.java).map{it.withDerivedFields()}},
            _result)
    }

    fun fetchPublicRoutines(){
        repo.whereEqualTo("public", true).fetch(
            {querySnapShot-> _routines.value = querySnapShot.toObjects(WorkoutRoutine::class.java).map{it.withDerivedFields()}},
            _result)
    }

    fun fetchFavoriteRoutines() {
        viewModelScope.launch {
            val ids = favoritesRepo.observeFavorites().first().toList()
            if (ids.isEmpty()) {
                _routines.value = emptyList()
                _result.value = FetchResult.Success
                return@launch
            }
            val tasks = ids.map { id -> repo.document(id).get() }
            Tasks.whenAllComplete(tasks).addOnSuccessListener {
                _routines.value = tasks
                    .filter { task -> task.isSuccessful && task.result.exists() }
                    .mapNotNull { task ->
                        val doc = task.result
                        doc.toObject(WorkoutRoutine::class.java)
                            ?.copy(id = doc.id)
                            ?.withDerivedFields()
                    }
                _result.value = FetchResult.Success
            }
        }
    }

    fun deleteRoutine(routine: WorkoutRoutine){
        val currentList = routines.value?:emptyList()
        if(routine in currentList){
            val newList = currentList.toMutableList()
            newList.remove(routine)
            _routines.value = newList
        }
        db.collection("workoutroutines").document(routine.id)
            .delete()
            .addOnSuccessListener { _result.value = FetchResult.Success }
            .addOnFailureListener { e-> _result.value = FetchResult.FirebaseError(e.localizedMessage) }
    }

    fun toggleMuscle(m: String) = _filters.update {
        it.copy(muscleGroups = it.muscleGroups.toggle(m))
    }
    fun toggleDifficulty(d: String) = _filters.update {
        it.copy(difficulties = it.difficulties.toggle(d))
    }
    fun setMaxDuration(min: Int?) = _filters.update { it.copy(maxDurationMin = min) }
    fun setSort(s: SortBy) = _filters.update { it.copy(sortBy = s) }
    fun reset() {
        _filters.value = RoutineFilters()
        _query.value = ""
    }
    private fun <T> Set<T>.toggle(x: T) = if (x in this) this - x else this + x
    val filteredRoutines= combine(_routines, filtersFlow) { list, f -> list.applyFilters(f, favorites.value) }
        .flowOn(Dispatchers.Default)
}


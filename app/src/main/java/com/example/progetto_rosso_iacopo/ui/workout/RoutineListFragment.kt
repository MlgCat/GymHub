package com.example.progetto_rosso_iacopo.ui.workout

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SearchView
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.navigation.fragment.findNavController
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.Navigator
import com.example.progetto_rosso_iacopo.databinding.FragmentRoutineListBinding
import com.example.progetto_rosso_iacopo.data.model.WorkoutRoutine
import com.example.progetto_rosso_iacopo.R
import com.example.progetto_rosso_iacopo.data.model.MuscleGroup
import com.example.progetto_rosso_iacopo.data.model.MuscleGroup.entries
import com.example.progetto_rosso_iacopo.data.model.muscleGroupToLabel
import com.example.progetto_rosso_iacopo.utils.FetchResult
import com.example.progetto_rosso_iacopo.utils.FiltersBottomSheet
import com.example.progetto_rosso_iacopo.utils.addFilterChip
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch


class RoutineListFragment: Fragment() {
    val viewModel: RoutineListViewModel by viewModels()

    var _binding: FragmentRoutineListBinding? = null
    val binding: FragmentRoutineListBinding get() = _binding!!
    private val muscleChips = mutableMapOf<String, Chip>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        super.onCreateView(inflater, container, savedInstanceState)
        _binding = FragmentRoutineListBinding.inflate(inflater, container, false)
        binding.lifecycleOwner = viewLifecycleOwner
        binding.viewModel = viewModel
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val routineAdapter = PersonalRoutineAdapter(
            onItemClick = { selectedRoutine -> onRoutineClicked(selectedRoutine) },
            onDeleteClick = { selectedRoutine -> onDeleteClicked(selectedRoutine) },
            onEditClick = { selectedRoutine -> onEditClicked(selectedRoutine) }
        )
        binding.rvRoutines.adapter = routineAdapter
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.filteredRoutines.collect { routineAdapter.submitList(it) } }
            }
        }

        viewModel.fetchPersonalRoutines()
        observeResults()
        setupFilterBar()
    }

    override fun onDestroyView() {
        // i chip appartengono alla vista distrutta
        super.onDestroyView()
        _binding = null
    }

    fun observeResults() {
        viewModel.result.observe(viewLifecycleOwner) { result ->
            when (result) {
                is FetchResult.Success -> {
                    Log.d("Generic", "Scheda di allenamento trovate!")
                }

                is FetchResult.FirebaseError -> {
                    Log.e("GenericError", "Errore: ${result.message}")
                    findNavController().navigateUp()
                }

                is FetchResult.GenericError -> {
                    Log.e("GenericError", "Errore: ${result.message}")
                    findNavController().navigateUp()
                }
            }
        }
    }

    fun onRoutineClicked(routine: WorkoutRoutine): Unit {
        val bundle = Bundle().apply {
            putString("routineId", routine.id)
        }
        findNavController().navigate(
            R.id.action_routineListFragment_to_routineDetailFragment,
            bundle
        )
    }

    fun onEditClicked(routine: WorkoutRoutine): Unit {
        val bundle = Bundle().apply {
            putString("routineId", routine.id)
        }
        findNavController().navigate(
            R.id.action_routineListFragment_to_editWorkoutFragment,
            bundle
        )
    }

    fun onDeleteClicked(routine: WorkoutRoutine): Unit {
        viewModel.deleteRoutine(routine)
    }
    private fun setupFilterBar() {
        // Ricerca testuale
        binding.searchView.setOnQueryTextListener(object : androidx.appcompat.widget.SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(q: String?) = false
            override fun onQueryTextChange(newText: String?): Boolean {
                viewModel.setQuery(newText.orEmpty())
                return true
            }
        })

        // Chip rapidi dei gruppi muscolari
        entries.forEach { g ->
            muscleChips[g.muscleGroupToLabel()] = binding.chipsMuscles.addFilterChip(
                g.muscleGroupToLabel().replaceFirstChar { it.uppercase() }
            ) { viewModel.toggleMuscle(g.muscleGroupToLabel()) }
        }

        // Bottom sheet e reset
        binding.btnFilters.setOnClickListener {
            FiltersBottomSheet().show(childFragmentManager, "filters")
        }
        binding.btnClearFilters.setOnClickListener { viewModel.reset() }

        // Stato -> UI
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.filters.collect { f ->
                        muscleChips.forEach { (name, chip) -> chip.isChecked = name in f.muscleGroups }
                        binding.btnFilters.text =
                            if (f.activeCount > 0) "Filtri (${f.activeCount})" else "Filtri"
                    }
                }
                launch {
                    viewModel.query.collect { q ->
                        if (binding.searchView.query.toString() != q) {
                            binding.searchView.setQuery(q, false)
                        }
                    }
                }
            }
        }
    }
}
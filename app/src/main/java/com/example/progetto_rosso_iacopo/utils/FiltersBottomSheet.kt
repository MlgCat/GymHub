package com.example.progetto_rosso_iacopo.utils

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.progetto_rosso_iacopo.data.model.Difficulty
import com.example.progetto_rosso_iacopo.data.model.difficultyToLabel
import com.example.progetto_rosso_iacopo.ui.workout.RoutineListViewModel
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch
import com.example.progetto_rosso_iacopo.databinding.BottomSheetFiltersBinding
import kotlinx.coroutines.flow.count

class FiltersBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetFiltersBinding? = null
    private val binding get() = _binding!!

    // stesso ViewModel del fragment che apre il foglio
    private val viewModel: RoutineListViewModel by viewModels(ownerProducer = { requireParentFragment() })

    private val difficultyChips = mutableMapOf<String, Chip>()
    private val durationChips = mutableMapOf<Int?, Chip>()     // null = nessun limite
    private val sortChips = mutableMapOf<SortBy, Chip>()

    override fun onCreateView(inflater: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        _binding = BottomSheetFiltersBinding.inflate(inflater, c, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        Difficulty.entries.forEach { d ->
            difficultyChips[d.difficultyToLabel()] = binding.chipsDifficulty.addFilterChip(
                d.difficultyToLabel().replaceFirstChar { it.uppercase() }
            ) { viewModel.toggleDifficulty(d.difficultyToLabel()) }
        }

        listOf<Pair<Int?, String>>(
            null to "Qualsiasi", 30 to "≤ 30 min", 45 to "≤ 45 min", 60 to "≤ 60 min", 90 to "≤ 90 min"
        ).forEach { (min, label) ->
            durationChips[min] = binding.chipsDuration.addFilterChip(label) { viewModel.setMaxDuration(min) }
        }

        listOf(SortBy.RECENT to "Più recenti", SortBy.FAVORITES_FIRST to "I tuoi preferiti").forEach { (s, label) ->
            sortChips[s] = binding.chipsSort.addFilterChip(label) { viewModel.setSort(s) }
        }

        binding.btnReset.setOnClickListener { viewModel.reset() }
        binding.btnShow.setOnClickListener { dismiss() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.filters.collect { f ->
                    difficultyChips.forEach { (k, c) -> c.isChecked = k in f.difficulties }
                    durationChips.forEach { (k, c) -> c.isChecked = k == f.maxDurationMin }
                    sortChips.forEach { (k, c) -> c.isChecked = k == f.sortBy }
                }
            }
        }
        var count:Int=0
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                count = viewModel.filteredRoutines.count()
                // il pulsante mostra quante schede risultano mentre cambi i filtri
                binding.btnShow.text = "Mostra ${count} schede"
            }
        }
    }

    override fun onDestroyView() {
        difficultyChips.clear(); durationChips.clear(); sortChips.clear()
        _binding = null
        super.onDestroyView()
    }
}
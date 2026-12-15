package com.example.progetto_rosso_iacopo.ui.workout

import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.example.progetto_rosso_iacopo.R
import com.example.progetto_rosso_iacopo.data.model.WorkoutRoutine

class FavoriteRoutineListFragment: PublicRoutineListFragment() {
    override fun fetchRoutines(){
        viewModel.fetchFavoriteRoutines()
    }
    override fun updateTitle(){
        binding.routineListTitle.setText("Schede preferite")
    }
    override fun onRoutineClicked(routine: WorkoutRoutine):Unit{
        val bundle = Bundle().apply {
            putString("routineId", routine.id)
        }
        findNavController().navigate(R.id.action_favoriteRoutineListFragment_to_routineDetailFragment, bundle)
    }
}
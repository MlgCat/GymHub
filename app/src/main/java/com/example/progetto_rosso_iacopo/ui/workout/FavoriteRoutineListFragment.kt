package com.example.progetto_rosso_iacopo.ui.workout

import androidx.fragment.app.Fragment

class FavoriteRoutineListFragment: PublicRoutineListFragment() {
    override fun fetchRoutines(){
        viewModel.fetchFavoriteRoutines()
    }
    override fun updateTitle(){
        binding.routineListTitle.setText("Schede preferite")
    }
}
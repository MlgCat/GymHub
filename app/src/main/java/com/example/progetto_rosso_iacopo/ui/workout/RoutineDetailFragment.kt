package com.example.progetto_rosso_iacopo.ui.workout

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.example.progetto_rosso_iacopo.R
import com.example.progetto_rosso_iacopo.data.model.WorkoutRoutine
import com.example.progetto_rosso_iacopo.databinding.FragmentRoutineDetailBinding
import com.example.progetto_rosso_iacopo.utils.FetchResult
import com.example.progetto_rosso_iacopo.utils.fetch
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.getValue

class RoutineDetailFragment: Fragment() {
    private val viewModel: RoutineDetailViewModel by viewModels()
    private var _binding: FragmentRoutineDetailBinding? = null
    private val binding get() = _binding!!
    private lateinit var exerciseAdapter: ExerciseAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRoutineDetailBinding.inflate(inflater, container, false)
        binding.lifecycleOwner = viewLifecycleOwner
        binding.viewModel = viewModel
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        exerciseAdapter = ExerciseAdapter()
        binding.rvDetail.adapter = exerciseAdapter

        viewModel.exerciseList.observe(viewLifecycleOwner) { list ->
            exerciseAdapter.submitList(list)
        }
        observeResults()

        viewModel.fetchRoutine(arguments?.getString("routineId")?:"")
        binding.btnStartWorkout.setOnClickListener { onStartWorkoutClicked() }
        binding.btnEdit.setOnClickListener { val bundle = Bundle().apply {
                putString("routineId", arguments?.getString("routineId")?:"")
            }
            findNavController().navigate(R.id.action_routineDetailFragment_to_editRoutineFragment, bundle)
        }

        binding.btnDelete.setOnClickListener {
            viewModel.deleteRoutine()
            findNavController().navigateUp()
        }
    }

    fun onStartWorkoutClicked(){
        val bundle = Bundle().apply {
            putString("routineId", arguments?.getString("routineId")?:"")
        }
        findNavController().navigate(R.id.action_routineDetailFragment_to_workoutFragment, bundle)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    fun observeResults() {
        viewModel.result.observe(viewLifecycleOwner) { result ->
            when (result) {
                is FetchResult.Success -> {
                    Log.d("Generic", "Scheda di allenamento trovate!")
                    if(viewModel.creatorId.value != viewModel.userId){
                        Log.d("test", "onViewCreated: creatorid=${viewModel.creatorId.value}, uid=${viewModel.userId}")
                        binding.llButtons.visibility = View.GONE
                    } else {
                        binding.llButtons.visibility = View.VISIBLE
                    }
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
}
package com.example.progetto_rosso_iacopo.ui.workout

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.progetto_rosso_iacopo.data.model.WorkoutRoutine
import com.example.progetto_rosso_iacopo.R

class RoutineAdapter(val onItemClick: ((WorkoutRoutine)-> Unit), val onFavoritesClick: ((String)->Unit)) : RecyclerView.Adapter<RoutineAdapter.WorkoutRoutineViewHolder>() {
    private var routineList: List<WorkoutRoutine> = emptyList()
    private var favoriteIds: Set<String> = emptySet()

    fun submitList(newList: List<WorkoutRoutine>) {
        routineList = newList
        notifyDataSetChanged()
    }

    fun updateFavorites(newSet: Set<String>){
        favoriteIds = newSet.toMutableSet()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WorkoutRoutineViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.view_public_routine, parent, false)
        return WorkoutRoutineViewHolder(view)
    }

    override fun onBindViewHolder(holder: WorkoutRoutineViewHolder, position: Int) {
        val routine = routineList[position]
        val isFavorite = favoriteIds.contains(routine.id)
        holder.bind(routine, onItemClick, onFavoritesClick, isFavorite)
    }

    override fun getItemCount(): Int = routineList.size

    class WorkoutRoutineViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val text1: TextView = itemView.findViewById(R.id.textTitle)
        private val text2: TextView = itemView.findViewById(R.id.textSubtitle)
        private val buttonFavorite: ImageButton = itemView.findViewById(R.id.buttonFavorite)
        fun bind(routine: WorkoutRoutine, onItemClick: (WorkoutRoutine) -> Unit, onFavoriteClick: ((String)->Unit), isFavorite: Boolean) {
            text1.text = routine.title
            text2.text = "creato da: ${routine.creatorName}"
            buttonFavorite.setImageResource(
                if (isFavorite) R.drawable.ic_star else R.drawable.ic_star_border
            )
            buttonFavorite.contentDescription =
                if (isFavorite) "Rimuovi dai preferiti" else "Aggiungi ai preferiti"

            buttonFavorite.setOnClickListener {
                onFavoriteClick(routine.id)
            }
            itemView.rootView.setOnClickListener({onItemClick(routine)})
        }
    }
}
package com.example.progetto_rosso_iacopo.utils

import android.view.LayoutInflater
import com.example.progetto_rosso_iacopo.R
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

fun ChipGroup.addFilterChip(text: String, onClick: () -> Unit): Chip {
    val chip = LayoutInflater.from(context)
        .inflate(R.layout.item_chip_filter, this, false) as Chip
    chip.text = text
    chip.setOnClickListener { onClick() }   // scatta solo sul tocco dell'utente, non su isChecked da codice
    addView(chip)
    return chip
}
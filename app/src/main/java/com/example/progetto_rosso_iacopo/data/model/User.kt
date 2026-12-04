package com.example.progetto_rosso_iacopo.data.model

data class User(
    val uid: String,
    val email: String,
    val createdAt: String,
    val lastOnline: String,
    val generationsLeft: Int,
    val generationReset: Int,
    val generationWindowStart: Int,
)
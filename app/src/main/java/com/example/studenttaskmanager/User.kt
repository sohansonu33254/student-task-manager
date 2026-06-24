package com.example.studenttaskmanager

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class User(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val username: String,
    val passwordHash: String // In a real app, use hashing. For this demo, we'll store simple strings.
)

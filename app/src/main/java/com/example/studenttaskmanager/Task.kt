package com.example.studenttaskmanager

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    var name: String,
    var userId: Int = 0, // Added to link tasks to users
    var category: String = "Other",
    var priority: String = "Medium",
    var dueDate: Long? = null,
    var isCompleted: Boolean = false
)

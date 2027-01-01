package com.synoraide.app.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sketches")
data class Sketch(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val folderPath: String,
    val createdAt: Long = System.currentTimeMillis(),
    val lastModified: Long = System.currentTimeMillis()
)

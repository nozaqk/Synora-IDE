package com.synoraide.app.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "libraries")
data class LibraryEntity(
    @PrimaryKey val name: String,
    val author: String,
    val description: String,
    val category: String,
    val version: String,
    val installedVersion: String? = null,
    val isInstalled: Boolean = false,
    val isFavorite: Boolean = false,
    val downloadCount: Int = 0,
    val compatibleBoards: String = "All",
    val repositoryUrl: String? = null,
    val documentationUrl: String? = null,
    val dependencies: String? = null,
    val changelog: String? = null,
    val license: String? = "MIT",
    val isImported: Boolean = false,
    val localFolderPath: String? = null,
    val installTime: Long? = null
)

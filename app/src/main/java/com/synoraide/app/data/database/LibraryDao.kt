package com.synoraide.app.data.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    @Query("SELECT * FROM libraries ORDER BY name ASC")
    fun getAllLibrariesFlow(): Flow<List<LibraryEntity>>

    @Query("SELECT * FROM libraries")
    suspend fun getAllLibraries(): List<LibraryEntity>

    @Query("SELECT * FROM libraries WHERE name = :name")
    suspend fun getLibraryByName(name: String): LibraryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLibraries(libraries: List<LibraryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateLibrary(library: LibraryEntity)

    @Query("UPDATE libraries SET isFavorite = :isFavorite WHERE name = :name")
    suspend fun updateFavorite(name: String, isFavorite: Boolean)

    @Query("UPDATE libraries SET isInstalled = :isInstalled, installedVersion = :installedVersion, localFolderPath = :localFolderPath, installTime = :installTime WHERE name = :name")
    suspend fun updateInstalledStatus(
        name: String,
        isInstalled: Boolean,
        installedVersion: String?,
        localFolderPath: String?,
        installTime: Long?
    )

    @Delete
    suspend fun deleteLibrary(library: LibraryEntity)

    @Query("DELETE FROM libraries WHERE name = :name")
    suspend fun deleteLibraryByName(name: String)
}

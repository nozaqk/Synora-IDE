package com.synoraide.app.data.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SketchDao {
    @Query("SELECT * FROM sketches ORDER BY lastModified DESC")
    fun getAllSketches(): Flow<List<Sketch>>

    @Query("SELECT * FROM sketches WHERE id = :id LIMIT 1")
    suspend fun getSketchById(id: Int): Sketch?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSketch(sketch: Sketch): Long

    @Update
    suspend fun updateSketch(sketch: Sketch)

    @Delete
    suspend fun deleteSketch(sketch: Sketch)
}

package com.tonmeister.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** La fila [CURRENT_ID] guarda los ajustes en uso; las demás son perfiles del usuario. */
@Entity(tableName = "audio_profiles", indices = [Index("name", unique = true)])
data class AudioProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val mode: String,
    val preampDb: Double,
    val highPassEnabled: Boolean,
    val highPassHz: Double,
    val highPassQ: Double,
    val lowPassEnabled: Boolean,
    val lowPassHz: Double,
    val lowPassQ: Double,
    val bassBoostDb: Double,
    val stereoWidth: Double,
    val compressorEnabled: Boolean,
    val compressorThresholdDb: Double,
    val compressorRatio: Double,
    val compressorAttackMs: Double,
    val compressorReleaseMs: Double,
    val compressorKneeDb: Double,
    val compressorMakeupDb: Double,
    val limiterEnabled: Boolean,
) {
    companion object {
        const val CURRENT_ID = 1L
        const val CURRENT_NAME = "\u0000current"
    }
}

@Entity(
    tableName = "audio_bands",
    primaryKeys = ["profileId", "kind", "position"],
    foreignKeys = [ForeignKey(AudioProfileEntity::class, ["id"], ["profileId"], onDelete = ForeignKey.CASCADE)],
)
data class AudioBandEntity(
    val profileId: Long,
    val kind: String,
    val position: Int,
    val enabled: Boolean,
    val type: String,
    val frequency: Double,
    val gainDb: Double,
    val q: Double,
)

data class ProfileWithBands(
    @Embedded val profile: AudioProfileEntity,
    @Relation(parentColumn = "id", entityColumn = "profileId") val bands: List<AudioBandEntity>,
)

@Dao
interface AudioProfileDao {
    @Transaction
    @Query("SELECT * FROM audio_profiles WHERE id != 1 ORDER BY name COLLATE NOCASE")
    fun profiles(): Flow<List<ProfileWithBands>>

    @Transaction
    @Query("SELECT * FROM audio_profiles WHERE id = :id")
    suspend fun get(id: Long): ProfileWithBands?

    @Query("SELECT id FROM audio_profiles WHERE name = :name COLLATE NOCASE")
    suspend fun idByName(name: String): Long?

    @Upsert
    suspend fun upsert(profile: AudioProfileEntity): Long

    @Query("DELETE FROM audio_bands WHERE profileId = :id")
    suspend fun clearBands(id: Long)

    @Insert
    suspend fun insertBands(bands: List<AudioBandEntity>)

    @Query("DELETE FROM audio_profiles WHERE id = :id AND id != 1")
    suspend fun delete(id: Long)

    @Transaction
    suspend fun save(profile: AudioProfileEntity, bands: (Long) -> List<AudioBandEntity>): Long {
        val inserted = upsert(profile)
        val id = if (profile.id != 0L) profile.id else inserted
        clearBands(id)
        insertBands(bands(id))
        return id
    }
}

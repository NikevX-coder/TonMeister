package com.tonmeister.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "lyrics",
    foreignKeys = [ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
)
data class LyricsEntity(
    @PrimaryKey val trackId: Long,
    val plain: String?,
    val lrc: String?,
    val instrumental: Boolean,
    val source: String,
    val externalId: String?,
    val offsetMs: Long,
    val verified: Boolean,
    val updatedAt: Long,
)

/** Respuestas de texto de los proveedores. [body] null recuerda un "no encontrado". */
@Entity(tableName = "provider_cache", primaryKeys = ["provider", "cacheKey"])
data class ProviderCacheEntity(val provider: String, val cacheKey: String, val body: String?, val expiresAt: Long)

@Dao
interface OnlineDao {
    @Query("SELECT * FROM lyrics WHERE trackId = :trackId")
    fun lyrics(trackId: Long): Flow<LyricsEntity?>

    @Query("SELECT * FROM lyrics WHERE trackId = :trackId")
    suspend fun getLyrics(trackId: Long): LyricsEntity?

    @Upsert
    suspend fun saveLyrics(lyrics: LyricsEntity)

    @Query("UPDATE lyrics SET offsetMs = :offsetMs WHERE trackId = :trackId")
    suspend fun setLyricsOffset(trackId: Long, offsetMs: Long)

    @Query("DELETE FROM lyrics WHERE trackId = :trackId")
    suspend fun deleteLyrics(trackId: Long)

    @Query("SELECT * FROM metadata_overrides WHERE trackId = :trackId")
    fun override(trackId: Long): Flow<MetadataOverrideEntity?>

    @Query("SELECT * FROM metadata_overrides WHERE trackId = :trackId")
    suspend fun getOverride(trackId: Long): MetadataOverrideEntity?

    @Upsert
    suspend fun saveOverride(override: MetadataOverrideEntity)

    @Query("DELETE FROM metadata_overrides WHERE trackId = :trackId")
    suspend fun deleteOverride(trackId: Long)

    @Query("SELECT * FROM tracks WHERE id = :trackId")
    fun original(trackId: Long): Flow<TrackEntity?>

    @Query("SELECT * FROM provider_cache WHERE provider = :provider AND cacheKey = :key")
    suspend fun cached(provider: String, key: String): ProviderCacheEntity?

    @Upsert
    suspend fun cache(entry: ProviderCacheEntity)

    @Query("DELETE FROM provider_cache")
    suspend fun clearCache()
}

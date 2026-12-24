package com.tonmeister.data.online

import androidx.room.withTransaction
import com.tonmeister.data.db.LyricsEntity
import com.tonmeister.data.db.MetadataOverrideEntity
import com.tonmeister.data.db.OnlineDao
import com.tonmeister.data.db.ProviderCacheEntity
import com.tonmeister.data.db.TonmeisterDatabase
import com.tonmeister.data.library.ArtworkStore
import com.tonmeister.data.library.GroupImages
import com.tonmeister.data.library.TrackLinker
import com.tonmeister.domain.library.TextNormalizer
import com.tonmeister.domain.lyrics.LrcParser
import com.tonmeister.domain.lyrics.Lyrics
import com.tonmeister.domain.lyrics.LyricsLookup
import com.tonmeister.domain.lyrics.LyricsProvider
import com.tonmeister.domain.lyrics.LyricsRepository
import com.tonmeister.domain.lyrics.LyricsSource
import com.tonmeister.domain.lyrics.ScoredLyrics
import com.tonmeister.domain.metadata.ArtistImageProvider
import com.tonmeister.domain.metadata.CoverProvider
import com.tonmeister.domain.metadata.Matcher
import com.tonmeister.domain.metadata.MetadataCandidate
import com.tonmeister.domain.metadata.MetadataEdit
import com.tonmeister.domain.metadata.MetadataProvider
import com.tonmeister.domain.metadata.MetadataRepository
import com.tonmeister.domain.metadata.OnlineSettings
import com.tonmeister.domain.metadata.OnlineSettingsRepository
import com.tonmeister.domain.metadata.Provider
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.ScoredCandidate
import com.tonmeister.domain.metadata.TrackMetadata
import com.tonmeister.domain.metadata.TrackQuery
import com.tonmeister.domain.metadata.map
import com.tonmeister.domain.model.GroupKind
import com.tonmeister.domain.model.Track
import com.tonmeister.integrations.ResponseCache
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class RoomResponseCache @Inject constructor(private val dao: OnlineDao) : ResponseCache {
    override suspend fun get(provider: Provider, key: String) =
        dao.cached(provider.id, key)?.let { ResponseCache.Entry(it.body, it.expiresAt < System.currentTimeMillis()) }

    override suspend fun put(provider: Provider, key: String, body: String?, ttlMs: Long) =
        dao.cache(ProviderCacheEntity(provider.id, key, body, System.currentTimeMillis() + ttlMs))
}

private val disabled = Remote.Failure(Remote.Reason.DISABLED)

@Singleton
class MetadataRepositoryImpl @Inject constructor(
    private val db: TonmeisterDatabase,
    private val dao: OnlineDao,
    private val linker: TrackLinker,
    private val artwork: ArtworkStore,
    private val settings: OnlineSettingsRepository,
    private val provider: MetadataProvider,
    private val covers: CoverProvider,
    private val artistImages: ArtistImageProvider,
) : MetadataRepository {
    private val groupImages = GroupImages(db, artwork)

    override fun metadata(trackId: Long) = combine(dao.original(trackId), dao.override(trackId)) { t, o ->
        t?.let {
            TrackMetadata(
                MetadataEdit(it.title, it.artist, it.album, it.albumArtist, it.genre, it.year),
                o?.let { MetadataEdit(it.title, it.artist, it.album, it.albumArtist, it.genre, it.year) }, o?.source,
            )
        }
    }

    private suspend fun enabled(check: (OnlineSettings) -> Boolean) = check(settings.settings.first())

    override suspend fun findCandidates(track: Track): Remote<List<ScoredCandidate>> {
        if (!enabled { it.musicBrainz }) return disabled
        val query = TrackQuery.of(track)
        val ranked = provider.search(query).map { Matcher.rank(query, it) }
        return if (ranked is Remote.Success && ranked.value.isEmpty()) Remote.NotFound else ranked
    }

    private suspend fun write(trackId: Long, change: (MetadataOverrideEntity) -> MetadataOverrideEntity) = db.withTransaction {
        val current = dao.getOverride(trackId) ?: MetadataOverrideEntity(trackId, null, null, null, null, null, null, null, USER, null, 0)
        val next = change(current).copy(updatedAt = System.currentTimeMillis())
        val empty = with(next) { listOfNotNull(title, artist, album, albumArtist, genre, year, artworkId).isEmpty() }
        if (empty) dao.deleteOverride(trackId) else dao.saveOverride(next)
        linker.relink(listOf(trackId))
    }

    override suspend fun saveEdit(trackId: Long, edit: MetadataEdit) {
        val original = dao.original(trackId).first() ?: return
        // Solo se guarda lo que difiere del archivo: si este cambia, lo no corregido se actualiza.
        fun String?.unless(source: String?) = TextNormalizer.clean(this)?.takeIf { it != source }
        write(trackId) {
            it.copy(
                title = edit.title.unless(original.title), artist = edit.artist.unless(original.artist),
                album = edit.album.unless(original.album), albumArtist = edit.albumArtist.unless(original.albumArtist),
                genre = edit.genre.unless(original.genre), year = edit.year?.takeIf { y -> y != original.year },
                source = USER, externalId = null,
            )
        }
    }

    override suspend fun applyCandidate(trackId: Long, candidate: MetadataCandidate) {
        val original = dao.original(trackId).first() ?: return
        write(trackId) {
            it.copy(
                title = candidate.title.takeIf { v -> v != original.title }, artist = candidate.artist?.takeIf { v -> v != original.artist },
                album = candidate.album?.takeIf { v -> v != original.album },
                albumArtist = candidate.albumArtist?.takeIf { v -> v != original.albumArtist },
                year = candidate.year?.takeIf { v -> v != original.year },
                source = candidate.provider.id, externalId = candidate.recordingId,
            )
        }
    }

    override suspend fun revert(trackId: Long) = db.withTransaction {
        dao.deleteOverride(trackId)
        linker.relink(listOf(trackId))
    }

    override suspend fun fetchCover(trackId: Long, releaseId: String): Remote<Unit> {
        if (!enabled { it.coverArt }) return disabled
        return saveImage(covers.cover(releaseId), Provider.COVER_ART_ARCHIVE) { id -> write(trackId) { it.copy(artworkId = id) } }
    }

    override suspend fun setCover(trackId: Long, image: ByteArray): Boolean {
        val id = artwork.save(image, USER) ?: return false
        write(trackId) { it.copy(artworkId = id) }
        return true
    }

    override fun hasGroupImage(kind: GroupKind, key: String) = groupImages.has(kind, key)
    override suspend fun setGroupImage(kind: GroupKind, key: String, image: ByteArray?) = groupImages.set(kind, key, image)

    override suspend fun fetchArtistImage(artistId: Long, name: String): Remote<Unit> {
        if (!enabled { it.audioDb }) return disabled
        return saveImage(artistImages.artistImage(name), Provider.THEAUDIODB) { db.scan().setArtistArtwork(artistId, it) }
    }

    private suspend fun saveImage(result: Remote<ByteArray>, provider: Provider, use: suspend (Long) -> Unit): Remote<Unit> = when (result) {
        is Remote.Success -> artwork.save(result.value, provider.id)?.let { use(it); Remote.Success(Unit) }
            ?: Remote.Failure(Remote.Reason.INVALID_RESPONSE)
        is Remote.Failure -> result
        Remote.NotFound -> Remote.NotFound
    }

    private companion object {
        const val USER = "user"
    }
}

@Singleton
class LyricsRepositoryImpl @Inject constructor(
    private val dao: OnlineDao,
    private val embedded: EmbeddedLyricsReader,
    private val settings: OnlineSettingsRepository,
    private val provider: LyricsProvider,
) : LyricsRepository {
    override fun lyrics(trackId: Long) = dao.lyrics(trackId).map { e ->
        e?.let {
            Lyrics(
                it.plain, it.lrc?.let(LrcParser::parse).orEmpty(), it.instrumental,
                LyricsSource.entries.find { s -> s.name == it.source } ?: LyricsSource.USER, it.offsetMs, it.verified,
            )
        }
    }

    override suspend fun load(track: Track): LyricsLookup {
        if (dao.getLyrics(track.id) != null) return LyricsLookup.Found
        embedded.read(track.uri)?.let {
            save(track.id, it, LyricsSource.EMBEDDED)
            return LyricsLookup.Found
        }
        return search(track, autoSave = true)
    }

    override suspend fun searchOnline(track: Track) = search(track, autoSave = false)

    private suspend fun search(track: Track, autoSave: Boolean): LyricsLookup {
        if (!settings.settings.first().lyrics) return LyricsLookup.Failed(Remote.Reason.DISABLED)
        val query = TrackQuery.of(track)
        val found = when (val r = provider.search(query)) {
            is Remote.Failure -> return LyricsLookup.Failed(r.reason)
            Remote.NotFound -> return LyricsLookup.NotFound
            is Remote.Success -> r.value
        }
        val ranked = found.map { ScoredLyrics(it, Matcher.score(query, it.title, it.artist, it.album, it.durationMs)) }
            .filter { it.score >= Matcher.PLAUSIBLE }
            // A igual coincidencia, primero las sincronizadas.
            .sortedWith(compareByDescending<ScoredLyrics> { (it.score * 20).toInt() }.thenByDescending { it.candidate.lrc != null }.thenByDescending { it.score })
        val best = ranked.firstOrNull() ?: return LyricsLookup.NotFound
        if (!autoSave || best.score < Matcher.CONFIDENT) return LyricsLookup.Ambiguous(ranked.take(12))
        choose(track.id, best)
        return LyricsLookup.Found
    }

    override suspend fun choose(trackId: Long, option: ScoredLyrics) = dao.saveLyrics(
        LyricsEntity(
            trackId, option.candidate.plain, option.candidate.lrc, option.candidate.instrumental, LyricsSource.LRCLIB.name,
            option.candidate.externalId, 0, option.score >= Matcher.CONFIDENT, System.currentTimeMillis(),
        ),
    )

    override suspend fun setOffset(trackId: Long, offsetMs: Long) = dao.setLyricsOffset(trackId, offsetMs)
    override suspend fun saveManual(trackId: Long, text: String) = save(trackId, text, LyricsSource.USER)
    override suspend fun delete(trackId: Long) = dao.deleteLyrics(trackId)

    private suspend fun save(trackId: Long, text: String, source: LyricsSource) {
        val lrc = LrcParser.isLrc(text)
        dao.saveLyrics(LyricsEntity(trackId, text.takeUnless { lrc }, text.takeIf { lrc }, false, source.name, null, 0, true, System.currentTimeMillis()))
    }
}

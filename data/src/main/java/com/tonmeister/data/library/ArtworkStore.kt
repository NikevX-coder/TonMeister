package com.tonmeister.data.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import com.tonmeister.data.db.ArtworkEntity
import com.tonmeister.data.db.ScanDao
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Guarda cada imagen una sola vez, identificada por su huella y con un lado máximo de [MAX_SIDE] px. */
@Singleton
class ArtworkStore @Inject constructor(@ApplicationContext context: Context, private val dao: ScanDao) {
    private val dir = File(context.filesDir, "artwork")
    private val mutex = Mutex()

    /** Devuelve el id de la imagen, o null si los bytes no son una imagen decodificable. */
    suspend fun save(bytes: ByteArray, source: String): Long? = withContext(Dispatchers.IO) {
        if (bytes.size > MAX_BYTES) return@withContext null
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        mutex.withLock {
            val known = dao.artwork(sha)
            if (known != null && File(known.path).exists()) return@withLock known.id
            val bitmap = decode(bytes) ?: return@withLock null
            val file = File(dir.apply { mkdirs() }, "$sha.jpg")
            val tmp = File(dir, "$sha.tmp")
            tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            check(tmp.renameTo(file) || (file.delete() && tmp.renameTo(file))) { "No se pudo guardar la imagen" }
            known?.id ?: dao.insertArtwork(
                ArtworkEntity(
                    sha256 = sha, path = file.path, width = bitmap.width, height = bitmap.height,
                    source = source, createdAt = System.currentTimeMillis(),
                ),
            ).takeIf { it > 0 }
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (longest / (sample * 2) >= MAX_SIDE) sample *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val side = maxOf(raw.width, raw.height)
        if (side <= MAX_SIDE) return raw
        val k = MAX_SIDE.toFloat() / side
        return raw.scale((raw.width * k).toInt().coerceAtLeast(1), (raw.height * k).toInt().coerceAtLeast(1))
    }

    companion object {
        const val MAX_SIDE = 1200
        const val MAX_BYTES = 25 * 1024 * 1024
    }
}

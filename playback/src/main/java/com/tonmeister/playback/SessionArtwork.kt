package com.tonmeister.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.session.CacheBitmapLoader
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors

/** Portada para la pantalla de bloqueo, la notificación y Bluetooth. Sin portada, o si no se puede leer, usa la marca. */
internal class SessionArtwork(private val context: Context) : BitmapLoader {
    private val loader = CacheBitmapLoader(DataSourceBitmapLoader.Builder(context).setMakeShared(true).build())
    private val brand by lazy {
        val bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(Color.rgb(0x17, 0x1E, 0x29)) }
        context.getDrawable(R.drawable.ic_playback_notification)?.mutate()?.run {
            setTint(Color.rgb(0xDC, 0xE4, 0xED))
            setBounds(SIDE / 4, SIDE / 4, SIDE * 3 / 4, SIDE * 3 / 4)
            draw(canvas)
        }
        bitmap.asShared()
    }

    override fun supportsMimeType(mimeType: String) = loader.supportsMimeType(mimeType)
    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = loader.decodeBitmap(data)
    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = loader.loadBitmap(uri)

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap> {
        val own = loader.loadBitmapFromMetadata(metadata) ?: return Futures.immediateFuture(brand)
        return Futures.catching(own, Exception::class.java, { brand }, MoreExecutors.directExecutor())
    }

    private companion object { const val SIDE = 512 }
}

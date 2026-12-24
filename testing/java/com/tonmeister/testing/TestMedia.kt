package com.tonmeister.testing

import android.Manifest
import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry

/** Copia los audios sintéticos a una carpeta propia del dispositivo de pruebas. No toca otros archivos. */
object TestMedia {
    private const val NAME = "TonmeisterTest"
    const val FOLDER = "primary/Music/$NAME"
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    fun grantAudioPermission() =
        instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, Manifest.permission.READ_MEDIA_AUDIO)

    fun asset(name: String): ByteArray = instrumentation.context.assets.open("audio/$name").use { it.readBytes() }

    fun insert(name: String, displayName: String = name): Uri {
        val resolver = instrumentation.targetContext.contentResolver
        val uri = resolver.insert(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/$NAME")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            },
        )!!
        resolver.openOutputStream(uri)!!.use { it.write(asset(name)) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    }

    fun delete(uri: Uri) = check(instrumentation.targetContext.contentResolver.delete(uri, null, null) == 1)

    /** Una instalación anterior pudo dejar archivos que ya no pertenecen a esta: se borran como shell. */
    fun clear() = shell("rm -rf /sdcard/Music/$NAME")

    fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }
}

package app.shasha.tv.platform

import android.content.Context
import androidx.core.net.toUri
import app.shasha.core.client.LocalOpener
import java.io.File
import java.io.InputStream

/** Opens playlist and guide files picked with the system file picker (content://) or on disk (file://). */
class AndroidLocalOpener(private val context: Context) : LocalOpener {
    override fun open(location: String): InputStream? = when {
        location.startsWith("content://") -> context.contentResolver.openInputStream(location.toUri())
        location.startsWith("file://") -> File(location.removePrefix("file://")).takeIf { it.canRead() }?.inputStream()
        else -> null
    }
}

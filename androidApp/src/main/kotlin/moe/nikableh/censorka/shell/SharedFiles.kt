package moe.nikableh.censorka.shell

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * The URI another app reaches the file at [path] through, once it has a grant. Throws [IllegalArgumentException] for a
 * file outside the folders in res/xml/shared_files.xml.
 */
fun Context.sharedFileUri(path: String): Uri = FileProvider.getUriForFile(this, "$packageName.files", File(path))

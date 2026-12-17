package com.lifeos.app.core.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import java.io.File

/** A file the user just gave: where it is, its type and name (both may be guessed). */
data class AddedFile(val uri: Uri, val mime: String?, val name: String?)

/**
 * "Take a photo / Choose from gallery / Choose a file (PDF)": one chooser for every place that
 * takes a picture or document (records, bills, documents, things). Returns a function that opens it.
 * Photos from the camera go to the cache first (deleted by the caller's copy step or on the next run).
 */
@Composable
fun rememberAddFile(allowPdf: Boolean = true, onAdded: (AddedFile) -> Unit): () -> Unit {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = shot ?: return@rememberLauncherForActivityResult
        val f = File(path)
        if (ok && f.length() > 0) onAdded(AddedFile(Uri.fromFile(f), "image/jpeg", f.name))
    }
    fun openCamera() {
        val f = AddFiles.captureFile(context)
        shot = f.path
        runCatching { camera.launch(FileProvider.getUriForFile(context, context.packageName + ".files", f)) }
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) openCamera() }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { onAdded(AddFiles.describe(context, it, fallbackMime = "image/jpeg")) }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { onAdded(AddFiles.describe(context, it, fallbackMime = null)) }
    }

    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.add_file_title)) },
            text = {
                Column {
                    Choice(stringResource(R.string.add_file_camera)) {
                        asking = false
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCamera()
                        else askCamera.launch(Manifest.permission.CAMERA)
                    }
                    Choice(stringResource(R.string.add_file_gallery)) {
                        asking = false
                        runCatching { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    }
                    Choice(stringResource(if (allowPdf) R.string.add_file_document else R.string.add_file_files)) {
                        asking = false
                        runCatching { files.launch(if (allowPdf) arrayOf("image/*", "application/pdf") else arrayOf("image/*")) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    return { asking = true }
}

@Composable
private fun Choice(label: String, onClick: () -> Unit) {
    Text(
        label, color = LifeColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
    )
}

object AddFiles {
    /** A new file for the camera to write into (older ones are removed). */
    fun captureFile(context: Context): File {
        val dir = File(context.cacheDir, "capture").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.delete() }
        return File(dir, "photo-${System.currentTimeMillis()}.jpg")
    }

    /** Deletes a camera photo once it has been copied in (other files belong to other apps). */
    fun discard(context: Context, uri: Uri) {
        if (uri.scheme != "file") return
        val f = File(uri.path ?: return)
        if (f.parentFile?.canonicalPath == File(context.cacheDir, "capture").canonicalPath) f.delete()
    }

    /** The type and name of a picked file; when the app that gave it does not say, guessed from the name. */
    fun describe(context: Context, uri: Uri, fallbackMime: String?): AddedFile {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: mimeFromName(name) ?: fallbackMime
        return AddedFile(uri, mime, name)
    }

    fun mimeFromName(name: String?): String? {
        val ext = name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "pdf" -> "application/pdf"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        }
    }
}

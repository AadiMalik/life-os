package com.lifeos.app.feature.things

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.data.db.ThingFile
import com.lifeos.app.feature.records.FileViewerViewModel
import com.lifeos.app.feature.records.PdfPages
import com.lifeos.app.feature.records.RecordContent
import com.lifeos.app.feature.records.ZoomableImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ThingFileViewModel(private val container: AppContainer, private val fileId: Long, cacheDir: File) :
    FileViewerViewModel(container, cacheDir, "thing-$fileId", { container.database.thingFileDao().get(fileId)?.let { it.fileName to it.mimeType } }) {
    val file: StateFlow<ThingFile?> = container.database.thingFileDao().observe(fileId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        val f = container.database.thingFileDao().get(fileId) ?: return@launch
        container.database.thingFileDao().delete(f.id)
        withContext(Dispatchers.IO) { container.recordFiles.delete(f.fileName) }
        onDone()
    }
}

/** A photo or PDF attached to an asset (later bills and documents too), with delete. */
@Composable
fun ThingFileScreen(container: AppContainer, fileId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: ThingFileViewModel = viewModel(key = "thing-file-$fileId") { ThingFileViewModel(container, fileId, context.cacheDir) }
    val file by vm.file.collectAsStateWithLifecycle()
    val content by vm.content.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 8.dp)) {
        Header(file?.title ?: "", onBack, stringResource(R.string.delete), LifeColors.Danger) { vm.delete(onBack) }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (val c = content) {
                RecordContent.Loading -> CircularProgressIndicator(color = LocalProfession.current.accent)
                RecordContent.Failed -> Text(stringResource(R.string.record_open_failed), color = LifeColors.TextMuted, fontSize = 14.sp, modifier = Modifier.padding(24.dp))
                is RecordContent.Image -> ZoomableImage(c.bitmap, file?.title)
                is RecordContent.Pdf -> PdfPages(vm, c.pages)
            }
        }
    }
}

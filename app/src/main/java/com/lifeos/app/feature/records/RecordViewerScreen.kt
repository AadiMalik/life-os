package com.lifeos.app.feature.records

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.domain.RecordKind
import java.time.LocalDate

/** Shows a saved photo (pinch to zoom) or PDF (scroll through pages), with delete. */
@Composable
fun RecordViewerScreen(container: AppContainer, recordId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: RecordViewerViewModel = viewModel(key = "record-$recordId") { RecordViewerViewModel(container, recordId, context.cacheDir) }
    val record by vm.record.collectAsStateWithLifecycle()
    val content by vm.content.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(record?.title ?: "", color = LifeColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                record?.let {
                    Text("${RecordKind.fromName(it.kind).label()} · ${dayLabel(LocalDate.parse(it.date), locale)}", color = LifeColors.TextMuted, fontSize = 12.sp)
                }
            }
            Text(
                stringResource(R.string.delete), color = LifeColors.Danger, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { confirmDelete = true }.padding(10.dp),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (val c = content) {
                RecordContent.Loading -> CircularProgressIndicator(color = LocalProfession.current.accent)
                RecordContent.Failed -> Text(stringResource(R.string.record_open_failed), color = LifeColors.TextMuted, fontSize = 14.sp, modifier = Modifier.padding(24.dp))
                is RecordContent.Image -> ZoomableImage(c.bitmap, record?.title)
                is RecordContent.Pdf -> PdfPages(vm, c.pages)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_record_q)) },
            text = { Text(stringResource(R.string.delete_record_body)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text(stringResource(R.string.delete), color = LifeColors.Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ZoomableImage(bitmap: ImageBitmap, description: String?) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 6f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
    }
    Image(
        bitmap, contentDescription = description, contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize().padding(12.dp).transformable(state)
            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
    )
}

@Composable
private fun PdfPages(vm: RecordViewerViewModel, pages: Int) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(pages) { i ->
                val page by produceState<ImageBitmap?>(null, i, widthPx) { value = vm.renderPage(i, widthPx) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val bmp = page
                    if (bmp != null) {
                        Image(bmp, contentDescription = null, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)))
                    } else {
                        Box(Modifier.fillMaxWidth().aspectRatio(0.707f).clip(RoundedCornerShape(8.dp)).background(LifeColors.TextFaint.copy(alpha = 0.15f)))
                    }
                    Text(stringResource(R.string.page_of, i + 1, pages), color = LifeColors.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

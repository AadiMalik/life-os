package com.lifeos.app.feature.scan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.domain.DocumentEdges
import com.lifeos.app.domain.Pt
import com.lifeos.app.domain.Quad
import com.lifeos.app.domain.ScanText
import com.lifeos.app.domain.DocType
import com.lifeos.app.domain.Extracted
import com.lifeos.app.domain.ScanDates
import com.lifeos.app.domain.Scripts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.platform.LocalContext as LocalCtx

/**
 * Smart scan, step 1: take a photo (or pick one), find the page and let the user fix its corners,
 * then flatten it. Reading the text comes in the next step. Nothing leaves the phone.
 */
@Composable
fun ScanScreen(container: com.lifeos.app.AppContainer, onBack: () -> Unit, type: DocType? = null) {
    val app = LocalContext.current.applicationContext as android.app.Application
    val vm: ScanViewModel = viewModel { ScanViewModel(app, container).also { it.preferredType = type } }
    val members by vm.members.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val step by vm.step.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var hasCamera by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCamera = it }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::onPicked) }
    val pickPhoto = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    ScanContent(
        step = step, error = error, hasCamera = hasCamera, onBack = onBack,
        onAllowCamera = { askCamera.launch(Manifest.permission.CAMERA) },
        onGallery = pickPhoto,
        camera = { modifier -> CameraPreview(modifier, onCaptured = vm::onCaptured) },
        onMoveCorner = vm::moveCorner, onWholePhoto = vm::useWholePhoto,
        onConfirm = vm::confirmCrop, onRetake = vm::retake, onPickType = vm::pickType,
        members = members, onReview = vm::review, onEdit = vm::edit, onSaveOne = vm::saveOne, onPickMember = vm::pickMember, onSave = vm::save, onBackToPage = vm::backToPage,
    )
}

@Composable
fun ScanContent(
    step: ScanStep,
    error: Boolean,
    hasCamera: Boolean,
    onBack: () -> Unit,
    onAllowCamera: () -> Unit,
    onGallery: () -> Unit,
    camera: @Composable (Modifier) -> Unit,
    onMoveCorner: (Int, Pt) -> Unit,
    onWholePhoto: () -> Unit,
    onConfirm: () -> Unit,
    onRetake: () -> Unit,
    onPickType: (DocType) -> Unit = {},
    members: List<com.lifeos.app.data.db.FamilyMember> = emptyList(),
    onReview: () -> Unit = {},
    onEdit: (com.lifeos.app.domain.ReviewDraft) -> Unit = {},
    onSaveOne: (Int) -> Unit = {},
    onPickMember: (Long) -> Unit = {},
    onSave: () -> Unit = {},
    onBackToPage: () -> Unit = {},
) {
    val p = LocalProfession.current
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Text(
                stringResource(R.string.smart_scan), color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 6.dp),
            )
            Text(
                stringResource(R.string.offline), color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(Color(0x1F4ADE80)).border(1.dp, Color(0x594ADE80), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }

        when (step) {
            ScanStep.Camera -> CameraStep(hasCamera, error, onAllowCamera, onGallery, camera)
            ScanStep.Working -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = p.accent)
            }
            is ScanStep.Crop -> {
                Text(
                    stringResource(if (step.found) R.string.scan_found else R.string.scan_not_found),
                    color = if (step.found) LifeColors.TextMuted else Color(0xFFFDE68A), fontSize = 13.sp,
                )
                CropView(step, Modifier.fillMaxWidth().weight(1f), onMoveCorner)
                Text(
                    stringResource(R.string.scan_whole_photo), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onWholePhoto).padding(vertical = 4.dp),
                )
                Buttons(R.string.retake, onRetake, R.string.scan_use_page, onConfirm, enabled = DocumentEdges.isConvex(step.quad))
            }
            is ScanStep.Page -> {
                Box(
                    Modifier.fillMaxWidth().weight(0.8f).clip(RoundedCornerShape(22.dp)).background(Color(0x73000000))
                        .border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(22.dp)).padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(step.page.asImageBitmap(), contentDescription = stringResource(R.string.scan_page), contentScale = ContentScale.Fit)
                }
                if (step.text != null && !step.text.isEmpty) TypeChips(step.type, onPickType)
                val fields = remember(step.text, step.type) { step.fields }
                if (fields != null) FieldsCard(fields, step.text?.text.orEmpty(), Modifier.fillMaxWidth().weight(1f))
                else ReadText(step.text, Modifier.fillMaxWidth().weight(1f))
                Buttons(R.string.retake, onRetake, R.string.scan_review, onReview, enabled = fields != null)
            }
            is ScanStep.Review -> {
                ReviewForm(step, members, onEdit, onSaveOne, onPickMember, Modifier.fillMaxWidth().weight(1f))
                Buttons(
                    R.string.back, onBackToPage, if (step.saving) R.string.saving else R.string.confirm_save, onSave,
                    enabled = !step.saving && step.problems.isEmpty(),
                )
            }
            is ScanStep.Saved -> {
                Column(
                    Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("✓", color = p.accent, fontSize = 54.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            step.type == DocType.Prescription && step.photo -> stringResource(R.string.scan_saved_rx_photo, step.medicines)
                            step.type == DocType.Prescription -> stringResource(R.string.scan_saved_rx, step.medicines)
                            step.type == DocType.Bill -> stringResource(R.string.scan_saved_bill)
                            step.type == DocType.Document -> stringResource(R.string.scan_saved_doc)
                            step.note == com.lifeos.app.domain.NoteTarget.Tasks -> stringResource(R.string.scan_saved_tasks, step.medicines)
                            step.note == com.lifeos.app.domain.NoteTarget.List -> stringResource(R.string.scan_saved_list, step.medicines)
                            step.note != null -> stringResource(R.string.scan_saved_note)
                            else -> stringResource(R.string.scan_saved_report)
                        },
                        color = LifeColors.Text, fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center,
                    )
                }
                Buttons(R.string.scan_another, onRetake, R.string.done, onBack, enabled = true)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CameraStep(
    hasCamera: Boolean, error: Boolean, onAllowCamera: () -> Unit, onGallery: () -> Unit, camera: @Composable (Modifier) -> Unit,
) {
    val p = LocalProfession.current
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier.fillMaxWidth().weight(1f).clip(shape).background(Color(0x73000000)).border(1.dp, LifeColors.GlassBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (hasCamera) camera(Modifier.fillMaxSize())
        else Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.scan_camera_why), color = LifeColors.Text, fontSize = 14.sp, lineHeight = 20.sp)
            Text(
                stringResource(R.string.allow_camera), color = Color(0xFF071018), fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                    .clickable(onClick = onAllowCamera).padding(horizontal = 18.dp, vertical = 12.dp),
            )
        }
        Brackets(p.accent)
    }
    if (error) Text(stringResource(R.string.scan_photo_failed), color = Color(0xFFFCA5A5), fontSize = 13.sp)
    Text(stringResource(R.string.scan_tip), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 17.sp)
    Text(
        stringResource(R.string.scan_from_gallery), color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onGallery).padding(vertical = 8.dp),
    )
}

/** Accent corner brackets over the viewfinder, as in the design. */
@Composable
private fun Brackets(color: Color) {
    Canvas(Modifier.fillMaxSize().padding(14.dp)) {
        val l = 26.dp.toPx(); val s = 3.dp.toPx()
        val w = size.width; val h = size.height
        listOf(
            listOf(Offset(0f, l), Offset(0f, 0f), Offset(l, 0f)),
            listOf(Offset(w - l, 0f), Offset(w, 0f), Offset(w, l)),
            listOf(Offset(w, h - l), Offset(w, h), Offset(w - l, h)),
            listOf(Offset(l, h), Offset(0f, h), Offset(0f, h - l)),
        ).forEach { pts ->
            val path = Path().apply { moveTo(pts[0].x, pts[0].y); lineTo(pts[1].x, pts[1].y); lineTo(pts[2].x, pts[2].y) }
            drawPath(path, color, style = Stroke(s, cap = StrokeCap.Round))
        }
    }
}

/** The photo, fitted, with the page outline and four draggable corner handles. */
@Composable
private fun CropView(step: ScanStep.Crop, modifier: Modifier, onMoveCorner: (Int, Pt) -> Unit) {
    val p = LocalProfession.current
    val image = remember(step.photo) { step.photo.asImageBitmap() }
    val current by rememberUpdatedState(step)
    val reach = with(LocalDensity.current) { 44.dp.toPx() }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(22.dp)).background(Color(0x73000000)), contentAlignment = Alignment.Center) {
        val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
        val scale = minOf(boxW / step.photo.width, boxH / step.photo.height)
        val left = (boxW - step.photo.width * scale) / 2f
        val top = (boxH - step.photo.height * scale) / 2f
        fun toView(pt: Pt) = Offset(left + pt.x * scale, top + pt.y * scale)
        fun toImage(o: Offset) = Pt((o.x - left) / scale, (o.y - top) / scale)
        var dragging by remember { mutableStateOf<Int?>(null) }
        Canvas(
            Modifier.fillMaxSize().pointerInput(scale, left, top) {
                detectDragGestures(
                    onDragStart = { o -> dragging = DocumentEdges.nearestCorner(current.quad, toImage(o), reach / scale) },
                    onDragEnd = { dragging = null }, onDragCancel = { dragging = null },
                ) { change, _ ->
                    val i = dragging ?: return@detectDragGestures
                    change.consume()
                    onMoveCorner(i, toImage(change.position))
                }
            },
        ) {
            drawImage(
                image, dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()),
                dstSize = androidx.compose.ui.unit.IntSize((step.photo.width * scale).toInt(), (step.photo.height * scale).toInt()),
            )
            val pts = step.quad.points.map(::toView)
            // Dim everything outside the page.
            val outside = Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close()
            }
            drawPath(outside, Color(0x8C000000))
            val edge = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
            drawPath(edge, p.accent, style = Stroke(2.5.dp.toPx()))
            pts.forEachIndexed { i, o ->
                drawCircle(Color(0xCC071018), radius = 13.dp.toPx(), center = o)
                drawCircle(p.accent, radius = if (dragging == i) 11.dp.toPx() else 8.dp.toPx(), center = o)
            }
        }
    }
}

/** The fields found for the chosen type, as label/value rows like the design. Missing ones say so. */
@Composable
private fun FieldsCard(fields: Extracted, rawText: String, modifier: Modifier) {
    val shape = RoundedCornerShape(22.dp)
    var showText by remember { mutableStateOf(false) }
    val missing = stringResource(R.string.not_found)
    Column(
        modifier.clip(shape).background(Color(0xB8080C14)).border(1.dp, LifeColors.GlassBorder, shape)
            .verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        fieldRows(fields).forEach { (label, value) ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(stringResource(label).uppercase(), color = Color(0xFFA3B0C2), fontSize = 10.sp, letterSpacing = 0.6.sp)
                Text(
                    value ?: missing, color = if (value != null) LifeColors.Text else LifeColors.TextFaint, fontSize = 14.sp,
                    fontWeight = if (value != null) FontWeight.SemiBold else FontWeight.Normal,
                    style = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                )
            }
        }
        Text(
            stringResource(if (showText) R.string.scan_hide_text else R.string.scan_show_text), color = LocalProfession.current.accent,
            fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { showText = !showText }.padding(vertical = 8.dp),
        )
        if (showText) Text(rawText, color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 17.sp, style = LocalTextStyle.current.copy(textDirection = TextDirection.Content))
    }
}

private fun money(v: Long) = "Rs " + java.text.NumberFormat.getIntegerInstance(java.util.Locale.ENGLISH).format(v)

@Composable
private fun fieldRows(f: Extracted): List<Pair<Int, String?>> = when (f) {
    is Extracted.Bill -> listOf(
        R.string.sf_bill to listOfNotNull(f.kind, f.company).joinToString(" · ").ifEmpty { null },
        R.string.sf_reference to f.reference,
        R.string.sf_amount to f.amount?.let(::money),
        R.string.sf_due_date to f.dueDate?.let(ScanDates::format),
    ) + listOfNotNull(f.amountAfterDue?.let { R.string.sf_after_due to money(it) })
    is Extracted.Prescription -> listOf(R.string.sf_doctor to f.doctor) +
        (if (f.medicines.isEmpty()) listOf(R.string.sf_medicines to null) else f.medicines.map { m ->
            R.string.sf_medicine to listOf(
                listOf(m.name, m.dose).filter { it.isNotEmpty() }.joinToString(" "),
                m.times.joinToString(", ") { com.lifeos.app.domain.MedicineSchedule.format(it) },
                m.instructions, m.days?.let { stringResource(R.string.sf_days, it) } ?: "",
            ).filter { it.isNotEmpty() }.joinToString(" · ")
        })
    is Extracted.Text -> listOf(R.string.sf_lines to f.lines.take(6).joinToString("\n").ifEmpty { null })
    is Extracted.Report -> listOf(R.string.sf_test to f.title, R.string.sf_lab to f.lab, R.string.sf_date to f.date?.let(ScanDates::format))
    is Extracted.Document -> listOf(
        R.string.sf_document to f.kind, R.string.sf_number to f.number, R.string.sf_name to f.name,
        R.string.sf_expiry to f.expiry?.let(ScanDates::format),
    )
}

/** Bill / Prescription / Report / Document, as in the design; the guess is pre-selected. */
@Composable
private fun TypeChips(selected: DocType?, onPick: (DocType) -> Unit) {
    val p = LocalProfession.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (selected == null) Text(stringResource(R.string.scan_what_type), color = Color(0xFFFDE68A), fontSize = 12.sp)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labels = DocType.entries.map { stringResource(it.label()) }
        val size = com.lifeos.app.core.ui.fittingFontSize(labels, (maxWidth - 8.dp - 12.dp) / labels.size - 8.dp, androidx.compose.ui.text.TextStyle(fontWeight = FontWeight.SemiBold), 12.sp)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0x0FFFFFFF)).border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(16.dp)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            DocType.entries.forEach { t ->
                val on = t == selected
                Box(
                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.accent else Color.Transparent).clickable { onPick(t) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(t.label()), color = if (on) Color(0xFF071018) else Color(0xFFC3CCD8), fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
        }
        }
    }
}

fun DocType.label() = when (this) {
    DocType.Bill -> R.string.doc_bill
    DocType.Prescription -> R.string.doc_prescription
    DocType.Report -> R.string.doc_report
    DocType.Document -> R.string.doc_document
    DocType.Note -> R.string.doc_note
}

/** What the readers found, as plain lines; Urdu lines are right-aligned. */
@Composable
private fun ReadText(text: ScanText?, modifier: Modifier) {
    val p = LocalProfession.current
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape).background(Color(0xB8080C14)).border(1.dp, LifeColors.GlassBorder, shape)
            .verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.scan_text_found).uppercase(), color = LifeColors.TextMuted, fontSize = 10.sp, letterSpacing = 0.6.sp)
        when {
            text == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = p.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.scan_reading), color = LifeColors.TextMuted, fontSize = 13.sp)
            }
            text.isEmpty -> Text(stringResource(R.string.scan_no_text), color = Color(0xFFFDE68A), fontSize = 13.sp, lineHeight = 18.sp)
            else -> text.lines.forEach { l ->
                val urdu = Scripts.isUrdu(l.text)
                Text(
                    l.text, color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.fillMaxWidth(),
                    textAlign = if (urdu) TextAlign.Right else TextAlign.Left,
                    style = LocalTextStyle.current.copy(textDirection = if (urdu) TextDirection.Rtl else TextDirection.Ltr),
                )
            }
        }
        Text(stringResource(R.string.scan_check_note), color = LifeColors.TextFaint, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Buttons(secondary: Int, onSecondary: () -> Unit, primary: Int, onPrimary: () -> Unit, enabled: Boolean) {
    val p = LocalProfession.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x0FFFFFFF))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp)).clickable(onClick = onSecondary),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(secondary), color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        Box(
            Modifier.weight(2f).height(54.dp).clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(p.accent, p.accent2)), alpha = if (enabled) 1f else 0.4f)
                .clickable(enabled = enabled, onClick = onPrimary),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(primary), color = Color(0xFF071018), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

/** CameraX preview with a shutter and a torch switch. Photos are limited to about 5 MP: plenty for text. */
@Composable
private fun CameraPreview(modifier: Modifier, onCaptured: (Bitmap, Int) -> Unit) {
    val context = LocalCtx.current
    val owner = LocalLifecycleOwner.current
    val p = LocalProfession.current
    var busy by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            imageCaptureResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(2592, 1944), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                .build()
        }
    }
    DisposableEffect(owner) {
        controller.bindToLifecycle(owner)
        onDispose { controller.unbind() }
    }
    Box(modifier) {
        AndroidView(
            factory = { ctx -> PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; this.controller = controller } },
            modifier = Modifier.fillMaxSize(),
        )
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 22.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(60.dp))
            Box(
                Modifier.size(72.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).padding(7.dp).clip(CircleShape)
                    .background(if (busy) Color.White.copy(alpha = 0.4f) else Color.White)
                    .clickable(enabled = !busy) {
                        busy = true
                        controller.takePicture(
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    val bmp = runCatching { image.toBitmap() }.getOrNull()
                                    val rotation = image.imageInfo.rotationDegrees
                                    image.close()
                                    busy = false
                                    bmp?.let { onCaptured(it, rotation) }
                                }
                                override fun onError(exception: ImageCaptureException) { busy = false }
                            },
                        )
                    },
            )
            Text(
                stringResource(if (torch) R.string.torch_off else R.string.torch_on), color = if (torch) p.accent else Color.White,
                fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.width(60.dp).padding(start = 12.dp).clickable {
                    torch = !torch
                    controller.enableTorch(torch)
                },
            )
        }
    }
}

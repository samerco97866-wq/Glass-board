package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.example.data.BoardItemEntity
import com.example.data.BoardItemType
import com.example.data.BoardLinkEntity
import com.example.data.MediaStorageManager
import com.example.services.AudioRecorderState
import com.example.services.ExportedRegionResult
import com.example.services.ExportedVideoResult
import com.example.services.RecordingPhase
import com.example.ui.components.ClippingColorPickerRow
import com.example.ui.components.GlassButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassCircleIconButton
import com.example.ui.components.NoteDesignPickerRow
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.decodeClippingColorVariantIndex
import com.example.ui.theme.decodeClippingShapeIndex
import com.example.ui.theme.encodeClippingDesignIndex
import java.util.Locale

@Composable
fun NoteEditorDialog(
    initialItem: BoardItemEntity? = null,
    initialType: BoardItemType = BoardItemType.STICKY_NOTE,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String, type: BoardItemType, designIndex: Int) -> Unit
) {
    val tokens = LocalGlassTokens.current
    val resolvedType = remember(initialItem, initialType) {
        val raw = initialItem?.itemType ?: initialType
        if (raw == BoardItemType.CLIPPING) BoardItemType.CLIPPING else BoardItemType.STICKY_NOTE
    }
    val isClipping = resolvedType == BoardItemType.CLIPPING

    var title by remember(initialItem) { mutableStateOf(initialItem?.title ?: "") }
    var body by remember(initialItem) { mutableStateOf(initialItem?.content ?: "") }
    var selectedDesign by remember(initialItem) {
        val rawIdx = initialItem?.designIndex ?: 0
        mutableIntStateOf(if (isClipping) decodeClippingShapeIndex(rawIdx) else rawIdx)
    }
    var selectedColorVariant by remember(initialItem) {
        val rawIdx = initialItem?.designIndex ?: 0
        mutableIntStateOf(if (isClipping) decodeClippingColorVariantIndex(rawIdx) else 0)
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    initialItem == null && isClipping -> "إضافة قصاصة"
                    initialItem == null && !isClipping -> "إضافة ملاحظة"
                    isClipping -> "تعديل القصاصة"
                    else -> "تعديل الملاحظة"
                }
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                if (isClipping) {
                    // Clippings ("قصاصة"): Ask for Title first, then Body content
                    OutlinedTextField(
                        value = title,
                        onValueChange = {
                            title = it
                            validationError = null
                        },
                        label = { Text("عنوان القصاصة (مطلوب)") },
                        singleLine = true,
                        isError = validationError != null,
                        supportingText = validationError?.let { msg -> { Text(msg) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_title_input")
                    )

                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("محتوى القصاصة") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_body_input")
                    )
                } else {
                    // Notes ("ملاحظة"): Straight to text field with NO title step at all
                    OutlinedTextField(
                        value = body,
                        onValueChange = {
                            body = it
                            validationError = null
                        },
                        label = { Text("نص الملاحظة") },
                        placeholder = { Text("اكتب ملاحظتك هنا مباشرة...") },
                        isError = validationError != null,
                        supportingText = validationError?.let { msg -> { Text(msg) } },
                        minLines = 4,
                        maxLines = 7,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_body_input")
                    )
                }

                Text(
                    text = if (isClipping) "اختر شكل القصاصة (5 أشكال):" else "اختر شكل الملاحظة (5 أشكال):",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.textPrimary
                )
                NoteDesignPickerRow(
                    itemType = resolvedType,
                    selectedDesignIndex = selectedDesign,
                    onSelectDesign = { selectedDesign = it },
                    selectedColorVariant = if (isClipping) selectedColorVariant else 0
                )

                if (isClipping) {
                    Text(
                        text = "اختر لون القصاصة (6 ألوان):",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.textPrimary
                    )
                    ClippingColorPickerRow(
                        selectedShapeIndex = selectedDesign,
                        selectedColorVariant = selectedColorVariant,
                        onSelectColorVariant = { selectedColorVariant = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isClipping) {
                        if (title.trim().isEmpty()) {
                            validationError = "يرجى إدخال عنوان للقصاصة قبل الحفظ"
                        } else {
                            onSave(
                                title.trim(),
                                body,
                                resolvedType,
                                encodeClippingDesignIndex(selectedDesign, selectedColorVariant)
                            )
                        }
                    } else {
                        if (body.trim().isEmpty()) {
                            validationError = "يرجى كتابة نص الملاحظة قبل الحفظ"
                        } else {
                            onSave("", body, resolvedType, selectedDesign)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.palette.primary),
                modifier = Modifier.testTag("save_note_button")
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}

@Composable
fun AudioRecorderDialog(
    state: AudioRecorderState,
    suggestedDefaultTitle: String,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onTogglePreview: () -> Unit,
    onSeekPreview: (Long) -> Unit,
    onReRecord: () -> Unit,
    onDiscardAndClose: () -> Unit,
    onSave: (title: String) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    var title by remember { mutableStateOf("") }
    var titleError by remember { mutableStateOf<String?>(null) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var permissionDeniedMsg by remember { mutableStateOf<String?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedMsg = null
            onStartRecording()
        } else {
            permissionDeniedMsg = "يلزم السماح بصلاحية الميكروفون لتسجيل الصوت"
        }
    }

    val requestCancel = {
        if (state.phase == RecordingPhase.RECORDING || state.phase == RecordingPhase.RECORDED) {
            showDiscardConfirm = true
        } else {
            onDiscardAndClose()
        }
    }

    val triggerStart = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            permissionDeniedMsg = null
            onStartRecording()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Dialog(
        onDismissRequest = requestCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            GlassCard(
                elevated = true,
                shape = RoundedCornerShape(30.dp),
                elevation = 24.dp,
                modifier = Modifier
                    .widthIn(max = com.example.ui.theme.LocalAdaptiveSpec.current.dialogMaxWidth)
                    .fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 20.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "تسجيل صوتي",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )

                        GlassCircleIconButton(
                            onClick = requestCancel,
                            visualSize = 38.dp,
                            modifier = Modifier.testTag("cancel_audio_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "إغلاق",
                                tint = tokens.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    state.error?.let { err ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    permissionDeniedMsg?.let { err ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    when (state.phase) {
                        RecordingPhase.IDLE -> {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(116.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(112.dp)
                                        .background(
                                            Brush.radialGradient(
                                                listOf(
                                                    tokens.palette.secondary.copy(alpha = 0.30f),
                                                    tokens.palette.primary.copy(alpha = 0.10f),
                                                    Color.Transparent
                                                )
                                            ),
                                            CircleShape
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .size(86.dp)
                                        .border(
                                            1.5.dp,
                                            tokens.palette.secondary.copy(alpha = 0.25f),
                                            CircleShape
                                        )
                                )
                                Surface(
                                    onClick = triggerStart,
                                    shape = CircleShape,
                                    shadowElevation = 14.dp,
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .size(72.dp)
                                        .testTag("start_audio_record_button")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(72.dp)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(tokens.palette.secondary, tokens.palette.primary)
                                                )
                                            )
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = "بدء التسجيل",
                                            tint = Color.White,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "اضغط لبدء التسجيل",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "الحد الأقصى للتسجيل 30 ثانية — يمكنك تسمية التسجيل بعد إنهائه",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary
                            )

                            Spacer(modifier = Modifier.height(18.dp))
                            Row(
                                horizontalArrangement = Arrangement.End,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = requestCancel,
                                    shape = CircleShape,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("إلغاء")
                                }
                            }
                        }

                        RecordingPhase.RECORDING -> {
                            val elapsedSec = (state.elapsedMs / 1000L).coerceIn(0L, 30L)
                            val remainingSec = (30L - elapsedSec).coerceIn(0L, 30L)
                            val progress = (state.elapsedMs.toFloat() / state.maxDurationMs.toFloat()).coerceIn(0f, 1f)

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(MaterialTheme.colorScheme.error, CircleShape)
                                )
                                Text(
                                    text = "جارٍ التسجيل...",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.palette.secondary
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = String.format(Locale("ar"), "00:%02d", elapsedSec),
                                style = MaterialTheme.typography.displayMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )

                            Spacer(modifier = Modifier.height(18.dp))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val dashCount = 26
                                val activeCount = ((progress * dashCount).toInt()).coerceAtLeast(1)
                                repeat(dashCount) { idx ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(4.dp)
                                            .background(
                                                color = if (idx < activeCount) tokens.palette.secondary else tokens.palette.secondary.copy(alpha = 0.35f),
                                                shape = CircleShape
                                            )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            LinearProgressIndicator(
                                progress = { progress },
                                color = tokens.palette.secondary,
                                trackColor = tokens.palette.secondary.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                            )

                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "يُنهى التسجيل تلقائياً بعد $remainingSec ثانية",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary
                            )

                            Spacer(modifier = Modifier.height(18.dp))
                            GlassButton(
                                onClick = onStopRecording,
                                accentColor = MaterialTheme.colorScheme.error,
                                secondaryAccent = tokens.palette.secondary,
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("stop_audio_record_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "إيقاف وإنهاء",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
                                )
                            }
                        }

                        RecordingPhase.RECORDED -> {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "عنوان التسجيل — يظهر فوق بطاقة الصوت على اللوحة",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = tokens.textPrimary
                                )

                                OutlinedTextField(
                                    value = title,
                                    onValueChange = {
                                        title = it
                                        titleError = null
                                    },
                                    placeholder = { Text(suggestedDefaultTitle) },
                                    singleLine = true,
                                    isError = titleError != null,
                                    supportingText = titleError?.let { msg -> { Text(msg) } },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("audio_title_input")
                                )

                                GlassCard(
                                    shape = RoundedCornerShape(22.dp),
                                    elevation = 8.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val totalDurMs = state.previewDurationMs.coerceAtLeast(state.elapsedMs).coerceAtLeast(1000L)
                                    val posSecs = (state.previewPositionMs / 1000L).coerceIn(0L, 30L)
                                    val totalSecs = (totalDurMs / 1000L).coerceIn(1L, 30L)
                                    val previewFrac = (state.previewPositionMs.toFloat() / totalDurMs.toFloat()).coerceIn(0f, 1f)

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Surface(
                                            onClick = onTogglePreview,
                                            shape = CircleShape,
                                            shadowElevation = 8.dp,
                                            color = tokens.palette.secondary,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("preview_audio_button")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (state.isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                    contentDescription = if (state.isPreviewPlaying) "إيقاف المعاينة" else "استماع للمعاينة",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }

                                        Slider(
                                            value = previewFrac,
                                            onValueChange = { frac ->
                                                onSeekPreview((frac * totalDurMs).toLong())
                                            },
                                            colors = SliderDefaults.colors(
                                                thumbColor = tokens.palette.secondary,
                                                activeTrackColor = tokens.palette.secondary,
                                                inactiveTrackColor = tokens.palette.primary.copy(alpha = 0.16f)
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("preview_audio_scrub_slider")
                                        )

                                        Text(
                                            text = String.format(Locale("ar"), "00:%02d / 00:%02d", posSecs, totalSecs),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.textPrimary
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                @OptIn(ExperimentalLayoutApi::class)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    GlassButton(
                                        onClick = {
                                            onSave(title.trim().ifEmpty { suggestedDefaultTitle })
                                        },
                                        accentColor = tokens.palette.secondary,
                                        secondaryAccent = tokens.palette.primary,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("save_audio_button")
                                    ) {
                                        Text(
                                            text = "إضافة إلى اللوحة",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White,
                                            textAlign = TextAlign.Center
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            title = ""
                                            titleError = null
                                            onReRecord()
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("إعادة التسجيل")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("تجاهل التسجيل؟") },
            text = { Text("لديك تسجيل صوتي غير محفوظ. هل تريد إلغاءه وحذفه أم الاستمرار؟") },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirm = false
                        onDiscardAndClose()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("تجاهل وحذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("الاحتفاظ بالتسجيل")
                }
            }
        )
    }
}

@Composable
fun ItemLinksDialog(
    targetItem: BoardItemEntity,
    allItems: List<BoardItemEntity>,
    links: List<BoardLinkEntity>,
    onDeleteLink: (String) -> Unit,
    onAddAnotherLink: () -> Unit,
    onDismiss: () -> Unit
) {
    val itemMap = remember(allItems) { allItems.associateBy { it.id } }
    val relatedLinks = remember(links, targetItem.id) {
        links.filter { it.fromItemId == targetItem.id || it.toItemId == targetItem.id }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("روابط: ${targetItem.title}") },
        text = {
            if (relatedLinks.isEmpty()) {
                Text("لا توجد خيوط مرتبطة بهذا العنصر بعد.")
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                ) {
                    items(relatedLinks, key = { it.id }) { link ->
                        val otherId = if (link.fromItemId == targetItem.id) link.toItemId else link.fromItemId
                        val other = itemMap[otherId]
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            tonalElevation = 2.dp
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LinkOff,
                                    contentDescription = null,
                                    tint = androidx.compose.ui.graphics.Color(link.colorHex),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = other?.title ?: "عنصر",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onDeleteLink(link.id) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "حذف الرابط",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onAddAnotherLink()
                }
            ) {
                Text("إضافة رابط جديد")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}

@Composable
fun ThreadOptionsDialog(
    link: BoardLinkEntity,
    fromLabel: String,
    toLabel: String,
    onRandomizeStyle: () -> Unit,
    onDeleteLink: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("خيارات خيط الربط") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "يربط بين: $fromLabel — $toLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary
                )
                GlassButton(
                    onClick = onRandomizeStyle,
                    accentColor = tokens.palette.primary,
                    secondaryAccent = tokens.palette.secondary,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("change_thread_style_button")
                ) {
                    Text(
                        text = "تغيير شكل ولون الخيط",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
                Button(
                    onClick = {
                        onDeleteLink()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("delete_tapped_thread_button")
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("حذف هذا الربط")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق")
            }
        }
    )
}

@Composable
fun ExportSuccessDialog(
    result: ExportedRegionResult,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = tokens.palette.primary
            )
        },
        title = { Text("تم تصدير المنطقة المحددة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (result.savedToGallery) "تم حفظ الصورة عالية الدقة في معرض الجهاز بنجاح."
                    else "تم إنشاء الصورة، لكن تعذر حفظها تلقائياً في المعرض. يمكنك مشاركتها أو حفظها باستخدام زر المشاركة."
                )
                Text(
                    text = "الأبعاد: ${result.widthPx} × ${result.heightPx} بكسل",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = tokens.textSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, result.shareUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, "مشاركة صورة السبورة"))
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.palette.primary)
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("مشاركة الصورة")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("تم") }
        }
    )
}

@Composable
fun AudioTitleEditorDialog(
    dialogTitle: String,
    initialTitle: String,
    suggestedPlaceholder: String = "مقطع صوتي",
    confirmLabel: String = "حفظ",
    durationMs: Long? = null,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val tokens = LocalGlassTokens.current
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (durationMs != null && durationMs > 0L) {
                    Text(
                        text = "المدة: ${MediaStorageManager.formatMediaDuration(durationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = tokens.palette.tertiary
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        validationError = null
                    },
                    label = { Text("عنوان المقطع الصوتي") },
                    placeholder = { Text(suggestedPlaceholder) },
                    singleLine = true,
                    isError = validationError != null,
                    supportingText = validationError?.let { msg -> { Text(msg) } },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audio_rename_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = title.trim()
                    if (trimmed.isEmpty()) {
                        validationError = "يرجى إدخال عنوان"
                    } else {
                        onSave(trimmed)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.palette.primary),
                modifier = Modifier.testTag("confirm_audio_title_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}

@Composable
fun VideoExportSuccessDialog(
    result: ExportedVideoResult,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = tokens.palette.primary
            )
        },
        title = { Text("تم تصدير الفيديو بنجاح") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (result.savedToGallery) "تم حفظ الفيديو عالي الجودة في معرض الجهاز (Movies/GlassWhiteboard)."
                    else "تم إنشاء الفيديو، لكن تعذر حفظه تلقائياً في المعرض. يمكنك مشاركته أو حفظه باستخدام زر المشاركة."
                )
                Text(
                    text = "الأبعاد: ${result.widthPx} × ${result.heightPx} بكسل",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = tokens.textSecondary
                )
                Text(
                    text = "المدة: ${MediaStorageManager.formatMediaDuration(result.durationMs)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = tokens.textSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "video/mp4"
                        putExtra(Intent.EXTRA_STREAM, result.shareUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, "مشاركة فيديو السبورة"))
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.palette.primary),
                modifier = Modifier.testTag("share_exported_video_button")
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("مشاركة الفيديو")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("تم") }
        }
    )
}

@Composable
fun VideoOrderSelectionDialog(
    videos: List<BoardItemEntity>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
    onPauseBackgroundAudio: () -> Unit = {}
) {
    val tokens = LocalGlassTokens.current
    var orderedIds by remember(videos) { mutableStateOf(videos.map { it.id }) }
    var previewingVideoId by remember(videos) { mutableStateOf<String?>(null) }
    val videoById = remember(videos) { videos.associateBy { it.id } }
    val originalIndexById = remember(videos) {
        videos.withIndex().associate { (i, item) -> item.id to i }
    }
    val previewVideo = remember(previewingVideoId, videoById) {
        previewingVideoId?.let { videoById[it] }
    }
    val totalDurationMs = remember(orderedIds, videoById) {
        orderedIds.sumOf { id -> (videoById[id]?.audioDurationMs ?: 0L).coerceAtLeast(500L) }
    }

    val handleDismiss: () -> Unit = {
        previewingVideoId = null
        onDismiss()
    }
    val handleConfirm: () -> Unit = {
        if (orderedIds.isNotEmpty()) {
            previewingVideoId = null
            onConfirm(orderedIds)
        }
    }

    Dialog(
        onDismissRequest = handleDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .testTag("video_order_dialog")
        ) {
            GlassCard(
                elevated = true,
                shape = RoundedCornerShape(28.dp),
                elevation = 24.dp,
                modifier = Modifier
                    .widthIn(max = com.example.ui.theme.LocalAdaptiveSpec.current.dialogMaxWidth)
                    .fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ترتيب تشغيل الفيديوهات",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = "ينتهي التصدير فور انتهاء آخر فيديو",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary
                            )
                        }
                        GlassCircleIconButton(
                            onClick = handleDismiss,
                            visualSize = 38.dp,
                            modifier = Modifier.testTag("dismiss_video_order_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "إغلاق",
                                tint = tokens.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (orderedIds.isEmpty()) {
                                "اضغط على الفيديوهات بالترتيب المطلوب"
                            } else {
                                "تم اختيار ${orderedIds.size} من ${videos.size}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.palette.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { orderedIds = emptyList() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("video_order_reset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = tokens.palette.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "إعادة الترتيب بالضغط",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.palette.secondary
                            )
                        }
                    }

                    if (previewVideo != null) {
                        val previewIdx = originalIndexById[previewVideo.id] ?: 0
                        key(previewVideo.id) {
                            DialogVideoPreviewPlayer(
                                videoPath = previewVideo.mediaPath,
                                fallbackDurationMs = previewVideo.audioDurationMs,
                                label = "معاينة: فيديو ${previewIdx + 1}",
                                onClose = { previewingVideoId = null }
                            )
                        }
                    }

                    val orderIndexMap = remember(orderedIds) {
                        orderedIds.withIndex().associate { (i, id) -> id to i }
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = if (previewVideo != null) 220.dp else 320.dp)
                    ) {
                        itemsIndexed(videos, key = { _, item -> item.id }) { origIdx, item ->
                            val orderIdx = orderIndexMap[item.id] ?: -1
                            val isSelected = orderIdx >= 0
                            val thumbFile = remember(item.mediaPath) {
                                item.mediaPath?.let { path ->
                                    val t = MediaStorageManager.thumbnailPathForVideo(path)
                                    File(t).takeIf { it.exists() }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) {
                                    tokens.palette.primary.copy(alpha = 0.11f)
                                } else {
                                    tokens.glassSurface.copy(alpha = 0.55f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) {
                                            tokens.palette.primary.copy(alpha = 0.55f)
                                        } else {
                                            tokens.glassBorderStart.copy(alpha = 0.45f)
                                        },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clip(RoundedCornerShape(16.dp))
                                    .testTag("video_order_item_${item.id}")
                                    .clickable {
                                        orderedIds = if (isSelected) {
                                            orderedIds - item.id
                                        } else {
                                            orderedIds + item.id
                                        }
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(
                                                color = if (isSelected) tokens.palette.primary else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .border(
                                                width = 1.6.dp,
                                                color = if (isSelected) tokens.palette.primary else tokens.textSecondary.copy(alpha = 0.45f),
                                                shape = CircleShape
                                            )
                                    ) {
                                        if (isSelected) {
                                            Text(
                                                text = "${orderIdx + 1}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }

                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .width(64.dp)
                                            .height(46.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(tokens.palette.primary.copy(alpha = 0.14f))
                                    ) {
                                        if (thumbFile != null) {
                                            AsyncImage(
                                                model = thumbFile,
                                                contentDescription = "معاينة الفيديو",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Videocam,
                                                contentDescription = null,
                                                tint = tokens.palette.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "فيديو ${origIdx + 1}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.textPrimary
                                        )
                                        Text(
                                            text = MediaStorageManager.formatMediaDuration(item.audioDurationMs),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = tokens.textSecondary
                                        )
                                    }

                                    val isPreviewing = previewingVideoId == item.id
                                    IconButton(
                                        onClick = {
                                            if (isPreviewing) {
                                                previewingVideoId = null
                                            } else {
                                                onPauseBackgroundAudio()
                                                previewingVideoId = item.id
                                            }
                                        },
                                        modifier = Modifier.testTag("video_order_preview_${item.id}")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .background(
                                                    color = if (isPreviewing) {
                                                        tokens.palette.primary
                                                    } else {
                                                        tokens.palette.primary.copy(alpha = 0.14f)
                                                    },
                                                    shape = CircleShape
                                                )
                                        ) {
                                            Icon(
                                                imageVector = if (isPreviewing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (isPreviewing) {
                                                    "إيقاف معاينة فيديو ${origIdx + 1}"
                                                } else {
                                                    "معاينة فيديو ${origIdx + 1}"
                                                },
                                                tint = if (isPreviewing) Color.White else tokens.palette.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    if (isSelected) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    if (orderIdx > 0) {
                                                        val list = orderedIds.toMutableList()
                                                        val tmp = list[orderIdx - 1]
                                                        list[orderIdx - 1] = list[orderIdx]
                                                        list[orderIdx] = tmp
                                                        orderedIds = list
                                                    }
                                                },
                                                enabled = orderIdx > 0,
                                                modifier = Modifier.testTag("video_order_up_${item.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowUpward,
                                                    contentDescription = "تقديم في الترتيب",
                                                    tint = if (orderIdx > 0) tokens.textPrimary else tokens.textSecondary.copy(alpha = 0.3f),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    if (orderIdx < orderedIds.lastIndex) {
                                                        val list = orderedIds.toMutableList()
                                                        val tmp = list[orderIdx + 1]
                                                        list[orderIdx + 1] = list[orderIdx]
                                                        list[orderIdx] = tmp
                                                        orderedIds = list
                                                    }
                                                },
                                                enabled = orderIdx < orderedIds.lastIndex,
                                                modifier = Modifier.testTag("video_order_down_${item.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowDownward,
                                                    contentDescription = "تأخير في الترتيب",
                                                    tint = if (orderIdx < orderedIds.lastIndex) tokens.textPrimary else tokens.textSecondary.copy(alpha = 0.3f),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "المدة الإجمالية",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.textSecondary
                            )
                            Text(
                                text = MediaStorageManager.formatMediaDuration(totalDurationMs),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = handleDismiss,
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("إلغاء", maxLines = 1)
                            }
                            GlassButton(
                                onClick = handleConfirm,
                                enabled = orderedIds.isNotEmpty(),
                                accentColor = tokens.palette.primary,
                                secondaryAccent = tokens.palette.secondary,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("confirm_video_order_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "بدء التصدير",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogVideoPreviewPlayer(
    videoPath: String?,
    fallbackDurationMs: Long,
    label: String,
    onClose: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    val videoFile = remember(videoPath) { videoPath?.takeIf { it.isNotBlank() }?.let(::File) }
    val fileExists = remember(videoFile) { videoFile != null && videoFile.exists() && videoFile.length() > 0L }

    val isReleased = remember(videoPath) { AtomicBoolean(false) }
    var activePlayer by remember(videoPath) { mutableStateOf<MediaPlayer?>(null) }
    var activeSurface by remember(videoPath) { mutableStateOf<Surface?>(null) }
    var isPrepared by remember(videoPath) { mutableStateOf(false) }
    var isPlaying by remember(videoPath) { mutableStateOf(false) }
    var isCompleted by remember(videoPath) { mutableStateOf(false) }
    var hasError by remember(videoPath) { mutableStateOf(!fileExists) }
    var currentPosMs by remember(videoPath) { mutableLongStateOf(0L) }
    var durationMs by remember(videoPath) { mutableLongStateOf(fallbackDurationMs.coerceAtLeast(0L)) }

    fun releasePlayer() {
        if (isReleased.compareAndSet(false, true)) {
            val mp = activePlayer
            activePlayer = null
            isPrepared = false
            isPlaying = false
            runCatching { mp?.stop() }
            runCatching { mp?.release() }
            val surf = activeSurface
            activeSurface = null
            runCatching { surf?.release() }
        }
    }

    fun applyCenterFit(textureView: TextureView, viewW: Int, viewH: Int, videoW: Int, videoH: Int) {
        if (videoW <= 0 || videoH <= 0 || viewW <= 0 || viewH <= 0) return
        val vw = viewW.toFloat()
        val vh = viewH.toFloat()
        val videoAspect = videoW.toFloat() / videoH.toFloat()
        val viewAspect = vw / vh
        val scaleX: Float
        val scaleY: Float
        if (videoAspect > viewAspect) {
            scaleX = 1f
            scaleY = viewAspect / videoAspect
        } else {
            scaleX = videoAspect / viewAspect
            scaleY = 1f
        }
        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, vw / 2f, vh / 2f)
        textureView.setTransform(matrix)
    }

    LaunchedEffect(activePlayer, isPrepared, isPlaying) {
        val mp = activePlayer ?: return@LaunchedEffect
        if (!isPrepared || !isPlaying) return@LaunchedEffect
        while (isActive && !isReleased.get()) {
            val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(currentPosMs)
            currentPosMs = pos.coerceAtLeast(0L)
            delay(150L)
        }
    }

    DisposableEffect(videoPath) {
        onDispose { releasePlayer() }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF10161D),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = tokens.palette.primary.copy(alpha = 0.4f),
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("video_order_preview_panel")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(Color(0xFF0A0F14))
            ) {
                if (fileExists && !hasError && videoFile != null) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                val textureView = this
                                isOpaque = false
                                keepScreenOn = true
                                var videoW = 0
                                var videoH = 0
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                        if (isReleased.get()) return
                                        val surface = Surface(st)
                                        activeSurface = surface
                                        runCatching {
                                            val mp = MediaPlayer().apply {
                                                setDataSource(videoFile.absolutePath)
                                                setSurface(surface)
                                                isLooping = false
                                                setOnVideoSizeChangedListener { _, w, h ->
                                                    if (isReleased.get()) return@setOnVideoSizeChangedListener
                                                    videoW = w
                                                    videoH = h
                                                    applyCenterFit(textureView, textureView.width, textureView.height, w, h)
                                                }
                                                setOnPreparedListener { player ->
                                                    if (isReleased.get()) return@setOnPreparedListener
                                                    isPrepared = true
                                                    val d = runCatching { player.duration.toLong() }.getOrDefault(0L)
                                                    if (d > 0L) durationMs = d
                                                    runCatching { player.start() }
                                                        .onSuccess {
                                                            isCompleted = false
                                                            isPlaying = true
                                                        }
                                                        .onFailure {
                                                            hasError = true
                                                            releasePlayer()
                                                        }
                                                }
                                                setOnCompletionListener {
                                                    if (isReleased.get()) return@setOnCompletionListener
                                                    isPlaying = false
                                                    isCompleted = true
                                                    currentPosMs = durationMs
                                                }
                                                setOnErrorListener { _, _, _ ->
                                                    if (!isReleased.get()) {
                                                        hasError = true
                                                        releasePlayer()
                                                    }
                                                    true
                                                }
                                                prepareAsync()
                                            }
                                            if (isReleased.get()) {
                                                runCatching { mp.release() }
                                            } else {
                                                activePlayer = mp
                                            }
                                        }.onFailure {
                                            hasError = true
                                            releasePlayer()
                                        }
                                    }

                                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                                        if (!isReleased.get()) {
                                            applyCenterFit(textureView, width, height, videoW, videoH)
                                        }
                                    }

                                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                        releasePlayer()
                                        return true
                                    }

                                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "تعذر تشغيل معاينة الفيديو",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Subtle top label & close button over dark scrim
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.68f), Color.Transparent)
                            )
                        )
                        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 6.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    IconButton(
                        onClick = {
                            releasePlayer()
                            onClose()
                        },
                        modifier = Modifier.testTag("video_order_close_preview_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "إغلاق المعاينة",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Bottom playback control bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF151E27))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                IconButton(
                    onClick = {
                        val mp = activePlayer
                        if (mp != null && isPrepared && !hasError) {
                            if (isPlaying) {
                                runCatching { mp.pause() }
                                isPlaying = false
                            } else {
                                if (isCompleted) {
                                    runCatching { mp.seekTo(0) }
                                    currentPosMs = 0L
                                    isCompleted = false
                                }
                                runCatching { mp.start() }
                                    .onSuccess { isPlaying = true }
                            }
                        }
                    },
                    enabled = isPrepared && !hasError,
                    modifier = Modifier.testTag("video_order_preview_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
                        tint = if (isPrepared && !hasError) Color.White else Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(22.dp)
                    )
                }

                val progress = if (durationMs > 0L) {
                    (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                LinearProgressIndicator(
                    progress = { progress },
                    color = tokens.palette.secondary,
                    trackColor = Color.White.copy(alpha = 0.22f),
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                )

                Text(
                    text = "${MediaStorageManager.formatMediaDuration(currentPosMs)} / ${MediaStorageManager.formatMediaDuration(durationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }
}

@Composable
fun ExportMediaTypeChoiceDialog(
    videoCount: Int,
    audioCount: Int,
    onChooseVideo: () -> Unit,
    onChooseAudio: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalGlassTokens.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .testTag("export_media_choice_dialog")
        ) {
            GlassCard(
                elevated = true,
                shape = RoundedCornerShape(26.dp),
                elevation = 24.dp,
                modifier = Modifier
                    .widthIn(max = com.example.ui.theme.LocalAdaptiveSpec.current.dialogMaxWidth)
                    .fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "تصدير المحتوى المحدد",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = "يحتوي التحديد على فيديو وصوت معاً. اختر ما سيُشغّل داخل ملف الفيديو:",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary
                            )
                        }
                        GlassCircleIconButton(
                            onClick = onDismiss,
                            visualSize = 38.dp,
                            modifier = Modifier.testTag("dismiss_media_choice_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "إغلاق",
                                tint = tokens.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    GlassButton(
                        onClick = onChooseVideo,
                        accentColor = Color(0xFF0277BD),
                        secondaryAccent = tokens.palette.primary,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("choose_export_video_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (videoCount == 1) "تصدير الفيديو" else "تصدير الفيديو ($videoCount)",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            maxLines = 1
                        )
                    }

                    GlassButton(
                        onClick = onChooseAudio,
                        accentColor = tokens.palette.tertiary,
                        secondaryAccent = tokens.palette.secondary,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("choose_export_audio_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Audiotrack,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (audioCount == 1) "تشغيل الصوت داخل الفيديو" else "تشغيل الصوت ($audioCount) داخل الفيديو",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onDismiss,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("cancel_media_choice_button")
                    ) {
                        Text("إلغاء", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun AudioOrderSelectionDialog(
    audios: List<BoardItemEntity>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
    onPauseBackgroundAudio: () -> Unit = {}
) {
    val tokens = LocalGlassTokens.current
    var orderedIds by remember(audios) { mutableStateOf(audios.map { it.id }) }
    var previewingAudioId by remember(audios) { mutableStateOf<String?>(null) }
    val audioById = remember(audios) { audios.associateBy { it.id } }
    val originalIndexById = remember(audios) {
        audios.withIndex().associate { (i, item) -> item.id to i }
    }
    val previewAudio = remember(previewingAudioId, audioById) {
        previewingAudioId?.let { audioById[it] }
    }
    val totalDurationMs = remember(orderedIds, audioById) {
        orderedIds.sumOf { id -> (audioById[id]?.audioDurationMs ?: 0L).coerceAtLeast(250L) }
    }

    fun clipLabel(item: BoardItemEntity, idx: Int): String {
        val cleanTitle = item.title.trim()
        return if (cleanTitle.isNotEmpty()) {
            cleanTitle
        } else if (item.itemType == BoardItemType.AUDIO) {
            "تسجيل صوتي ${idx + 1}"
        } else {
            "مقطع صوتي ${idx + 1}"
        }
    }

    val handleDismiss: () -> Unit = {
        previewingAudioId = null
        onDismiss()
    }
    val handleConfirm: () -> Unit = {
        if (orderedIds.isNotEmpty()) {
            previewingAudioId = null
            onConfirm(orderedIds)
        }
    }

    Dialog(
        onDismissRequest = handleDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .testTag("audio_order_dialog")
        ) {
            GlassCard(
                elevated = true,
                shape = RoundedCornerShape(28.dp),
                elevation = 24.dp,
                modifier = Modifier
                    .widthIn(max = com.example.ui.theme.LocalAdaptiveSpec.current.dialogMaxWidth)
                    .fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ترتيب تشغيل المقاطع الصوتية",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = "سيتم دمج المقاطع بالترتيب المحدد داخل ملف فيديو واحد",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary
                            )
                        }
                        GlassCircleIconButton(
                            onClick = handleDismiss,
                            visualSize = 38.dp,
                            modifier = Modifier.testTag("dismiss_audio_order_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "إغلاق",
                                tint = tokens.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (orderedIds.isEmpty()) {
                                "اضغط على المقاطع الصوتية بالترتيب المطلوب"
                            } else {
                                "تم اختيار ${orderedIds.size} من ${audios.size}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.palette.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { orderedIds = emptyList() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("audio_order_reset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = tokens.palette.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "إعادة الترتيب بالضغط",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.palette.secondary
                            )
                        }
                    }

                    if (previewAudio != null) {
                        val previewIdx = originalIndexById[previewAudio.id] ?: 0
                        key(previewAudio.id) {
                            DialogAudioPreviewPlayer(
                                audioPath = previewAudio.mediaPath,
                                fallbackDurationMs = previewAudio.audioDurationMs,
                                label = "معاينة: ${clipLabel(previewAudio, previewIdx)}",
                                onClose = { previewingAudioId = null }
                            )
                        }
                    }

                    val orderIndexMap = remember(orderedIds) {
                        orderedIds.withIndex().associate { (i, id) -> id to i }
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = if (previewAudio != null) 220.dp else 320.dp)
                    ) {
                        itemsIndexed(audios, key = { _, item -> item.id }) { origIdx, item ->
                            val orderIdx = orderIndexMap[item.id] ?: -1
                            val isSelected = orderIdx >= 0
                            val isRecorded = item.itemType == BoardItemType.AUDIO
                            val displayName = clipLabel(item, origIdx)

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) {
                                    tokens.palette.tertiary.copy(alpha = 0.12f)
                                } else {
                                    tokens.glassSurface.copy(alpha = 0.55f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) {
                                            tokens.palette.tertiary.copy(alpha = 0.55f)
                                        } else {
                                            tokens.glassBorderStart.copy(alpha = 0.45f)
                                        },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clip(RoundedCornerShape(16.dp))
                                    .testTag("audio_order_item_${item.id}")
                                    .clickable {
                                        orderedIds = if (isSelected) {
                                            orderedIds - item.id
                                        } else {
                                            orderedIds + item.id
                                        }
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(
                                                color = if (isSelected) tokens.palette.tertiary else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .border(
                                                width = 1.6.dp,
                                                color = if (isSelected) tokens.palette.tertiary else tokens.textSecondary.copy(alpha = 0.45f),
                                                shape = CircleShape
                                            )
                                    ) {
                                        if (isSelected) {
                                            Text(
                                                text = "${orderIdx + 1}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }

                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                (if (isRecorded) tokens.palette.primary else tokens.palette.secondary)
                                                    .copy(alpha = 0.14f)
                                            )
                                    ) {
                                        Icon(
                                            imageVector = if (isRecorded) Icons.Rounded.Mic else Icons.Rounded.Audiotrack,
                                            contentDescription = null,
                                            tint = if (isRecorded) tokens.palette.primary else tokens.palette.secondary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.textPrimary,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = MediaStorageManager.formatMediaDuration(item.audioDurationMs),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = tokens.textSecondary
                                        )
                                    }

                                    val isPreviewing = previewingAudioId == item.id
                                    IconButton(
                                        onClick = {
                                            if (isPreviewing) {
                                                previewingAudioId = null
                                            } else {
                                                onPauseBackgroundAudio()
                                                previewingAudioId = item.id
                                            }
                                        },
                                        modifier = Modifier.testTag("audio_order_preview_${item.id}")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .background(
                                                    color = if (isPreviewing) {
                                                        tokens.palette.tertiary
                                                    } else {
                                                        tokens.palette.tertiary.copy(alpha = 0.14f)
                                                    },
                                                    shape = CircleShape
                                                )
                                        ) {
                                            Icon(
                                                imageVector = if (isPreviewing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (isPreviewing) {
                                                    "إيقاف معاينة $displayName"
                                                } else {
                                                    "معاينة $displayName"
                                                },
                                                tint = if (isPreviewing) Color.White else tokens.palette.tertiary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    if (isSelected) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    if (orderIdx > 0) {
                                                        val list = orderedIds.toMutableList()
                                                        val tmp = list[orderIdx - 1]
                                                        list[orderIdx - 1] = list[orderIdx]
                                                        list[orderIdx] = tmp
                                                        orderedIds = list
                                                    }
                                                },
                                                enabled = orderIdx > 0,
                                                modifier = Modifier.testTag("audio_order_up_${item.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowUpward,
                                                    contentDescription = "تقديم في الترتيب",
                                                    tint = if (orderIdx > 0) tokens.textPrimary else tokens.textSecondary.copy(alpha = 0.3f),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    if (orderIdx < orderedIds.lastIndex) {
                                                        val list = orderedIds.toMutableList()
                                                        val tmp = list[orderIdx + 1]
                                                        list[orderIdx + 1] = list[orderIdx]
                                                        list[orderIdx] = tmp
                                                        orderedIds = list
                                                    }
                                                },
                                                enabled = orderIdx < orderedIds.lastIndex,
                                                modifier = Modifier.testTag("audio_order_down_${item.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowDownward,
                                                    contentDescription = "تأخير في الترتيب",
                                                    tint = if (orderIdx < orderedIds.lastIndex) tokens.textPrimary else tokens.textSecondary.copy(alpha = 0.3f),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "المدة الإجمالية",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.textSecondary
                            )
                            Text(
                                text = MediaStorageManager.formatMediaDuration(totalDurationMs),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = handleDismiss,
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("إلغاء", maxLines = 1)
                            }
                            GlassButton(
                                onClick = handleConfirm,
                                enabled = orderedIds.isNotEmpty(),
                                accentColor = tokens.palette.tertiary,
                                secondaryAccent = tokens.palette.secondary,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("confirm_audio_order_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "بدء التصدير",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogAudioPreviewPlayer(
    audioPath: String?,
    fallbackDurationMs: Long,
    label: String,
    onClose: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    val audioFile = remember(audioPath) { audioPath?.takeIf { it.isNotBlank() }?.let(::File) }
    val fileExists = remember(audioFile) { audioFile != null && audioFile.exists() && audioFile.length() > 0L }

    val isReleased = remember(audioPath) { AtomicBoolean(false) }
    var activePlayer by remember(audioPath) { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember(audioPath) { mutableStateOf(false) }
    var isPlaying by remember(audioPath) { mutableStateOf(false) }
    var isCompleted by remember(audioPath) { mutableStateOf(false) }
    var hasError by remember(audioPath) { mutableStateOf(!fileExists) }
    var currentPosMs by remember(audioPath) { mutableLongStateOf(0L) }
    var durationMs by remember(audioPath) { mutableLongStateOf(fallbackDurationMs.coerceAtLeast(0L)) }

    fun releasePlayer() {
        if (isReleased.compareAndSet(false, true)) {
            val mp = activePlayer
            activePlayer = null
            isPrepared = false
            isPlaying = false
            runCatching { mp?.stop() }
            runCatching { mp?.release() }
        }
    }

    LaunchedEffect(audioPath) {
        if (!fileExists || audioFile == null) {
            hasError = true
            return@LaunchedEffect
        }
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(audioFile.absolutePath)
                isLooping = false
                setOnPreparedListener { player ->
                    if (isReleased.get()) return@setOnPreparedListener
                    isPrepared = true
                    val d = runCatching { player.duration.toLong() }.getOrDefault(0L)
                    if (d > 0L) durationMs = d
                    runCatching { player.start() }
                        .onSuccess {
                            isCompleted = false
                            isPlaying = true
                        }
                        .onFailure {
                            hasError = true
                            releasePlayer()
                        }
                }
                setOnCompletionListener {
                    if (isReleased.get()) return@setOnCompletionListener
                    isPlaying = false
                    isCompleted = true
                    currentPosMs = durationMs
                }
                setOnErrorListener { _, _, _ ->
                    if (!isReleased.get()) {
                        hasError = true
                        releasePlayer()
                    }
                    true
                }
                prepareAsync()
            }
            if (isReleased.get()) {
                runCatching { mp.release() }
            } else {
                activePlayer = mp
            }
        }.onFailure {
            hasError = true
            releasePlayer()
        }
    }

    LaunchedEffect(activePlayer, isPrepared, isPlaying) {
        val mp = activePlayer ?: return@LaunchedEffect
        if (!isPrepared || !isPlaying) return@LaunchedEffect
        while (isActive && !isReleased.get()) {
            val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(currentPosMs)
            currentPosMs = pos.coerceAtLeast(0L)
            delay(150L)
        }
    }

    DisposableEffect(audioPath) {
        onDispose { releasePlayer() }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tokens.palette.tertiary.copy(alpha = 0.12f),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = tokens.palette.tertiary.copy(alpha = 0.42f),
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("audio_order_preview_panel")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = tokens.palette.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        releasePlayer()
                        onClose()
                    },
                    modifier = Modifier.testTag("audio_order_close_preview_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "إغلاق المعاينة",
                        tint = tokens.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (hasError) {
                Text(
                    text = "تعذر تشغيل معاينة المقطع الصوتي",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(
                        onClick = {
                            val mp = activePlayer
                            if (mp != null && isPrepared) {
                                if (isPlaying) {
                                    runCatching { mp.pause() }
                                    isPlaying = false
                                } else {
                                    if (isCompleted) {
                                        runCatching { mp.seekTo(0) }
                                        currentPosMs = 0L
                                        isCompleted = false
                                    }
                                    runCatching { mp.start() }
                                        .onSuccess { isPlaying = true }
                                }
                            }
                        },
                        enabled = isPrepared,
                        modifier = Modifier.testTag("audio_order_preview_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
                            tint = tokens.palette.tertiary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    val progress = if (durationMs > 0L) {
                        (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        color = tokens.palette.tertiary,
                        trackColor = tokens.palette.tertiary.copy(alpha = 0.2f),
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape)
                    )

                    Text(
                        text = "${MediaStorageManager.formatMediaDuration(currentPosMs)} / ${MediaStorageManager.formatMediaDuration(durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}


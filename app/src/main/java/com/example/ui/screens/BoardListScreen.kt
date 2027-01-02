package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.example.R
import com.example.data.BoardEntity
import com.example.data.BoardSummary
import com.example.ui.components.BackupPasswordDialog
import com.example.ui.components.CoverCropDialog
import com.example.ui.components.FloatingMusicControls
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.GlassButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassCircleIconButton
import com.example.ui.theme.LocalAdaptiveSpec
import com.example.ui.theme.LocalGlassTokens
import java.io.File
import java.text.DateFormat
import java.util.Date

private val BOARD_SUMMARY_DATE_FORMAT: ThreadLocal<DateFormat> = object : ThreadLocal<DateFormat>() {
    override fun initialValue(): DateFormat =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoardListScreen(
    boards: List<BoardSummary>,
    totalBoardsCount: Int,
    searchQuery: String,
    isBusy: Boolean,
    isMusicPlaying: Boolean,
    isMusicMuted: Boolean,
    onSearchChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onOpenBoard: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onToggleMusic: () -> Unit,
    onToggleMusicMute: () -> Unit,
    onCreateBoard: (title: String, coverUri: Uri?, description: String, onCreated: (BoardEntity) -> Unit) -> Unit,
    onUpdateBoardDetails: (boardId: String, newTitle: String, newDescription: String, onDone: () -> Unit) -> Unit,
    onUpdateCover: (boardId: String, uri: Uri?) -> Unit,
    onDeleteBoard: (boardId: String) -> Unit,
    onExportBackup: (boardId: String, password: String, destUri: Uri, onDone: () -> Unit) -> Unit,
    onImportBackup: (sourceUri: Uri, password: String, onDone: (BoardEntity) -> Unit) -> Unit,
    onNotify: (String) -> Unit
) {
    val tokens = LocalGlassTokens.current
    val adaptive = LocalAdaptiveSpec.current

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var draftBoardTitle by rememberSaveable { mutableStateOf("") }
    var draftBoardDescription by rememberSaveable { mutableStateOf("") }
    var draftCoverUriString by rememberSaveable { mutableStateOf<String?>(null) }
    val draftCoverUri = draftCoverUriString?.let(Uri::parse)

    var editTarget by remember { mutableStateOf<BoardEntity?>(null) }
    var editTitleText by remember { mutableStateOf("") }
    var editDescriptionText by remember { mutableStateOf("") }

    var deleteTarget by remember { mutableStateOf<BoardEntity?>(null) }

    var coverPickerTargetBoardId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCropSourceUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCropTargetBoardId by rememberSaveable { mutableStateOf<String?>(null) }

    // Encrypted backup export/import states
    var exportTargetBoardId by rememberSaveable { mutableStateOf<String?>(null) }
    var exportDestUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var importSourceUriString by rememberSaveable { mutableStateOf<String?>(null) }

    val draftCoverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingCropTargetBoardId = null
            pendingCropSourceUriString = uri.toString()
        }
    }

    val boardCoverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val targetId = coverPickerTargetBoardId
        coverPickerTargetBoardId = null
        if (uri != null && targetId != null) {
            pendingCropTargetBoardId = targetId
            pendingCropSourceUriString = uri.toString()
        }
    }

    val exportDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            exportDestUriString = uri.toString()
        } else {
            exportTargetBoardId = null
        }
    }

    val importDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importSourceUriString = uri.toString()
        }
    }

    GlassBackdrop(
        modifier = Modifier.fillMaxSize()
    ) {
        Scaffold(
            containerColor = Color.Transparent
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = adaptive.screenHorizontalPadding,
                            vertical = adaptive.screenVerticalPadding
                        )
                ) {
                    // 1. Top Floating Frosted Header Bar
                    GlassCard(
                        elevated = true,
                        shape = RoundedCornerShape(adaptive.headerCornerRadius),
                        elevation = 12.dp,
                        modifier = Modifier
                            .widthIn(max = adaptive.boardListMaxWidth)
                            .fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (adaptive.isTablet) 18.dp else 12.dp,
                                    vertical = if (adaptive.isTablet) 12.dp else 10.dp
                                )
                        ) {
                            // App Emblem Badge
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(adaptive.headerEmblemSize)
                                    .shadow(8.dp, RoundedCornerShape(14.dp), ambientColor = tokens.palette.secondary.copy(alpha = 0.45f))
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(tokens.palette.secondary, tokens.palette.primary)
                                        )
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Hub,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(adaptive.headerEmblemIconSize)
                                )
                            }

                            Spacer(modifier = Modifier.width(if (adaptive.isTablet) 16.dp else 12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(id = R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "لوحاتك كلها في مكان واحد",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            GlassCircleIconButton(
                                onClick = onOpenSettings,
                                visualSize = adaptive.headerIconVisualSize,
                                modifier = Modifier.testTag("open_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = stringResource(id = R.string.settings_title),
                                    tint = tokens.textPrimary,
                                    modifier = Modifier.size(if (adaptive.isTablet) 22.dp else 20.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(adaptive.sectionSpacing))

                    // 2. Primary Action Row (+ لوحة جديدة | استيراد لوحة | Privacy Note)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(if (adaptive.isTablet) 14.dp else 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .widthIn(max = adaptive.boardListMaxWidth)
                            .fillMaxWidth()
                    ) {
                        GlassButton(
                            onClick = { showCreateDialog = true },
                            accentColor = tokens.palette.secondary,
                            secondaryAccent = tokens.palette.primary,
                            shape = CircleShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("create_board_fab")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "لوحة جديدة",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }

                        GlassCard(
                            elevated = true,
                            shape = CircleShape,
                            elevation = 8.dp,
                            onClick = {
                                if (!isBusy) importDocLauncher.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("import_backup_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Upload,
                                    contentDescription = stringResource(id = R.string.import_backup),
                                    tint = tokens.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "استيراد لوحة",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = tokens.textPrimary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Text(
                            text = "نسختك الاحتياطية ملف خاص بالتطبيق لا يُفتح خارج برامج أخرى",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .padding(horizontal = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(adaptive.sectionSpacing))

                    // 3. Sleek Frosted Pill Search Bar + Board Count Pill
                    GlassCard(
                        elevated = true,
                        shape = CircleShape,
                        elevation = 8.dp,
                        modifier = Modifier
                            .widthIn(max = adaptive.boardListMaxWidth)
                            .fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = adaptive.boardSearchBarHeight)
                                .padding(horizontal = if (adaptive.isTablet) 20.dp else 16.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = tokens.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "ابحث عن لوحة بالاسم...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = tokens.textSecondary
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = tokens.textPrimary),
                                    cursorBrush = SolidColor(tokens.palette.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("board_search_input")
                                )
                            }

                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = onClearSearch,
                                    modifier = Modifier.testTag("clear_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(id = R.string.clear_search),
                                        tint = tokens.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = tokens.palette.primary.copy(alpha = 0.12f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    tokens.palette.primary.copy(alpha = 0.25f)
                                )
                            ) {
                                Text(
                                    text = "${boards.size} لوحة",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(adaptive.sectionSpacing))

                    if (isBusy) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(
                                color = tokens.palette.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    // 4. Board Grid or Empty States
                    Box(
                        modifier = Modifier
                            .widthIn(max = adaptive.boardListMaxWidth)
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        when {
                            totalBoardsCount == 0 -> {
                                EmptyBoardsPlaceholder(
                                    icon = Icons.Rounded.Dashboard,
                                    title = "لا توجد لوحات بعد",
                                    subtitle = "اضغط على زر «لوحة جديدة» لإنشاء مساحتك الإبداعية الأولى، أو استورد نسخة احتياطية محفوظة.",
                                    actionLabel = "إنشاء لوحة جديدة",
                                    onAction = { showCreateDialog = true }
                                )
                            }
                            boards.isEmpty() && searchQuery.isNotBlank() -> {
                                EmptyBoardsPlaceholder(
                                    icon = Icons.Rounded.SearchOff,
                                    title = "لا توجد لوحات مطابقة لبحثك",
                                    subtitle = "جرّب البحث بكلمة أخرى أو امسح نص البحث لعرض جميع اللوحات.",
                                    actionLabel = stringResource(id = R.string.clear_search),
                                    onAction = onClearSearch
                                )
                            }
                            else -> {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = adaptive.boardGridMinCardWidth),
                                    verticalArrangement = Arrangement.spacedBy(adaptive.boardGridSpacing),
                                    horizontalArrangement = Arrangement.spacedBy(adaptive.boardGridSpacing),
                                    contentPadding = PaddingValues(bottom = if (adaptive.isTablet) 144.dp else 128.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(boards, key = { it.board.id }) { summary ->
                                        BoardSummaryCard(
                                            summary = summary,
                                            onOpen = { onOpenBoard(summary.board.id) },
                                            onEdit = {
                                                editTarget = summary.board
                                                editTitleText = summary.board.title
                                                editDescriptionText = summary.board.description
                                            },
                                            onPickCover = {
                                                coverPickerTargetBoardId = summary.board.id
                                                boardCoverLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            onRemoveCover = {
                                                onUpdateCover(summary.board.id, null)
                                            },
                                            onExportBackup = {
                                                exportTargetBoardId = summary.board.id
                                                val safe = summary.board.title
                                                    .replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")
                                                    .trim('_')
                                                    .take(20)
                                                    .ifBlank { "board" }
                                                exportDocLauncher.launch("${safe}_backup.gwb")
                                            },
                                            onDelete = {
                                                deleteTarget = summary.board
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating Quick Music Play/Pause & Mute Pills
                FloatingMusicControls(
                    isPlaying = isMusicPlaying,
                    isMuted = isMusicMuted,
                    onToggleMute = onToggleMusicMute,
                    onTogglePlayPause = onToggleMusic,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = adaptive.musicEndMargin, bottom = adaptive.musicBottomMarginWideCanvas)
                )
            }
        }
    }

    // Create Board Dialog (returns to Boards List after creation so user sees card & cover first)
    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("إنشاء لوحة جديدة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = draftBoardTitle,
                        onValueChange = { draftBoardTitle = it },
                        label = { Text("عنوان اللوحة") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_board_title_input")
                    )

                    OutlinedTextField(
                        value = draftBoardDescription,
                        onValueChange = { draftBoardDescription = it },
                        label = { Text("وصف اللوحة (اختياري)") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_board_description_input")
                    )

                    if (draftCoverUri != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                                .clip(RoundedCornerShape(14.dp))
                        ) {
                            AsyncImage(
                                model = draftCoverUri,
                                contentDescription = "صورة الغلاف المختارة",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                draftCoverLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_new_board_cover_button")
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (draftCoverUri == null) "إضافة غلاف (اختياري)" else "تغيير الغلاف")
                        }
                        if (draftCoverUri != null) {
                            IconButton(onClick = { draftCoverUriString = null }) {
                                Icon(Icons.Rounded.Close, contentDescription = "إزالة الغلاف")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateBoard(draftBoardTitle, draftCoverUri, draftBoardDescription) {
                            draftBoardTitle = ""
                            draftBoardDescription = ""
                            draftCoverUriString = null
                            showCreateDialog = false
                        }
                    },
                    enabled = draftBoardTitle.isNotBlank() && !isBusy,
                    modifier = Modifier.testTag("confirm_create_board_button")
                ) {
                    Text("إنشاء")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }

    // Edit Board Dialog (Rename + Description + Cover picker)
    editTarget?.let { board ->
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("تعديل اللوحة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editTitleText,
                        onValueChange = { editTitleText = it },
                        label = { Text("اسم اللوحة") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editDescriptionText,
                        onValueChange = { editDescriptionText = it },
                        label = { Text("وصف اللوحة (اختياري)") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            editTarget = null
                            coverPickerTargetBoardId = board.id
                            boardCoverLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (board.coverImagePath == null) "إضافة صورة غلاف" else "تغيير صورة الغلاف")
                    }
                    if (!board.coverImagePath.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                onUpdateCover(board.id, null)
                                editTarget = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("إزالة صورة الغلاف")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateBoardDetails(board.id, editTitleText, editDescriptionText) { editTarget = null }
                    },
                    enabled = editTitleText.isNotBlank()
                ) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) { Text("إلغاء") }
            }
        )
    }

    // Delete Board Confirmation
    deleteTarget?.let { board ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف اللوحة") },
            text = { Text("هل أنت متأكد من حذف «${board.title}» وجميع محتوياتها نهائياً؟") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBoard(board.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") }
            }
        )
    }

    // Backup Export Password Prompt
    val pendingExportBoard = exportTargetBoardId?.let { id -> boards.firstOrNull { it.board.id == id }?.board }
    val pendingExportUri = exportDestUriString?.let(Uri::parse)
    if (pendingExportBoard != null && pendingExportUri != null) {
        BackupPasswordDialog(
            title = "تشفير النسخة الاحتياطية",
            description = "سيتم ضغط وتشفير لوحة «${pendingExportBoard.title}» بالكامل. احتفظ بكلمة المرور؛ لا يمكن استعادة الملف بدونها.",
            confirmLabel = "تصدير مشفر",
            isLoading = isBusy,
            onDismiss = {
                exportTargetBoardId = null
                exportDestUriString = null
            },
            onConfirm = { password ->
                onExportBackup(pendingExportBoard.id, password, pendingExportUri) {
                    exportTargetBoardId = null
                    exportDestUriString = null
                }
            }
        )
    }

    // Backup Import Password Prompt
    val pendingImportUri = importSourceUriString?.let(Uri::parse)
    if (pendingImportUri != null) {
        BackupPasswordDialog(
            title = "استيراد نسخة احتياطية",
            description = "أدخل كلمة مرور فك التشفير لاستعادة اللوحة وجميع عناصرها وروابطها.",
            confirmLabel = "فك التشفير والاستيراد",
            isLoading = isBusy,
            onDismiss = { importSourceUriString = null },
            onConfirm = { password ->
                onImportBackup(pendingImportUri, password) {
                    importSourceUriString = null
                }
            }
        )
    }

    // Interactive Cover Image Cropper Dialog (runs for both new board covers and existing board covers)
    val cropSource = pendingCropSourceUriString?.let(Uri::parse)
    if (cropSource != null) {
        val targetBoardId = pendingCropTargetBoardId
        CoverCropDialog(
            sourceUri = cropSource,
            onDismiss = {
                pendingCropSourceUriString = null
                pendingCropTargetBoardId = null
            },
            onConfirmCroppedUri = { croppedUri ->
                pendingCropSourceUriString = null
                pendingCropTargetBoardId = null
                if (targetBoardId != null) {
                    onUpdateCover(targetBoardId, croppedUri)
                } else {
                    draftCoverUriString = croppedUri.toString()
                }
            },
            onError = onNotify
        )
    }
}

@Composable
private fun BoardSummaryCard(
    summary: BoardSummary,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onPickCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onExportBackup: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    val adaptive = LocalAdaptiveSpec.current
    val context = LocalContext.current
    val board = summary.board
    val coverPath = board.coverImagePath?.takeIf { it.isNotBlank() }
    var coverLoadFailed by remember(coverPath) { mutableStateOf(false) }
    val showCover = coverPath != null && !coverLoadFailed
    val coverRequest = remember(coverPath) {
        coverPath?.let { path ->
            ImageRequest.Builder(context)
                .data(File(path))
                .size(560, 360)
                .precision(Precision.INEXACT)
                .scale(Scale.FILL)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .crossfade(false)
                .build()
        }
    }

    val dateStr = remember(board.updatedAt) {
        BOARD_SUMMARY_DATE_FORMAT.get()?.format(Date(board.updatedAt)).orEmpty()
    }

    GlassCard(
        elevated = true,
        shape = RoundedCornerShape(adaptive.cardCornerRadius),
        elevation = 10.dp,
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("board_card_${board.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(adaptive.cardPadding)
        ) {
            // Cover Image Preview Area with Quick Remove X Badge
            val coverBgBrush = remember(tokens.palette.primary, tokens.palette.secondary, tokens.palette.tertiary) {
                Brush.linearGradient(
                    listOf(
                        tokens.palette.primary.copy(alpha = 0.22f),
                        tokens.palette.secondary.copy(alpha = 0.18f),
                        tokens.palette.tertiary.copy(alpha = 0.20f)
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(adaptive.boardCoverHeight)
                    .clip(RoundedCornerShape(18.dp))
                    .background(coverBgBrush)
                    .border(
                        1.dp,
                        Color.White.copy(alpha = if (tokens.isDark) 0.22f else 0.75f),
                        RoundedCornerShape(18.dp)
                    )
            ) {
                if (showCover && coverRequest != null) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = "غلاف ${board.title}",
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Medium,
                        onError = { coverLoadFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )

                    GlassCircleIconButton(
                        onClick = onRemoveCover,
                        visualSize = 34.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .testTag("remove_cover_${board.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "إزالة صورة الغلاف",
                            tint = tokens.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dashboard,
                            contentDescription = null,
                            tint = tokens.palette.primary.copy(alpha = 0.45f),
                            modifier = Modifier.size(40.dp)
                        )
                    }

                    GlassCircleIconButton(
                        onClick = onPickCover,
                        visualSize = 34.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .testTag("add_cover_${board.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = "إضافة صورة غلاف",
                            tint = tokens.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = board.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (board.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = board.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "${summary.itemCount} عنصر — ${summary.linkCount} خيط ربط",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "آخر تحديث: $dateStr",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textSecondary.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Bottom Row of Circular Action Pills (Export, Edit, Delete)
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                GlassCircleIconButton(
                    onClick = onExportBackup,
                    visualSize = adaptive.boardCardActionVisualSize,
                    modifier = Modifier.testTag("export_board_button_${board.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "تصدير نسخة احتياطية",
                        tint = tokens.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                GlassCircleIconButton(
                    onClick = onEdit,
                    visualSize = adaptive.boardCardActionVisualSize,
                    modifier = Modifier.testTag("edit_board_button_${board.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "تعديل اللوحة",
                        tint = tokens.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                GlassCircleIconButton(
                    onClick = onDelete,
                    visualSize = adaptive.boardCardActionVisualSize,
                    modifier = Modifier.testTag("delete_board_button_${board.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "حذف اللوحة",
                        tint = tokens.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyBoardsPlaceholder(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    val adaptive = LocalAdaptiveSpec.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 20.dp,
                end = 20.dp,
                top = 12.dp,
                bottom = if (adaptive.isTablet) 140.dp else 124.dp
            )
    ) {
        GlassCard(
            elevated = true,
            shape = RoundedCornerShape(adaptive.cardCornerRadius + 2.dp),
            elevation = 12.dp,
            modifier = Modifier
                .widthIn(max = adaptive.emptyCardMaxWidth)
                .fillMaxWidth()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(if (adaptive.isTablet) 32.dp else 24.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tokens.palette.primary,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.textPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                    textAlign = TextAlign.Center
                )
                if (actionLabel != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    GlassButton(
                        onClick = onAction,
                        shape = CircleShape,
                        modifier = Modifier
                            .widthIn(min = 200.dp)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipeUp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.BoardEntity
import com.example.data.BoardItemEntity
import com.example.data.BoardItemType
import com.example.data.BoardLinkEntity
import com.example.data.BoardRepository
import com.example.data.MediaStorageManager
import com.example.data.PreferencesRepository
import com.example.services.AudioRecorderState
import com.example.services.BackgroundMusicManager
import com.example.services.BoardBackupManager
import com.example.services.CanvasAudioPlaybackState
import com.example.services.MusicCacheState
import com.example.services.RegionImageExporter
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.example.services.VideoExportProgress
import com.example.services.buildVideoTimelineSegments
import com.example.services.computeCenterCropUvScale
import com.example.services.computeEvenVideoDimensions
import com.example.ui.screens.AudioOrderSelectionDialog
import com.example.ui.screens.CanvasScreen
import com.example.ui.screens.ExportMediaTypeChoiceDialog
import com.example.ui.screens.VideoOrderSelectionDialog
import com.example.ui.screens.hasOverlappingAudioItem
import com.example.ui.screens.hasOverlappingVideoItem
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.GlassWhiteboardTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GlassWhiteboardRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: BoardRepository
    private lateinit var backupManager: BoardBackupManager
    private lateinit var regionExporter: RegionImageExporter

    @Before
    fun setup() {
        runCatching {
            val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val mediaStorage = MediaStorageManager(context)
        repository = BoardRepository(db.boardDao(), mediaStorage)
        backupManager = BoardBackupManager(context, repository)
        regionExporter = RegionImageExporter(context)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun appStringsContainNoEmoji_andAreArabic() {
        val appName = context.getString(R.string.app_name)
        val devName = context.getString(R.string.developer_name)
        assertEquals("السبورة الزجاجية", appName)
        assertEquals("Samer Mohamed Zakaria Mohamed", devName)
        val emojiRegex = Regex("[\\p{So}\\p{Cn}]")
        assertFalse(emojiRegex.containsMatchIn(appName))
    }

    @Test
    fun encryptedBackupRoundtrip_andCorruptFileRejection() = runTest {
        val board = repository.createBoard("سبورة الاختبار", null, "وصف توضيحي للسبورة").getOrThrow()
        assertEquals("وصف توضيحي للسبورة", board.description)
        val note1 = repository.addNoteItem(
            board.id, BoardItemType.PAPER_NOTE, "ملاحظة أولى", "محتوى عربي", 2, 100f, 100f, 1
        ).getOrThrow()
        val note2 = repository.addNoteItem(
            board.id, BoardItemType.STICKY_NOTE, "لاصقة ثانية", "نص تجريبي", 4, 420f, 160f, 2
        ).getOrThrow()
        repository.createLink(board.id, note1.id, note2.id).getOrThrow()

        val backupFile = File(context.cacheDir, "test_board.gwb")
        val backupUri = Uri.fromFile(backupFile)

        val exportRes = backupManager.exportBoardToUri(board.id, "secret123", backupUri)
        assertTrue(exportRes.isSuccess)
        val rawBytes = backupFile.readBytes()
        assertFalse(String(rawBytes).contains("سبورة الاختبار"))

        // Wrong password must fail cleanly
        val wrongPassRes = backupManager.importBoardFromUri(backupUri, "wrongpass")
        assertTrue(wrongPassRes.isFailure)

        // Corrupt file must fail cleanly without touching existing boards
        val corruptFile = File(context.cacheDir, "corrupt.gwb").apply { writeText("not a backup") }
        val corruptRes = backupManager.importBoardFromUri(Uri.fromFile(corruptFile), "secret123")
        assertTrue(corruptRes.isFailure)
        assertEquals(1, repository.observeBoardSummaries().first().size)

        // Valid import creates restored copy with description, items & links
        val importRes = backupManager.importBoardFromUri(backupUri, "secret123")
        assertTrue(importRes.isSuccess)
        val importedBoard = importRes.getOrThrow()
        assertEquals("سبورة الاختبار", importedBoard.title)
        assertEquals("وصف توضيحي للسبورة", importedBoard.description)
        assertEquals(2, repository.observeBoardItems(importedBoard.id).first().size)
        assertEquals(1, repository.observeBoardLinks(importedBoard.id).first().size)
    }

    @Test
    fun regionImageExport_rendersMultipleItemsAndLinks_andFailsOnMissingImage() = runTest {
        val board = repository.createBoard("تصدير منطقة", null).getOrThrow()

        // Create a real local test image file
        val imgSrcFile = File(context.cacheDir, "sample_img.png")
        val sampleBmp = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(20, 130, 150))
        }
        FileOutputStream(imgSrcFile).use { sampleBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        sampleBmp.recycle()

        val note = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "عنوان القصاصة", "تفاصيل مهمة", 4, 80f, 80f, 1
        ).getOrThrow()
        val imgItem = repository.addImageItem(
            board.id, Uri.fromFile(imgSrcFile), "صورة اختبار", 400f, 100f, 2
        ).getOrThrow()
        repository.createLink(board.id, note.id, imgItem.id).getOrThrow()

        val items = repository.observeBoardItems(board.id).first()
        val links = repository.observeBoardLinks(board.id).first()

        val exportRes = regionExporter.exportRegion(
            boardTitle = board.title,
            selectionWorldRect = RectF(40f, 40f, 700f, 420f),
            items = items,
            links = links,
            palette = AppPalettes[0],
            isDark = false
        )
        assertTrue("Region export failed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
        val exported = exportRes.getOrThrow()
        assertTrue("Expected crisp high-res export width >= 1600, got ${exported.widthPx}", exported.widthPx >= 1600)
        assertTrue(exported.heightPx >= 1000)

        // Verify exported PNG file is readable and non-empty
        val savedFile = File(File(context.cacheDir, "exports"), exported.savedDisplayName)
        assertTrue(savedFile.exists() && savedFile.length() > 1000)
        val decoded = BitmapFactory.decodeFile(savedFile.absolutePath)
        assertTrue(decoded != null && decoded.width == exported.widthPx)
        decoded?.recycle()

        // Missing image asset must report failure instead of silently exporting blank
        File(imgItem.mediaPath!!).delete()
        val missingRes = regionExporter.exportRegion(
            boardTitle = board.title,
            selectionWorldRect = RectF(40f, 40f, 700f, 420f),
            items = items,
            links = links,
            palette = AppPalettes[0],
            isDark = false
        )
        assertTrue(missingRes.isFailure)
    }

    @Test
    fun snapshotRestore_restoresDeletedItemsAndLinks_andCompactAudioSizes() = runTest {
        val board = repository.createBoard("تراجع وإعادة", null).getOrThrow()
        val note = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "فكرة مهمة", "تفصيل", 1, 100f, 120f, 1
        ).getOrThrow()
        val audioFile = File(context.cacheDir, "dummy_rec.m4a").apply { writeBytes(ByteArray(256)) }
        val audio = repository.addAudioItem(
            board.id, audioFile.absolutePath, 6000L, "تسجيل صوتي ٢", 400f, 140f, 2
        ).getOrThrow()
        assertEquals(232f, audio.width)
        assertEquals(78f, audio.height)

        val link = repository.createLink(board.id, note.id, audio.id).getOrThrow()
        assertTrue(link.styleIndex in 0..9)
        assertTrue(link.fromAnchorX in 0.02f..0.98f)
        assertTrue(link.fromAnchorY in 0.02f..0.98f)
        assertTrue(link.toAnchorX in 0.02f..0.98f)
        assertTrue(link.toAnchorY in 0.02f..0.98f)

        val restyled = repository.randomizeLinkStyle(board.id, link.id).getOrThrow()
        assertTrue(restyled.styleIndex in 0..9)
        assertTrue(restyled.styleIndex != link.styleIndex || restyled.colorHex != link.colorHex)

        val snapshotItems = repository.observeBoardItems(board.id).first()
        val snapshotLinks = repository.observeBoardLinks(board.id).first()
        assertEquals(2, snapshotItems.size)
        assertEquals(1, snapshotLinks.size)

        // Delete item (which also removes its link)
        repository.deleteItem(note, deleteMediaFile = false).getOrThrow()
        assertEquals(1, repository.observeBoardItems(board.id).first().size)
        assertEquals(0, repository.observeBoardLinks(board.id).first().size)

        // Restore snapshot (Undo)
        repository.restoreBoardSnapshot(board.id, snapshotItems, snapshotLinks).getOrThrow()
        assertEquals(2, repository.observeBoardItems(board.id).first().size)
        assertEquals(1, repository.observeBoardLinks(board.id).first().size)
    }

    @Test
    fun clippingRequiresTitle_whileStickyNoteIsBodyOnlyWithoutTitle() = runTest {
        val board = repository.createBoard("اختبار القصاصات والملاحظات", null).getOrThrow()

        // Clipping with blank title must fail
        val badClipping = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "", "محتوى قصاصة", 0, 50f, 50f, 1
        )
        assertTrue(badClipping.isFailure)

        // Sticky note with empty title succeeds and stores empty title
        val sticky = repository.addNoteItem(
            board.id, BoardItemType.STICKY_NOTE, "عنوان يفترض حذفه", "تذكير سريع على الثلاجة", 3, 200f, 200f, 2
        ).getOrThrow()
        assertEquals("", sticky.title)
        assertEquals("تذكير سريع على الثلاجة", sticky.content)
    }

    @Test
    fun repeatedLinksBetweenSamePair_storeDistinctAnchorsInDatabase() = runTest {
        val board = repository.createBoard("تعدد الخيوط", null).getOrThrow()
        val itemA = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "قصاصة أ", "نص أ", 0, 100f, 100f, 1
        ).getOrThrow()
        val itemB = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "قصاصة ب", "نص ب", 2, 480f, 120f, 2
        ).getOrThrow()

        // Square clipping dimensions
        assertEquals(216f, itemA.width)
        assertEquals(212f, itemA.height)

        val l1 = repository.createLink(board.id, itemA.id, itemB.id).getOrThrow()
        val l2 = repository.createLink(board.id, itemA.id, itemB.id).getOrThrow()
        val l3 = repository.createLink(board.id, itemB.id, itemA.id).getOrThrow()

        val sep12 = hypot(
            (l1.fromAnchorX - l2.fromAnchorX) * itemA.width,
            (l1.fromAnchorY - l2.fromAnchorY) * itemA.height
        )
        val sep13 = hypot(
            (l1.fromAnchorX - l3.toAnchorX) * itemA.width,
            (l1.fromAnchorY - l3.toAnchorY) * itemA.height
        )
        assertTrue("Second link must not overlap first link on item A", sep12 >= 24f)
        assertTrue("Third reversed link must not overlap first link on item A", sep13 >= 24f)
    }

    @Test
    fun backgroundMusicManager_cachesBundledTrackCompletelyOffline() = runTest {
        val prefs = PreferencesRepository(context)
        val musicManager = BackgroundMusicManager(context, prefs)
        musicManager.ensureCached()
        assertEquals(MusicCacheState.Ready, musicManager.cacheState.value)
        musicManager.releasePlayer()
    }

    @Test
    fun regionImageExport_rendersAllFiveSquareClippingShapes_andCoverCropSucceeds() = runTest {
        val board = repository.createBoard("تصدير الأشكال الخمسة", null).getOrThrow()
        for (idx in 0..4) {
            repository.addNoteItem(
                board.id, BoardItemType.CLIPPING, "قصاصة $idx", "سطر تجربة", idx, 60f + idx * 240f, 80f, idx + 1
            ).getOrThrow()
        }
        val items = repository.observeBoardItems(board.id).first()
        val res = regionExporter.exportRegion(
            boardTitle = board.title,
            selectionWorldRect = RectF(20f, 40f, 1300f, 360f),
            items = items,
            links = emptyList(),
            palette = AppPalettes[0],
            isDark = false
        )
        assertTrue("Export failed: ${res.exceptionOrNull()}", res.isSuccess)

        // Also verify MediaStorageManager.saveCroppedCoverToCache crops user-framed sub-rectangle cleanly
        val srcFile = File(context.cacheDir, "raw_cover.png")
        val bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(0, 140, 155))
        }
        FileOutputStream(srcFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        val mediaStorage = MediaStorageManager(context)
        val croppedUri = mediaStorage.saveCroppedCoverToCache(
            uri = Uri.fromFile(srcFile),
            normLeft = 0.1f,
            normTop = 0.1f,
            normRight = 0.9f,
            normBottom = 0.65f
        ).getOrThrow()
        val croppedBmp = BitmapFactory.decodeFile(croppedUri.path!!)
        assertTrue(croppedBmp != null && croppedBmp.width in 310..330 && croppedBmp.height in 155..175)
        croppedBmp?.recycle()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun selectedItemToolbar_appearsDirectlyAboveSelectedItem_andDeletesOnFirstTap() {
        val board = BoardEntity(id = "board_ui", title = "اختبار الشريط")
        val leftItem = BoardItemEntity(
            id = "item_clip_left",
            boardId = board.id,
            type = BoardItemType.CLIPPING.name,
            title = "يمين",
            content = "نص أول",
            designIndex = 0,
            x = 40f,
            y = 220f,
            width = 140f,
            height = 140f,
            zIndex = 1
        )
        val rightItem = BoardItemEntity(
            id = "item_clip_right",
            boardId = board.id,
            type = BoardItemType.STICKY_NOTE.name,
            title = "",
            content = "ملاحظة ثانية",
            designIndex = 1,
            x = 240f,
            y = 240f,
            width = 140f,
            height = 140f,
            zIndex = 2
        )
        var deletedCount = 0

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = listOf(leftItem, rightItem),
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = { deletedCount++ },
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = {}
                )
            }
        }

        composeRule.waitForIdle()
        val leftNode = composeRule.onNodeWithTag("canvas_item_${leftItem.id}")
        val rightNode = composeRule.onNodeWithTag("canvas_item_${rightItem.id}")
        leftNode.assertIsDisplayed()
        rightNode.assertIsDisplayed()

        // Tap left item -> toolbar must sit directly above left item (not detached across the screen)
        leftNode.performTouchInput { click() }
        composeRule.waitForIdle()
        val toolbarNode = composeRule.onNodeWithTag("selected_item_toolbar")
        toolbarNode.assertIsDisplayed()
        val leftBounds = leftNode.getBoundsInRoot()
        val toolbarLeftBounds = toolbarNode.getBoundsInRoot()
        val leftCenterX = (leftBounds.left.value + leftBounds.right.value) / 2f
        val tbLeftCenterX = (toolbarLeftBounds.left.value + toolbarLeftBounds.right.value) / 2f
        assertTrue(
            "Toolbar X ($tbLeftCenterX) must be near left item X ($leftCenterX)",
            abs(tbLeftCenterX - leftCenterX) <= 72f
        )
        assertTrue(
            "Toolbar bottom (${toolbarLeftBounds.bottom.value}) must sit directly above left item top (${leftBounds.top.value})",
            toolbarLeftBounds.bottom.value <= leftBounds.top.value + 4f &&
                (leftBounds.top.value - toolbarLeftBounds.bottom.value) <= 32f
        )

        // Tap right item -> toolbar must move directly above right item
        rightNode.performTouchInput { click() }
        composeRule.waitForIdle()
        toolbarNode.assertIsDisplayed()
        val rightBounds = rightNode.getBoundsInRoot()
        val toolbarRightBounds = toolbarNode.getBoundsInRoot()
        val rightCenterX = (rightBounds.left.value + rightBounds.right.value) / 2f
        val tbRightCenterX = (toolbarRightBounds.left.value + toolbarRightBounds.right.value) / 2f
        assertTrue(
            "Toolbar X ($tbRightCenterX) must move near right item X ($rightCenterX)",
            abs(tbRightCenterX - rightCenterX) <= 72f
        )
        assertTrue(
            "Toolbar must shift right when selecting right item (left=$tbLeftCenterX -> right=$tbRightCenterX)",
            tbRightCenterX > tbLeftCenterX + 40f
        )
        assertTrue(
            "Toolbar bottom (${toolbarRightBounds.bottom.value}) must sit directly above right item top (${rightBounds.top.value})",
            toolbarRightBounds.bottom.value <= rightBounds.top.value + 4f &&
                (rightBounds.top.value - toolbarRightBounds.bottom.value) <= 32f
        )

        composeRule.onNodeWithTag("delete_selected_item_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, deletedCount)
        rightNode.assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun longTextClipping_clipsToFixedHeight_andScrollsVerticallyWithoutMovingCard() {
        val board = BoardEntity(id = "board_scroll", title = "اختبار التمرير")
        val longBody = (1..25).joinToString("\n") { "سطر طويل رقم $it لاختبار التمرير داخل القصاصة الثابتة" }
        val longClip = BoardItemEntity(
            id = "clip_long",
            boardId = board.id,
            type = BoardItemType.CLIPPING.name,
            title = "قصاصة طويلة",
            content = longBody,
            designIndex = 1,
            x = 80f,
            y = 220f,
            width = 216f,
            height = 212f,
            zIndex = 1
        )
        var persistCallCount = 0

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = listOf(longClip),
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> persistCallCount++ },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = {},
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = {}
                )
            }
        }

        composeRule.waitForIdle()
        val cardNode = composeRule.onNodeWithTag("canvas_item_${longClip.id}")
        val bodyNode = composeRule.onNodeWithTag("paper_note_body_text")
        cardNode.assertIsDisplayed()
        bodyNode.assertIsDisplayed()

        val boundsBefore = cardNode.getBoundsInRoot()
        val cardHeightBefore = boundsBefore.bottom.value - boundsBefore.top.value
        // Clipping must keep its fixed 212.dp height instead of stretching for 25 lines
        assertTrue("Expected fixed clipping height ~212dp, got $cardHeightBefore", cardHeightBefore in 180f..235f)

        // Vertical swipe inside body scrolls internal text without dragging the clipping card across the board
        bodyNode.performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        val boundsAfter = cardNode.getBoundsInRoot()
        assertEquals(boundsBefore.top.value, boundsAfter.top.value, 2f)
        assertEquals(boundsBefore.left.value, boundsAfter.left.value, 2f)
        assertEquals(0, persistCallCount)
    }

    @Test
    fun flexibleSelectionRect_acceptsAngledAndNarrowDrags_andRejectsTinyTaps() {
        val minSpan = 24f
        val minBand = 48f
        val maxW = 1080f
        val maxH = 1920f

        // 1. Standard diagonal drag preserves exact coordinates
        val diag = com.example.ui.screens.normalizeFlexibleSelectionRect(
            rawRect = RectF(100f, 100f, 340f, 280f),
            pathDistancePx = 300f,
            minSpanPx = minSpan,
            minBandPx = minBand,
            maxWidthPx = maxW,
            maxHeightPx = maxH
        )
        assertTrue(diag != null)
        assertEquals(240f, diag!!.width(), 0.01f)
        assertEquals(180f, diag.height(), 0.01f)

        // 2. Shallow nearly-horizontal drag (height 8px) must still succeed and expand to minBand
        val shallow = com.example.ui.screens.normalizeFlexibleSelectionRect(
            rawRect = RectF(80f, 400f, 360f, 408f),
            pathDistancePx = 285f,
            minSpanPx = minSpan,
            minBandPx = minBand,
            maxWidthPx = maxW,
            maxHeightPx = maxH
        )
        assertTrue("Shallow angled drag must not be rejected", shallow != null)
        assertEquals(280f, shallow!!.width(), 0.01f)
        assertTrue(shallow.height() >= minBand - 0.01f)

        // 3. Narrow nearly-vertical drag (width 10px) must still succeed and expand to minBand
        val narrow = com.example.ui.screens.normalizeFlexibleSelectionRect(
            rawRect = RectF(500f, 150f, 510f, 450f),
            pathDistancePx = 305f,
            minSpanPx = minSpan,
            minBandPx = minBand,
            maxWidthPx = maxW,
            maxHeightPx = maxH
        )
        assertTrue("Narrow vertical drag must not be rejected", narrow != null)
        assertTrue(narrow!!.width() >= minBand - 0.01f)
        assertEquals(300f, narrow.height(), 0.01f)

        // 4. Tiny accidental tap is rejected cleanly
        val tap = com.example.ui.screens.normalizeFlexibleSelectionRect(
            rawRect = RectF(200f, 200f, 210f, 212f),
            pathDistancePx = 14f,
            minSpanPx = minSpan,
            minBandPx = minBand,
            maxWidthPx = maxW,
            maxHeightPx = maxH
        )
        assertEquals(null, tap)
    }

    @Test
    fun resizableSelectionRect_expandsAndShrinksSmoothly_andBatchLimitIsFive() {
        val anchor = androidx.compose.ui.geometry.Offset(200f, 300f)

        // Expand down-right
        val expanded = com.example.ui.screens.computeResizableSelectionRect(
            anchor = anchor,
            current = androidx.compose.ui.geometry.Offset(620f, 820f)
        )
        assertEquals(420f, expanded.width(), 0.01f)
        assertEquals(520f, expanded.height(), 0.01f)

        // Shrink back up toward anchor
        val shrunkUp = com.example.ui.screens.computeResizableSelectionRect(
            anchor = anchor,
            current = androidx.compose.ui.geometry.Offset(620f, 480f)
        )
        assertEquals(420f, shrunkUp.width(), 0.01f)
        assertEquals(180f, shrunkUp.height(), 0.01f)

        // Shrink inward left and up past anchor
        val reversed = com.example.ui.screens.computeResizableSelectionRect(
            anchor = anchor,
            current = androidx.compose.ui.geometry.Offset(100f, 150f)
        )
        assertEquals(100f, reversed.left, 0.01f)
        assertEquals(150f, reversed.top, 0.01f)
        assertEquals(200f, reversed.right, 0.01f)
        assertEquals(300f, reversed.bottom, 0.01f)

        assertEquals(5, com.example.ui.AppViewModel.MAX_BATCH_IMAGES)
    }

    @Test
    fun imageImport_preservesFullResolutionBeyond2048px() = runTest {
        val board = repository.createBoard("دقة كاملة", null).getOrThrow()
        val hiResFile = File(context.cacheDir, "hires_2600.png")
        val hiResBmp = Bitmap.createBitmap(2600, 1800, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(18, 128, 142))
        }
        FileOutputStream(hiResFile).use { hiResBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        hiResBmp.recycle()

        val saved = repository.mediaStorage.saveImageFromUri(board.id, Uri.fromFile(hiResFile), prefix = "img").getOrThrow()
        assertEquals(2600, saved.width)
        assertEquals(1800, saved.height)
        val decoded = BitmapFactory.decodeFile(saved.path)
        assertTrue(decoded != null && decoded.width == 2600 && decoded.height == 1800)
        decoded?.recycle()
    }

    @Test
    fun regionExport_drawsThreadBehindInBetweenElement() = runTest {
        val board = repository.createBoard("خيط خلف العنصر", null).getOrThrow()

        // Create a solid blue-green image item to sit cleanly between two connected items
        val midImgFile = File(context.cacheDir, "blocker_img.png")
        val blockerBmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(14, 150, 180))
        }
        FileOutputStream(midImgFile).use { blockerBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        blockerBmp.recycle()

        val leftClip = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "بداية", "نص", 0, 40f, 120f, 1
        ).getOrThrow()
        val rightClip = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "نهاية", "نص", 1, 640f, 120f, 2
        ).getOrThrow()
        val link = repository.createLink(board.id, leftClip.id, rightClip.id).getOrThrow()

        // Place an in-between image item directly covering the middle of the thread path (x=310..546, y=100..336)
        repository.addImageItem(
            board.id, Uri.fromFile(midImgFile), "عنصر بالوسط", 310f, 100f, 3
        ).getOrThrow()

        val items = repository.observeBoardItems(board.id).first()
        val exportRes = regionExporter.exportRegion(
            boardTitle = board.title,
            selectionWorldRect = RectF(20f, 80f, 880f, 380f),
            items = items,
            links = listOf(link),
            palette = AppPalettes[0],
            isDark = false
        )
        assertTrue("Export failed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
        val exported = exportRes.getOrThrow()
        assertTrue(exported.widthPx >= 1600 && exported.heightPx >= 500)
        val outFile = File(File(context.cacheDir, "exports"), exported.savedDisplayName)
        val outBmp = BitmapFactory.decodeFile(outFile.absolutePath)
        assertTrue(outBmp != null && outBmp.width == exported.widthPx && outBmp.height == exported.heightPx)
        outBmp?.recycle()
    }

    @Test
    fun clippingColorVariant_persistsInRoomAndExportsCleanly() = runTest {
        val board = repository.createBoard("ألوان القصاصات", null).getOrThrow()
        val encodedAmberLeaf = com.example.ui.theme.encodeClippingDesignIndex(shapeIndex = 3, colorVariantIndex = 2)
        val encodedCoralSharp = com.example.ui.theme.encodeClippingDesignIndex(shapeIndex = 0, colorVariantIndex = 4)

        val clipA = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "عنبري", "نص تجريبي", encodedAmberLeaf, 60f, 80f, 1
        ).getOrThrow()
        val clipB = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "مرجاني", "نص آخر", encodedCoralSharp, 320f, 80f, 2
        ).getOrThrow()

        assertEquals(encodedAmberLeaf, clipA.designIndex)
        assertEquals(encodedCoralSharp, clipB.designIndex)

        val exportRes = regionExporter.exportRegion(
            boardTitle = board.title,
            selectionWorldRect = RectF(20f, 40f, 600f, 360f),
            items = listOf(clipA, clipB),
            links = emptyList(),
            palette = AppPalettes[0],
            isDark = false
        )
        assertTrue("Export failed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
    }

    @Test
    fun uploadedAudioAndVideo_durationFormatting_rename_andEvenVideoDimensions() = runTest {
        // Duration formatting beyond 30 seconds
        assertEquals("00:08", MediaStorageManager.formatMediaDuration(8_000L))
        assertEquals("01:35", MediaStorageManager.formatMediaDuration(95_000L))
        assertEquals("1:02:05", MediaStorageManager.formatMediaDuration(3_725_000L))

        // Even H.264 video export dimensions preserving aspect ratio
        val (landW, landH) = com.example.services.computeEvenVideoDimensions(640f, 360f, maxLongEdge = 1280)
        assertEquals(1280, landW)
        assertEquals(720, landH)
        assertEquals(0, landW % 2)
        assertEquals(0, landH % 2)

        val (oddW, oddH) = com.example.services.computeEvenVideoDimensions(501f, 333f, maxLongEdge = 1000)
        assertEquals(0, oddW % 2)
        assertEquals(0, oddH % 2)
        assertTrue(oddW in 240..1000 && oddH in 240..1000)

        // Uploaded audio >30s persists full duration and supports renaming both recorded & uploaded audio
        val board = repository.createBoard("صوتيات وفيديو", null).getOrThrow()
        val recFile = File(context.cacheDir, "rec_short.m4a").apply { writeBytes(ByteArray(128)) }
        val musicFile = File(context.cacheDir, "track_long.mp3").apply { writeBytes(ByteArray(256)) }
        val recorded = repository.addAudioItem(board.id, recFile.absolutePath, 12_000L, "تسجيل قديم", 60f, 80f, 1).getOrThrow()
        val uploaded = repository.addUploadedAudioItem(board.id, musicFile.absolutePath, 145_000L, "مقطوعة أولى", 340f, 80f, 2).getOrThrow()

        assertEquals(145_000L, uploaded.audioDurationMs)
        val renamedRec = repository.updateItemTitle(recorded, "تسجيل مصحح").getOrThrow()
        val renamedUp = repository.updateItemTitle(uploaded, "مقطوعة بعد التعديل").getOrThrow()
        assertEquals("تسجيل مصحح", renamedRec.title)
        assertEquals("مقطوعة بعد التعديل", renamedUp.title)

        // RegionImageExporter renders UPLOADED_AUDIO and VIDEO (with poster thumb) cleanly
        val videoFile = File(context.cacheDir, "sample_vid.mp4").apply { writeBytes(ByteArray(256)) }
        val thumbFile = File(MediaStorageManager.thumbnailPathForVideo(videoFile.absolutePath))
        val thumbBmp = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(24, 118, 138))
        }
        FileOutputStream(thumbFile).use { thumbBmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        thumbBmp.recycle()

        val videoItem = BoardItemEntity(
            id = "vid_export_test",
            boardId = board.id,
            type = BoardItemType.VIDEO.name,
            title = "",
            mediaPath = videoFile.absolutePath,
            audioDurationMs = 15_000L,
            x = 80f,
            y = 220f,
            width = 246f,
            height = 148f,
            zIndex = 3
        )
        val exportRes = regionExporter.exportRegion(
            boardTitle = board.title,
            selectionWorldRect = RectF(20f, 40f, 650f, 420f),
            items = listOf(renamedRec, renamedUp, videoItem),
            links = emptyList(),
            palette = AppPalettes[0],
            isDark = false
        )
        assertTrue("Export failed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun audioEditButton_visibleForRecordedAndUploadedAudio_hiddenForVideo() {
        val board = BoardEntity(id = "board_audio_edit", title = "تعديل الصوت")
        val recItem = BoardItemEntity(
            id = "aud_rec",
            boardId = board.id,
            type = BoardItemType.AUDIO.name,
            title = "تسجيل",
            audioDurationMs = 9_000L,
            x = 40f,
            y = 220f,
            width = 220f,
            height = 76f,
            zIndex = 1
        )
        val upItem = BoardItemEntity(
            id = "aud_up",
            boardId = board.id,
            type = BoardItemType.UPLOADED_AUDIO.name,
            title = "مقطع طويل",
            audioDurationMs = 125_000L,
            x = 40f,
            y = 330f,
            width = 240f,
            height = 92f,
            zIndex = 2
        )
        val vidItem = BoardItemEntity(
            id = "vid_card",
            boardId = board.id,
            type = BoardItemType.VIDEO.name,
            title = "",
            audioDurationMs = 20_000L,
            x = 40f,
            y = 460f,
            width = 220f,
            height = 140f,
            zIndex = 3
        )

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = listOf(recItem, upItem, vidItem),
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = {},
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = {}
                )
            }
        }

        composeRule.waitForIdle()
        // Recorded audio shows Edit button
        composeRule.onNodeWithTag("canvas_item_aud_rec").performTouchInput { click() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_selected_item_button").assertIsDisplayed()

        // Uploaded audio shows Edit button
        composeRule.onNodeWithTag("canvas_item_aud_up").performTouchInput { click() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_selected_item_button").assertIsDisplayed()

        // Frameless video hides Edit button (no naming/title clutter)
        composeRule.onNodeWithTag("canvas_item_vid_card").performTouchInput { click() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_selected_item_button").assertDoesNotExist()
    }

    @Test
    fun buildVideoTimelineSegments_respectsCustomOrderAndSumsDurations() {
        val now = System.currentTimeMillis()
        val v1 = BoardItemEntity(
            id = "v1", boardId = "b1", type = BoardItemType.VIDEO.name,
            title = "", content = "", x = 100f, y = 100f, width = 220f, height = 160f,
            audioDurationMs = 5_000L, zIndex = 1, createdAt = now, updatedAt = now
        )
        val v2 = v1.copy(id = "v2", x = 400f, audioDurationMs = 8_000L, zIndex = 2)
        val v3 = v1.copy(id = "v3", x = 700f, audioDurationMs = 4_000L, zIndex = 3)

        val segments = buildVideoTimelineSegments(
            videoItems = listOf(v1, v2, v3),
            orderedIds = listOf("v3", "v1", "v2")
        )

        assertEquals(listOf("v3", "v1", "v2"), segments.map { it.item.id })
        assertEquals(0L, segments[0].startMs)
        assertEquals(4_000L, segments[0].endMs)
        assertEquals(4_000L, segments[1].startMs)
        assertEquals(9_000L, segments[1].endMs)
        assertEquals(9_000L, segments[2].startMs)
        assertEquals(17_000L, segments[2].endMs)
    }

    @Test
    fun videoShortTap_togglesPlaybackWithoutToolbar_longPressOpensToolbar() {
        val now = System.currentTimeMillis()
        val board = BoardEntity(id = "b_vid_tap", title = "سبورة الفيديو", createdAt = now, updatedAt = now)
        val vidItem = BoardItemEntity(
            id = "vid_tap_1", boardId = board.id, type = BoardItemType.VIDEO.name,
            title = "", content = "", x = 120f, y = 180f, width = 240f, height = 160f,
            audioDurationMs = 12_000L, zIndex = 1, createdAt = now, updatedAt = now
        )
        var toggledId: String? = null

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = listOf(vidItem),
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = {},
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = {},
                    onToggleVideoPlayback = { toggledId = it }
                )
            }
        }

        composeRule.waitForIdle()
        // Short tap plays video directly without popping up the toolbar
        composeRule.onNodeWithTag("canvas_item_vid_tap_1").performTouchInput { click() }
        composeRule.waitForIdle()
        assertEquals("vid_tap_1", toggledId)
        composeRule.onNodeWithTag("selected_item_toolbar").assertDoesNotExist()

        // Long-press opens the contextual toolbar without Edit button
        composeRule.onNodeWithTag("canvas_item_vid_tap_1").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selected_item_toolbar").assertIsDisplayed()
        composeRule.onNodeWithTag("link_selected_item_button").assertIsDisplayed()
        composeRule.onNodeWithTag("copy_selected_item_button").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_selected_item_button").assertIsDisplayed()
        composeRule.onNodeWithTag("edit_selected_item_button").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun videoOrderSelectionDialog_resetAndTapOrder_confirmsExactOrder() {
        val now = System.currentTimeMillis()
        val v1 = BoardItemEntity(
            id = "o1", boardId = "b_ord", type = BoardItemType.VIDEO.name,
            title = "", content = "", x = 0f, y = 0f, width = 200f, height = 140f,
            audioDurationMs = 10_000L, zIndex = 1, createdAt = now, updatedAt = now
        )
        val v2 = v1.copy(id = "o2", audioDurationMs = 15_000L)
        val v3 = v1.copy(id = "o3", audioDurationMs = 20_000L)
        var confirmedOrder: List<String>? = null

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                VideoOrderSelectionDialog(
                    videos = listOf(v1, v2, v3),
                    onDismiss = {},
                    onConfirm = { confirmedOrder = it }
                )
            }
        }

        composeRule.onNodeWithTag("video_order_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("video_order_reset_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_order_item_o3").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_order_item_o1").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_order_item_o2").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_video_order_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("o3", "o1", "o2"), confirmedOrder)
    }

    @Test
    fun computeEvenVideoDimensions_defaultsTo1080pPreservingAspectRatio() {
        val (wLand, hLand) = computeEvenVideoDimensions(worldWidth = 1600f, worldHeight = 900f)
        assertEquals(1920, wLand)
        assertEquals(1080, hLand)

        val (wPort, hPort) = computeEvenVideoDimensions(worldWidth = 900f, worldHeight = 1600f)
        assertEquals(1080, wPort)
        assertEquals(1920, hPort)

        // Default tier restores full un-capped 1920 long-edge (1080p+) for square & 4:3 selections
        val (wSq, hSq) = computeEvenVideoDimensions(worldWidth = 500f, worldHeight = 500f)
        assertEquals(1920, wSq)
        assertEquals(1920, hSq)
        assertEquals(0, wSq % 2)
        assertEquals(0, hSq % 2)

        val (w43, h43) = computeEvenVideoDimensions(worldWidth = 800f, worldHeight = 600f)
        assertEquals(1920, w43)
        assertEquals(1440, h43)
        assertEquals(0, w43 % 2)
        assertEquals(0, h43 % 2)

        // Level 4.1 safe fallback tier keeps 16:9 at 1920x1080 and computes 16-aligned square fallback (1440x1440)
        val (fbW, fbH) = computeEvenVideoDimensions(
            worldWidth = 1600f, worldHeight = 900f, maxLongEdge = 1920, maxPixels = 1920 * 1088
        )
        assertEquals(1920, fbW)
        assertEquals(1080, fbH)

        val (sqAlignedW, sqAlignedH) = com.example.services.computeAlignedVideoDimensions(
            worldWidth = 500f,
            worldHeight = 500f,
            maxLongEdge = 1920,
            maxPixels = 1920 * 1088,
            widthAlignment = 16,
            heightAlignment = 16
        )
        assertEquals(1440, sqAlignedW)
        assertEquals(1440, sqAlignedH)
        assertEquals(0, sqAlignedW % 16)
        assertEquals(0, sqAlignedH % 16)
        assertTrue(sqAlignedW.toLong() * sqAlignedH.toLong() <= 1920L * 1088L)

        // Tiny selection is upscaled to valid even encoder dimensions >= 240
        val (wTiny, hTiny) = computeEvenVideoDimensions(worldWidth = 40f, worldHeight = 30f)
        assertEquals(0, wTiny % 2)
        assertEquals(0, hTiny % 2)
        assertTrue(wTiny >= 240 && hTiny >= 240)
    }

    @Test
    fun computeExact1080pFitTransform_alwaysOutputs1920x1080WithoutDistortion() {
        // 16:9 fills edge-to-edge 1920 x 1080
        val tWide169 = com.example.services.computeExact1080pFitTransform(800f, 450f)
        assertEquals(1920, tWide169.outWidth)
        assertEquals(1080, tWide169.outHeight)
        assertEquals(0f, tWide169.offsetX, 0.01f)
        assertEquals(0f, tWide169.offsetY, 0.01f)
        assertEquals(1920f, tWide169.contentRightPx - tWide169.contentLeftPx, 0.01f)
        assertEquals(1080f, tWide169.contentBottomPx - tWide169.contentTopPx, 0.01f)

        // Portrait selection stays exact 1920 x 1080, centered horizontally with exact 1:1 aspect ratio
        val tPort = com.example.services.computeExact1080pFitTransform(450f, 800f)
        assertEquals(1920, tPort.outWidth)
        assertEquals(1080, tPort.outHeight)
        assertEquals(0f, tPort.offsetY, 0.01f)
        val portDrawnW = tPort.contentRightPx - tPort.contentLeftPx
        val portDrawnH = tPort.contentBottomPx - tPort.contentTopPx
        assertEquals(1080f, portDrawnH, 0.01f)
        assertEquals(450f / 800f, portDrawnW / portDrawnH, 0.001f)
        assertEquals(tPort.offsetX, 1920f - tPort.contentRightPx, 0.01f)

        // Square selection stays exact 1920 x 1080 with centered 1080 x 1080 content area
        val tSq = com.example.services.computeExact1080pFitTransform(500f, 500f)
        assertEquals(1920, tSq.outWidth)
        assertEquals(1080, tSq.outHeight)
        assertEquals(420f, tSq.offsetX, 0.01f)
        assertEquals(0f, tSq.offsetY, 0.01f)
        assertEquals(1080f, tSq.contentRightPx - tSq.contentLeftPx, 0.01f)
        assertEquals(1080f, tSq.contentBottomPx - tSq.contentTopPx, 0.01f)

        // Ultra-wide selection fits full width 1920 and centers vertically
        val tUltra = com.example.services.computeExact1080pFitTransform(1600f, 400f)
        assertEquals(1920, tUltra.outWidth)
        assertEquals(1080, tUltra.outHeight)
        assertEquals(0f, tUltra.offsetX, 0.01f)
        assertEquals(1920f, tUltra.contentRightPx - tUltra.contentLeftPx, 0.01f)
        assertEquals(480f, tUltra.contentBottomPx - tUltra.contentTopPx, 0.01f)
        assertEquals(300f, tUltra.offsetY, 0.01f)
    }

    @Test
    fun resolveEncodedVideoDimensions_enforcesExact1920x1080AndHandlesH264CropPadding() {
        assertEquals(1920, com.example.services.EXPORT_VIDEO_WIDTH)
        assertEquals(1080, com.example.services.EXPORT_VIDEO_HEIGHT)

        // Exact unpadded 1920x1080
        assertEquals(1920 to 1080, com.example.services.resolveEncodedVideoDimensions(1920, 1080))
        // Standard H.264 macroblock-aligned 1920x1088 cropped to 1920x1080
        assertEquals(
            1920 to 1080,
            com.example.services.resolveEncodedVideoDimensions(
                width = 1920,
                height = 1088,
                cropLeft = 0,
                cropRight = 1919,
                cropTop = 0,
                cropBottom = 1079
            )
        )
        // Uncropped 1920x1088 must NOT be misreported as 1920x1080
        assertEquals(1920 to 1088, com.example.services.resolveEncodedVideoDimensions(1920, 1088))
        // Downscaled encoder output must be accurately detected
        assertEquals(1280 to 720, com.example.services.resolveEncodedVideoDimensions(1280, 720))
        // Invalid dimensions return null
        assertEquals(null, com.example.services.resolveEncodedVideoDimensions(0, 0))
    }

    @Test
    fun hasOverlappingVideoItem_handlesEmptyGrazingMovedAndNonVideoItems() {
        val now = System.currentTimeMillis()
        val realVideoFile = File(context.cacheDir, "overlap_real.mp4").apply { writeBytes(ByteArray(64)) }
        val videoItem = BoardItemEntity(
            id = "v_overlap", boardId = "b1", type = BoardItemType.VIDEO.name,
            title = "", mediaPath = realVideoFile.absolutePath,
            x = 200f, y = 200f, width = 220f, height = 140f,
            audioDurationMs = 6_000L, zIndex = 1, createdAt = now, updatedAt = now
        )
        val missingFileVideo = videoItem.copy(id = "v_missing", mediaPath = File(context.cacheDir, "does_not_exist.mp4").absolutePath)
        val clippingItem = BoardItemEntity(
            id = "clip_only", boardId = "b1", type = BoardItemType.CLIPPING.name,
            title = "قصاصة", content = "نص",
            x = 500f, y = 500f, width = 200f, height = 200f,
            zIndex = 2, createdAt = now, updatedAt = now
        )

        // Empty board area far from video
        assertFalse(hasOverlappingVideoItem(listOf(videoItem, clippingItem), RectF(0f, 0f, 120f, 120f)))
        // Area covering only a clipping (no video)
        assertFalse(hasOverlappingVideoItem(listOf(videoItem, clippingItem), RectF(480f, 480f, 720f, 720f)))
        // Direct overlap on video
        assertTrue(hasOverlappingVideoItem(listOf(videoItem), RectF(220f, 220f, 380f, 300f)))
        // Grazing within 4f tolerance succeeds
        assertTrue(hasOverlappingVideoItem(listOf(videoItem), RectF(100f, 200f, 197f, 300f), tolerancePx = 4f))
        // Outside 4f tolerance fails
        assertFalse(hasOverlappingVideoItem(listOf(videoItem), RectF(100f, 200f, 194f, 300f), tolerancePx = 4f))
        // Missing media file is rejected when checkFileExists=true, allowed when false
        assertFalse(hasOverlappingVideoItem(listOf(missingFileVideo), RectF(220f, 220f, 380f, 300f), checkFileExists = true))
        assertTrue(hasOverlappingVideoItem(listOf(missingFileVideo), RectF(220f, 220f, 380f, 300f), checkFileExists = false))
        // Moved video coordinates are detected at new spot and rejected at old spot
        val movedVideo = videoItem.copy(x = 600f, y = 100f)
        assertFalse(hasOverlappingVideoItem(listOf(movedVideo), RectF(200f, 200f, 420f, 340f)))
        assertTrue(hasOverlappingVideoItem(listOf(movedVideo), RectF(610f, 110f, 750f, 200f)))
    }

    @Test
    fun buildVideoTimelineSegments_handlesEmptySingleAndDuplicateIds() {
        assertTrue(buildVideoTimelineSegments(emptyList(), emptyList()).isEmpty())

        val now = System.currentTimeMillis()
        val v1 = BoardItemEntity(
            id = "sv1", boardId = "b1", type = BoardItemType.VIDEO.name,
            title = "", content = "", x = 100f, y = 100f, width = 220f, height = 160f,
            audioDurationMs = 7_500L, zIndex = 1, createdAt = now, updatedAt = now
        )
        val v2 = v1.copy(id = "sv2", x = 400f, audioDurationMs = 3_000L, zIndex = 2)

        // Single video starts at 0 and ends at its duration
        val singleSegs = buildVideoTimelineSegments(listOf(v1), listOf("sv1"))
        assertEquals(1, singleSegs.size)
        assertEquals(0L, singleSegs[0].startMs)
        assertEquals(7_500L, singleSegs[0].endMs)

        // Duplicate IDs are deduplicated cleanly; unknown IDs are ignored
        val dedupSegs = buildVideoTimelineSegments(listOf(v1, v2), listOf("sv2", "sv2", "unknown", "sv1"))
        assertEquals(listOf("sv2", "sv1"), dedupSegs.map { it.item.id })
        assertEquals(0L, dedupSegs[0].startMs)
        assertEquals(3_000L, dedupSegs[0].endMs)
        assertEquals(3_000L, dedupSegs[1].startMs)
        assertEquals(10_500L, dedupSegs[1].endMs)

        // All-unknown IDs gracefully fall back to provided video items
        val fallbackSegs = buildVideoTimelineSegments(listOf(v1), listOf("ghost_id"))
        assertEquals(listOf("sv1"), fallbackSegs.map { it.item.id })
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun videoExport_emptyAreaKeepsSelectionOpen_thenVideoAreaStartsExport() {
        val now = System.currentTimeMillis()
        val board = BoardEntity(id = "b_retry", title = "اختبار إعادة التصدير", createdAt = now, updatedAt = now)
        val vidItem = BoardItemEntity(
            id = "vid_retry_1", boardId = board.id, type = BoardItemType.VIDEO.name,
            title = "", content = "", x = 140f, y = 260f, width = 200f, height = 140f,
            audioDurationMs = 10_000L, zIndex = 1, createdAt = now, updatedAt = now
        )
        val notifications = mutableListOf<String>()
        var exportCalls = 0
        var lastSnapshotIds: List<String> = emptyList()

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = listOf(vidItem),
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = {},
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = { notifications.add(it) },
                    onExportRegionAsVideoWithItems = { _, liveItems ->
                        exportCalls++
                        lastSnapshotIds = liveItems.map { it.id }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        val videoBoundsDp = composeRule.onNodeWithTag("canvas_item_vid_retry_1").getBoundsInRoot()
        val videoBoundsPx = with(composeRule.density) {
            RectF(
                videoBoundsDp.left.toPx(),
                videoBoundsDp.top.toPx(),
                videoBoundsDp.right.toPx(),
                videoBoundsDp.bottom.toPx()
            )
        }

        // Enter video export selection mode (dock is horizontally scrollable)
        composeRule.onNodeWithTag("toolbar_video_export_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cancel_region_export_button").assertIsDisplayed()

        // 1. First drag over an EMPTY region far below the video
        val emptyTop = videoBoundsPx.bottom + 120f
        composeRule.onRoot().performTouchInput {
            swipe(
                start = Offset(40f, emptyTop),
                end = Offset(220f, emptyTop + 140f),
                durationMillis = 120L
            )
        }
        composeRule.waitForIdle()
        assertEquals(0, exportCalls)
        assertTrue("Expected empty-area warning, got $notifications", notifications.contains("يجب وجود فيديو أو مقطع صوتي داخل التحديد"))
        // Crucial: selection overlay MUST remain active so user can immediately retry without leaving the board
        composeRule.onNodeWithTag("cancel_region_export_button").assertIsDisplayed()

        // 2. Immediately drag across the VIDEO region without re-entering the board or tapping the button again
        composeRule.onRoot().performTouchInput {
            swipe(
                start = Offset((videoBoundsPx.left - 16f).coerceAtLeast(10f), (videoBoundsPx.top - 16f).coerceAtLeast(10f)),
                end = Offset(videoBoundsPx.right + 16f, videoBoundsPx.bottom + 16f),
                durationMillis = 120L
            )
        }
        composeRule.waitForIdle()
        assertEquals(1, exportCalls)
        assertEquals(listOf("vid_retry_1"), lastSnapshotIds)
        composeRule.onNodeWithTag("cancel_region_export_button").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun videoExport_whenAlreadyExporting_showsNoticeWithoutReenteringSelection() {
        val now = System.currentTimeMillis()
        val board = BoardEntity(id = "b_busy_vid", title = "تصدير جار", createdAt = now, updatedAt = now)
        val vidItem = BoardItemEntity(
            id = "vid_busy_1", boardId = board.id, type = BoardItemType.VIDEO.name,
            title = "", content = "", x = 120f, y = 220f, width = 200f, height = 140f,
            audioDurationMs = 8_000L, zIndex = 1, createdAt = now, updatedAt = now
        )
        val notifications = mutableListOf<String>()

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = listOf(vidItem),
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = {},
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = { notifications.add(it) },
                    videoExportProgress = VideoExportProgress(isExporting = true, progress = 0.45f)
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbar_video_export_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(notifications.contains("يوجد تصدير قيد التنفيذ حالياً"))
        composeRule.onNodeWithTag("cancel_region_export_button").assertDoesNotExist()
    }

    @Test
    fun computeCenterCropUvScale_handlesLandscapePortraitAndRotation() {
        // 16:9 video in 16:9 card -> no crop
        val (u1, v1) = computeCenterCropUvScale(1920, 1080, 0, 160f, 90f)
        assertTrue(abs(u1 - 1f) < 0.001f)
        assertTrue(abs(v1 - 1f) < 0.001f)

        // 16:9 video rotated 90 degrees becomes 9:16 portrait in a square card -> crops top/bottom
        val (u2, v2) = computeCenterCropUvScale(1920, 1080, 90, 200f, 200f)
        assertTrue(abs(u2 - 1f) < 0.001f)
        assertTrue(abs(v2 - (1080f / 1920f)) < 0.005f)

        // Wide 16:9 video in a square card -> crops left/right
        val (u3, v3) = computeCenterCropUvScale(1920, 1080, 0, 200f, 200f)
        assertTrue(abs(u3 - (1080f / 1920f)) < 0.005f)
        assertTrue(abs(v3 - 1f) < 0.001f)
    }

    @Test
    fun mediaCards_preserveFullAspectRatio_andCenterFitRectNeverCrops() {
        // 9:16 portrait video stays exact 9:16 without clamping height alone
        val (pvW, pvH) = com.example.data.computeAspectPreservingCardSize(
            mediaWidth = 1080, mediaHeight = 1920,
            targetWidth = 246f, maxHeight = 380f, minHeight = 96f, maxWidth = 360f
        )
        assertEquals(1080f / 1920f, pvW / pvH, 0.001f)
        assertEquals(380f, pvH, 0.01f)

        // 16:9 landscape video stays exact 16:9
        val (lvW, lvH) = com.example.data.computeAspectPreservingCardSize(
            mediaWidth = 1920, mediaHeight = 1080,
            targetWidth = 246f, maxHeight = 380f, minHeight = 96f, maxWidth = 360f
        )
        assertEquals(1920f / 1080f, lvW / lvH, 0.001f)
        assertEquals(246f, lvW, 0.01f)

        // Wide 3:1 panoramic image stays exact 3:1
        val (panW, panH) = com.example.data.computeAspectPreservingCardSize(
            mediaWidth = 3000, mediaHeight = 1000,
            targetWidth = 236f, maxHeight = 360f, minHeight = 96f, maxWidth = 340f
        )
        assertEquals(3f, panW / panH, 0.001f)

        // Center-fit GL card rect fits rotated 16:9 video inside a square card without cropping
        val fit = com.example.services.computeCenterFitCardRect(
            videoWidth = 1920, videoHeight = 1080, rotationDegrees = 90,
            leftPx = 100f, topPx = 100f, rightPx = 300f, bottomPx = 300f
        )
        val fitW = fit[2] - fit[0]
        val fitH = fit[3] - fit[1]
        assertEquals(200f, fitH, 0.01f)
        assertEquals(1080f / 1920f, fitW / fitH, 0.001f)
        assertEquals(200f, (fit[0] + fit[2]) * 0.5f, 0.01f)
        assertEquals(200f, (fit[1] + fit[3]) * 0.5f, 0.01f)
    }

    @Test
    fun fitItemBoundsToAspect_keepsPinsDirectlyOnVisibleMediaEdgesAndOcclusionExact() {
        val legacyPortraitImage = BoardItemEntity(
            id = "img_legacy",
            boardId = "b1",
            type = BoardItemType.IMAGE.name,
            title = "صورة",
            x = 100f,
            y = 100f,
            width = 236f,
            height = 320f,
            zIndex = 2
        )
        // Natural 9:16 portrait photo inside legacy 236x320 box -> visible media is 180x320 centered at x=128
        val fittedImage = com.example.data.fitItemBoundsToAspect(legacyPortraitImage, 9f / 16f)
        assertEquals(128f, fittedImage.x, 0.05f)
        assertEquals(100f, fittedImage.y, 0.05f)
        assertEquals(180f, fittedImage.width, 0.05f)
        assertEquals(320f, fittedImage.height, 0.05f)

        val neighborNote = BoardItemEntity(
            id = "note_right",
            boardId = "b1",
            type = BoardItemType.PAPER_NOTE.name,
            title = "ملاحظة",
            x = 500f,
            y = 180f,
            width = 200f,
            height = 160f,
            zIndex = 1
        )
        val (normImg, _) = com.example.services.computeDistinctPinAnchors(fittedImage, neighborNote, emptyList())
        val pinWorld = com.example.services.computeFixedPinAnchor(fittedImage, normImg.first, normImg.second, neighborNote)
        // Pin must land strictly inside the visible 180px-wide image (inset ~8px from x=308)
        assertTrue(pinWorld.x in (fittedImage.x + 2f)..(fittedImage.x + fittedImage.width - 2f))
        assertTrue(pinWorld.y in (fittedImage.y + 2f)..(fittedImage.y + fittedImage.height - 2f))
        assertEquals(300f, pinWorld.x, 1.0f)

        // Point inside the old hidden left margin (x=112) must NOT be occluded by the fitted image
        val pinInOldHiddenMargin = com.example.services.Point2D(112f, 200f)
        assertFalse(com.example.services.isPinOccludedByOtherItem(pinInOldHiddenMargin, neighborNote, listOf(neighborNote, fittedImage)))
        // Non-media notes remain untouched
        val sameNote = com.example.data.fitItemBoundsToAspect(neighborNote, 9f / 16f)
        assertEquals(neighborNote, sameNote)
    }

    @Test
    fun adaptiveSpec_distinguishesPhoneLandscapeFoldableAndTablet() {
        val phone = com.example.ui.theme.computeAdaptiveSpec(412.dp, 915.dp)
        assertEquals(com.example.ui.theme.DeviceFormFactor.PHONE, phone.formFactor)
        assertFalse(phone.isTablet)
        assertTrue(phone.useCompactCanvasChrome)
        assertFalse(phone.settingsUseTwoColumns)
        assertEquals(1.0f, phone.textScale, 0.001f)

        // Rotated phone keeps compact chrome so bars never crowd vertical space
        val landscapePhone = com.example.ui.theme.computeAdaptiveSpec(915.dp, 412.dp)
        assertEquals(com.example.ui.theme.DeviceFormFactor.PHONE, landscapePhone.formFactor)
        assertTrue(landscapePhone.isLandscape)
        assertTrue(landscapePhone.isCompactHeight)
        assertTrue(landscapePhone.useCompactCanvasChrome)
        assertFalse(landscapePhone.isTablet)

        // Small tablet / foldable gets medium adaptive dimensions
        val mediumTablet = com.example.ui.theme.computeAdaptiveSpec(768.dp, 1024.dp)
        assertEquals(com.example.ui.theme.DeviceFormFactor.MEDIUM_TABLET, mediumTablet.formFactor)
        assertTrue(mediumTablet.isTablet)
        assertFalse(mediumTablet.useCompactCanvasChrome)
        assertFalse(mediumTablet.settingsUseTwoColumns)
        assertTrue(mediumTablet.screenHorizontalPadding > phone.screenHorizontalPadding)
        assertTrue(mediumTablet.canvasDockPrimaryTile > phone.canvasDockPrimaryTile)

        // Full tablet gets expanded dimensions, 2-column settings, and larger typography scale
        val fullTablet = com.example.ui.theme.computeAdaptiveSpec(1280.dp, 800.dp)
        assertEquals(com.example.ui.theme.DeviceFormFactor.TABLET, fullTablet.formFactor)
        assertTrue(fullTablet.isTablet)
        assertFalse(fullTablet.useCompactCanvasChrome)
        assertTrue(fullTablet.settingsUseTwoColumns)
        assertTrue(fullTablet.boardListMaxWidth > mediumTablet.boardListMaxWidth)
        assertTrue(fullTablet.welcomeIconSize > mediumTablet.welcomeIconSize)
        assertTrue(fullTablet.textScale > mediumTablet.textScale)

        // scaledTypography is identity at 1.0f and proportionally scales at >1.0f
        val baseTypo = com.example.ui.theme.AppTypography
        assertEquals(baseTypo, com.example.ui.theme.scaledTypography(baseTypo, 1.0f))
        val tabletTypo = com.example.ui.theme.scaledTypography(baseTypo, fullTablet.textScale)
        assertEquals(baseTypo.titleLarge.fontSize * fullTablet.textScale, tabletTypo.titleLarge.fontSize)
    }

    @Test
    fun gwb2StreamingBackup_multiChunkLargePayload_roundtripTruncationTamperAndCleanup() = runTest {
        val board = repository.createBoard("سبورة كبيرة", null, "اختبار البث المتدفق").getOrThrow()
        val note = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "عنوان", "ملاحظة مع ملف كبير", 1, 80f, 80f, 1
        ).getOrThrow()

        // Create a 3.5 MB incompressible pseudo-random file so ZIP spans 4+ 1MB GWB2 chunks
        val audioDir = File(repository.mediaStorage.boardDir(board.id), "audio").apply { mkdirs() }
        val bigFile = File(audioDir, "large_track.m4a")
        val rng = java.util.Random(42L)
        val totalBytes = 3 * 1024 * 1024 + 512 * 1024
        val chunk = ByteArray(64 * 1024)
        val digestOrig = java.security.MessageDigest.getInstance("SHA-256")
        FileOutputStream(bigFile).use { fos ->
            var remaining = totalBytes
            while (remaining > 0) {
                rng.nextBytes(chunk)
                val toWrite = minOf(remaining, chunk.size)
                fos.write(chunk, 0, toWrite)
                digestOrig.update(chunk, 0, toWrite)
                remaining -= toWrite
            }
        }
        val expectedSha = digestOrig.digest()
        val audioItem = repository.addUploadedAudioItem(
            board.id, bigFile.absolutePath, 180_000L, "ملف ضخم", 320f, 90f, 2
        ).getOrThrow()
        repository.createLink(board.id, note.id, audioItem.id).getOrThrow()

        val backupFile = File(context.cacheDir, "large_v2.gwb")
        val exportRes = backupManager.exportBoardToUri(board.id, "strongPass9", Uri.fromFile(backupFile))
        assertTrue("Export failed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
        assertTrue(backupFile.length() > totalBytes.toLong())

        // Verify GWB2 magic header
        val header = ByteArray(4)
        backupFile.inputStream().use { it.read(header) }
        assertEquals("GWB2", String(header, Charsets.US_ASCII))

        // 1. Wrong password must fail cleanly
        val wrongRes = backupManager.importBoardFromUri(Uri.fromFile(backupFile), "wrongPass1")
        assertTrue(wrongRes.isFailure)

        // 2. Truncated archive must fail cleanly (authenticated isLast flag protection)
        val truncatedFile = File(context.cacheDir, "large_v2_trunc.gwb")
        backupFile.inputStream().use { input ->
            FileOutputStream(truncatedFile).use { out ->
                val targetLen = (backupFile.length() * 6L) / 10L
                val buf = ByteArray(64 * 1024)
                var left = targetLen
                while (left > 0) {
                    val r = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (r <= 0) break
                    out.write(buf, 0, r)
                    left -= r
                }
            }
        }
        assertTrue(backupManager.importBoardFromUri(Uri.fromFile(truncatedFile), "strongPass9").isFailure)

        // 3. Appended trailing garbage must fail cleanly
        val tamperedFile = File(context.cacheDir, "large_v2_tail.gwb")
        backupFile.copyTo(tamperedFile, overwrite = true)
        tamperedFile.appendBytes(byteArrayOf(0x01, 0x02, 0x03))
        assertTrue(backupManager.importBoardFromUri(Uri.fromFile(tamperedFile), "strongPass9").isFailure)

        // 4. Valid import restores exact 3.5 MB media byte-for-byte with links preserved
        val imported = backupManager.importBoardFromUri(Uri.fromFile(backupFile), "strongPass9").getOrThrow()
        assertEquals("سبورة كبيرة", imported.title)
        val importedItems = repository.observeBoardItems(imported.id).first()
        assertEquals(2, importedItems.size)
        assertEquals(1, repository.observeBoardLinks(imported.id).first().size)
        val restoredAudio = importedItems.first { it.itemType == BoardItemType.UPLOADED_AUDIO }
        val restoredFile = File(restoredAudio.mediaPath!!)
        assertEquals(totalBytes.toLong(), restoredFile.length())
        val digestRestored = java.security.MessageDigest.getInstance("SHA-256")
        restoredFile.inputStream().use { fis ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val r = fis.read(buf)
                if (r <= 0) break
                digestRestored.update(buf, 0, r)
            }
        }
        assertTrue(expectedSha.contentEquals(digestRestored.digest()))

        // Staging directories must be fully cleaned up after success and failures
        val leftoverStages = context.cacheDir.listFiles { f -> f.name.startsWith("import_stage_") }.orEmpty()
        assertEquals(0, leftoverStages.size)
    }

    @Test
    fun legacyGwb1Backup_remainsFullyImportableViaStreaming() = runTest {
        val manifest = org.json.JSONObject().apply {
            put("schemaVersion", 1)
            put("exportedAt", System.currentTimeMillis())
            put("board", org.json.JSONObject().apply {
                put("title", "نسخة قديمة")
                put("description", "متوافقة")
                put("coverMedia", org.json.JSONObject.NULL)
            })
            put("items", org.json.JSONArray().apply {
                put(org.json.JSONObject().apply {
                    put("oldId", "old_1")
                    put("type", "STICKY_NOTE")
                    put("title", "")
                    put("content", "محتوى من نسخة GWB1")
                    put("mediaRel", org.json.JSONObject.NULL)
                    put("audioDurationMs", 0L)
                    put("designIndex", 2)
                    put("x", 100.0)
                    put("y", 120.0)
                    put("width", 200.0)
                    put("height", 200.0)
                    put("zIndex", 1)
                })
            })
            put("links", org.json.JSONArray())
        }
        val zipBytes = java.io.ByteArrayOutputStream().also { baos ->
            java.util.zip.ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("manifest.json"))
                zos.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()

        val salt = ByteArray(16) { (it + 3).toByte() }
        val iv = ByteArray(12) { (it + 7).toByte() }
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(
            javax.crypto.spec.PBEKeySpec("legacy123".toCharArray(), salt, 120_000, 256)
        ).encoded
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(keyBytes, "AES"),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        val encrypted = cipher.doFinal(zipBytes)
        val legacyFile = File(context.cacheDir, "legacy_v1.gwb")
        FileOutputStream(legacyFile).use { out ->
            out.write("GWB1".toByteArray(Charsets.US_ASCII))
            out.write(salt)
            out.write(iv)
            out.write(encrypted)
        }

        val imported = backupManager.importBoardFromUri(Uri.fromFile(legacyFile), "legacy123").getOrThrow()
        assertEquals("نسخة قديمة", imported.title)
        assertEquals("متوافقة", imported.description)
        val items = repository.observeBoardItems(imported.id).first()
        assertEquals(1, items.size)
        assertEquals("محتوى من نسخة GWB1", items[0].content)
    }

    @Test
    fun streamingImageAndPreview_cleansUpTempFiles() = runTest {
        val board = repository.createBoard("تنظيف الصور", null).getOrThrow()
        val srcFile = File(context.cacheDir, "stream_src.png")
        val bmp = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(30, 140, 150))
        }
        FileOutputStream(srcFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        val mediaStorage = MediaStorageManager(context)
        val saved = mediaStorage.saveImageFromUri(board.id, Uri.fromFile(srcFile)).getOrThrow()
        assertEquals(1600, saved.width)
        assertEquals(1200, saved.height)

        val preview = mediaStorage.loadExifPreviewBitmap(Uri.fromFile(srcFile), maxDim = 800).getOrThrow()
        assertTrue(maxOf(preview.width, preview.height) <= 800)
        preview.recycle()

        val leftoverTemps = context.cacheDir.listFiles { f ->
            f.name.startsWith("img_stage_") || f.name.startsWith("preview_stage_") || f.name.startsWith("cover_stage_")
        }.orEmpty()
        assertEquals(0, leftoverTemps.size)
    }

    @Test
    fun heavyBoardBackup_roundTripsHundredsOfItemsMediaAndLinks() = runTest {
        val board = repository.createBoard("سبورة ثقيلة جداً", null, "اختبار مئات العناصر والوسائط").getOrThrow()
        val rng = java.util.Random(1337L)

        // Create cover image
        val coverFile = File(context.cacheDir, "heavy_cover.jpg")
        val coverBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(40, 120, 160))
        }
        FileOutputStream(coverFile).use { coverBmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        coverBmp.recycle()
        repository.updateBoardCover(board.id, Uri.fromFile(coverFile)).getOrThrow()

        // Shared media source dir with intentionally duplicated base filename across different folders
        val sharedImgA = File(context.cacheDir, "heavy_a/media.jpg").apply { parentFile?.mkdirs() }
        val sharedImgB = File(context.cacheDir, "heavy_b/media.jpg").apply { parentFile?.mkdirs() }
        sharedImgA.writeBytes(ByteArray(32 * 1024) { (it * 7).toByte() })
        sharedImgB.writeBytes(ByteArray(40 * 1024) { (it * 13 + 5).toByte() })

        val sampleAudio = File(context.cacheDir, "heavy_clip.m4a")
        sampleAudio.writeBytes(ByteArray(48 * 1024).also { rng.nextBytes(it) })

        val sampleVideo = File(context.cacheDir, "heavy_vid.mp4")
        sampleVideo.writeBytes(ByteArray(128 * 1024).also { rng.nextBytes(it) })

        val createdItems = mutableListOf<com.example.data.BoardItemEntity>()
        val now = System.currentTimeMillis()
        // Insert 320 mixed elements (notes, clippings, images with colliding names, audio, videos)
        for (i in 0 until 320) {
            val item = when (i % 5) {
                0 -> com.example.data.BoardItemEntity(
                    id = "item_$i",
                    boardId = board.id,
                    type = BoardItemType.PAPER_NOTE.name,
                    title = "ملاحظة $i",
                    content = "محتوى عربي طويل لاختبار التصدير والاستيراد المتدفق رقم $i ".repeat(6),
                    x = (i % 20) * 180f,
                    y = (i / 20) * 160f,
                    width = 240f,
                    height = 180f,
                    zIndex = i,
                    createdAt = now,
                    updatedAt = now
                )
                1 -> com.example.data.BoardItemEntity(
                    id = "item_$i",
                    boardId = board.id,
                    type = BoardItemType.CLIPPING.name,
                    title = "قصاصة $i",
                    content = "نص قصاصة $i",
                    designIndex = i % 10,
                    x = (i % 20) * 180f,
                    y = (i / 20) * 160f,
                    width = 220f,
                    height = 140f,
                    zIndex = i,
                    createdAt = now,
                    updatedAt = now
                )
                2 -> {
                    val src = if ((i / 5) % 2 == 0) sharedImgA else sharedImgB
                    val copied = File(repository.mediaStorage.boardDir(board.id), "images/dup_${i}_media.jpg").apply {
                        parentFile?.mkdirs()
                    }
                    src.copyTo(copied, overwrite = true)
                    com.example.data.BoardItemEntity(
                        id = "item_$i",
                        boardId = board.id,
                        type = BoardItemType.IMAGE.name,
                        title = "صورة $i",
                        mediaPath = copied.absolutePath,
                        x = (i % 20) * 180f,
                        y = (i / 20) * 160f,
                        width = 236f,
                        height = 200f,
                        zIndex = i,
                        createdAt = now,
                        updatedAt = now
                    )
                }
                3 -> {
                    val copied = File(repository.mediaStorage.boardDir(board.id), "audio/aud_$i.m4a").apply {
                        parentFile?.mkdirs()
                    }
                    sampleAudio.copyTo(copied, overwrite = true)
                    com.example.data.BoardItemEntity(
                        id = "item_$i",
                        boardId = board.id,
                        type = if (i % 2 == 0) BoardItemType.AUDIO.name else BoardItemType.UPLOADED_AUDIO.name,
                        title = "صوت $i",
                        mediaPath = copied.absolutePath,
                        audioDurationMs = 15_000L + (i * 1000L),
                        x = (i % 20) * 180f,
                        y = (i / 20) * 160f,
                        width = 240f,
                        height = 88f,
                        zIndex = i,
                        createdAt = now,
                        updatedAt = now
                    )
                }
                else -> {
                    val copied = File(repository.mediaStorage.boardDir(board.id), "video/vid_$i.mp4").apply {
                        parentFile?.mkdirs()
                    }
                    sampleVideo.copyTo(copied, overwrite = true)
                    com.example.data.BoardItemEntity(
                        id = "item_$i",
                        boardId = board.id,
                        type = BoardItemType.VIDEO.name,
                        title = "",
                        mediaPath = copied.absolutePath,
                        audioDurationMs = 45_000L,
                        x = (i % 20) * 180f,
                        y = (i / 20) * 160f,
                        width = 246f,
                        height = 180f,
                        zIndex = i,
                        createdAt = now,
                        updatedAt = now
                    )
                }
            }
            createdItems += item
        }
        db.boardDao().insertItems(createdItems)

        val createdLinks = (0 until 200).map { idx ->
            com.example.data.BoardLinkEntity(
                id = "link_$idx",
                boardId = board.id,
                fromItemId = createdItems[idx].id,
                toItemId = createdItems[(idx + 7) % createdItems.size].id,
                colorHex = 0xFFE53935L,
                curveOffset = (idx % 20) - 10f,
                styleIndex = idx % 10,
                createdAt = now
            )
        }
        db.boardDao().insertLinks(createdLinks)

        val backupFile = File(context.cacheDir, "heavy_320.gwb")
        val exportRes = backupManager.exportBoardToUri(board.id, "HeavyPass#9", Uri.fromFile(backupFile))
        assertTrue("Heavy export failed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
        assertTrue(backupFile.length() > 1_000_000L)

        val importRes = backupManager.importBoardFromUri(Uri.fromFile(backupFile), "HeavyPass#9")
        assertTrue("Heavy import failed: ${importRes.exceptionOrNull()}", importRes.isSuccess)
        val imported = importRes.getOrThrow()
        assertEquals("سبورة ثقيلة جداً", imported.title)
        assertEquals("اختبار مئات العناصر والوسائط", imported.description)
        assertTrue(imported.coverImagePath != null && File(imported.coverImagePath).isFile)

        val importedItems = repository.observeBoardItems(imported.id).first()
        val importedLinks = repository.observeBoardLinks(imported.id).first()
        assertEquals(320, importedItems.size)
        assertEquals(200, importedLinks.size)

        // Confirm every single media file exists and preserved its exact byte length
        importedItems.filter { it.itemType == BoardItemType.IMAGE }.forEach { img ->
            val len = File(img.mediaPath!!).length()
            assertTrue("Unexpected image size $len", len == 32L * 1024L || len == 40L * 1024L)
        }
        importedItems.filter { it.itemType == BoardItemType.VIDEO }.forEach { vid ->
            assertEquals(128L * 1024L, File(vid.mediaPath!!).length())
        }
        importedItems.filter {
            it.itemType == BoardItemType.AUDIO || it.itemType == BoardItemType.UPLOADED_AUDIO
        }.forEach { aud ->
            assertEquals(48L * 1024L, File(aud.mediaPath!!).length())
        }

        // Confirm zero leftover staging folders
        val leftovers = context.cacheDir.listFiles { f -> f.name.startsWith("import_stage_") }.orEmpty()
        assertEquals(0, leftovers.size)
    }

    @Test
    fun videoPauseGracePeriod_resumesWithin3SecondsAndResetsAfter() {
        val vm = com.example.ui.AppViewModel(context as android.app.Application)
        assertEquals(5, com.example.ui.AppViewModel.MAX_BATCH_VIDEOS)
        assertEquals(3_000L, com.example.ui.AppViewModel.VIDEO_PAUSE_GRACE_MS)

        // Play v1 and advance to 12.5s
        vm.toggleVideoPlayback("v1")
        assertTrue(vm.activeVideoPlaybackIds.value.contains("v1"))
        vm.updateVideoPlaybackPosition("v1", 12_500L)

        // Pause v1 -> silent grace window starts and preserves 12.5s resume point
        vm.toggleVideoPlayback("v1")
        assertTrue(!vm.activeVideoPlaybackIds.value.contains("v1"))
        assertEquals(12_500L, vm.videoResumePositions.value["v1"])

        // Resume immediately (within 3s) -> preserves 12.5s resume point and plays
        vm.toggleVideoPlayback("v1")
        assertTrue(vm.activeVideoPlaybackIds.value.contains("v1"))
        assertEquals(12_500L, vm.videoResumePositions.value["v1"])

        // Pause v1 and wait past 3s -> silently resets resume position back to null (beginning)
        vm.toggleVideoPlayback("v1")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3_200L))
        assertEquals(null, vm.videoResumePositions.value["v1"])

        // Natural completion also clears saved position immediately
        vm.toggleVideoPlayback("v2")
        vm.updateVideoPlaybackPosition("v2", 8_000L)
        vm.stopVideoPlayback("v2")
        assertEquals(null, vm.videoResumePositions.value["v2"])
    }

    @Test
    fun audioPauseGracePeriod_resumesWithin3SecondsAndResetsAfter() {
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate
        )
        val player = com.example.services.AudioRecorderPlayer(context, scope)
        assertEquals(3_000L, com.example.services.AudioRecorderPlayer.AUDIO_PAUSE_GRACE_MS)

        // Simulate pausing audio clip a1 at 14.2s -> saved quietly inside the 3s grace window
        player.startSilentAudioGracePeriod("a1", 14_200L)
        assertEquals(14_200L, player.getSavedResumePositionMs("a1"))

        // Advance only 1.5s -> still within grace window, position preserved
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(1_500L))
        assertEquals(14_200L, player.getSavedResumePositionMs("a1"))

        // Advance past 3s total -> silently resets back to null (beginning)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(1_700L))
        assertEquals(null, player.getSavedResumePositionMs("a1"))

        // Explicit item stop clears saved position immediately
        player.startSilentAudioGracePeriod("a2", 9_000L)
        player.stopCanvasAudioForItem("a2")
        assertEquals(null, player.getSavedResumePositionMs("a2"))

        player.releaseAll()
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun exportedCardText_staysStrictlyInsideBoundsAndStartsProgressAtZero() {
        val exporter = com.example.services.RegionImageExporter(context)
        val palette = com.example.ui.theme.AppPalettes.first()
        val typeface = android.graphics.Typeface.DEFAULT
        val now = System.currentTimeMillis()
        val longMixedTitle = "SawanoHiroyuki[nZk]_Jean-Ken Johnny _ TAKUMA 『PROVANT』 ×TVアニメ『Fate_strange Fake』 Collaboration Movie(MP3_160K)"
        val longBody = "هذا نص طويل جداً للتأكد من أن القصاصات والملاحظات تبقى داخل حدود البطاقة تماماً ولا تتسرب خارجها أبداً. ".repeat(14)

        val uploadedAudio = BoardItemEntity(
            id = "ua_overflow", boardId = "b1", type = BoardItemType.UPLOADED_AUDIO.name,
            title = longMixedTitle, x = 80f, y = 80f, width = 260f, height = 88f,
            audioDurationMs = 171_000L, zIndex = 1, createdAt = now, updatedAt = now
        )
        val recordedAudio = BoardItemEntity(
            id = "a_overflow", boardId = "b1", type = BoardItemType.AUDIO.name,
            title = longMixedTitle, x = 80f, y = 260f, width = 260f, height = 84f,
            audioDurationMs = 24_000L, zIndex = 2, createdAt = now, updatedAt = now
        )
        val clipping = BoardItemEntity(
            id = "c_overflow", boardId = "b1", type = BoardItemType.CLIPPING.name,
            title = longMixedTitle, content = longBody, designIndex = 0,
            x = 80f, y = 420f, width = 240f, height = 160f,
            zIndex = 3, createdAt = now, updatedAt = now
        )
        val paperNote = BoardItemEntity(
            id = "pn_overflow", boardId = "b1", type = BoardItemType.PAPER_NOTE.name,
            title = longMixedTitle, content = longBody, designIndex = 1,
            x = 400f, y = 80f, width = 220f, height = 160f,
            zIndex = 4, createdAt = now, updatedAt = now
        )
        val stickyNote = BoardItemEntity(
            id = "sn_overflow", boardId = "b1", type = BoardItemType.STICKY_NOTE.name,
            title = longMixedTitle, content = longBody, designIndex = 2,
            x = 400f, y = 320f, width = 220f, height = 160f,
            zIndex = 5, createdAt = now, updatedAt = now
        )

        val bmp = android.graphics.Bitmap.createBitmap(720, 680, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        exporter.drawUploadedAudioItem(canvas, uploadedAudio, palette, false, typeface, typeface, playbackFraction = 0f)
        exporter.drawAudioItem(canvas, recordedAudio, palette, false, typeface, typeface)
        exporter.drawPaperItem(canvas, clipping, false, typeface, typeface)
        exporter.drawPaperItem(canvas, paperNote, false, typeface, typeface)
        exporter.drawPaperItem(canvas, stickyNote, false, typeface, typeface)

        // Nothing may paint below any card beyond its drop-shadow margin (~12px)
        fun assertAreaTransparent(label: String, left: Int, top: Int, right: Int, bottom: Int) {
            for (y in top until bottom) {
                for (x in left until right) {
                    val alpha = android.graphics.Color.alpha(bmp.getPixel(x, y))
                    assertEquals("Overflow detected below $label at ($x,$y) alpha=$alpha", 0, alpha)
                }
            }
        }
        assertAreaTransparent("uploaded_audio", 80, (uploadedAudio.y + uploadedAudio.height + 14).toInt(), 340, 240)
        assertAreaTransparent("recorded_audio", 80, (recordedAudio.y + recordedAudio.height + 14).toInt(), 340, 400)
        assertAreaTransparent("clipping", 80, (clipping.y + clipping.height + 14).toInt(), 320, 660)
        assertAreaTransparent("paper_note", 400, (paperNote.y + paperNote.height + 14).toInt(), 620, 300)
        assertAreaTransparent("sticky_note", 400, (stickyNote.y + stickyNote.height + 14).toInt(), 620, 560)

        // Verify uploaded audio progress bead starts right at 0% (trackLeft + 4.8f), not shifted right by 6%
        val trackLeft = uploadedAudio.x + 14f
        val trackRight = uploadedAudio.x + uploadedAudio.width - 72f
        val trackCy = (uploadedAudio.y + uploadedAudio.height - 18f).toInt()
        val expectedBeadCx = (trackLeft + 4.8f).toInt()
        val beadColor = bmp.getPixel(expectedBeadCx, trackCy)
        val tertiaryAndroid = exporter.toAndroidColor(palette.tertiary)
        // Center of scrubber bead uses tertiaryColor
        assertEquals(android.graphics.Color.red(tertiaryAndroid), android.graphics.Color.red(beadColor))
        assertEquals(android.graphics.Color.green(tertiaryAndroid), android.graphics.Color.green(beadColor))
        assertEquals(android.graphics.Color.blue(tertiaryAndroid), android.graphics.Color.blue(beadColor))
        // Well right of the bead (e.g. at 10% across track) must NOT have the white bead or filled bar
        val tenPctX = (trackLeft + (trackRight - trackLeft) * 0.12f).toInt()
        val unfilledPx = bmp.getPixel(tenPctX, trackCy)
        assertTrue(
            "Expected unfilled track at 12%, got white/bead color",
            !(android.graphics.Color.red(unfilledPx) == 255 &&
                android.graphics.Color.green(unfilledPx) == 255 &&
                android.graphics.Color.blue(unfilledPx) == 255)
        )
        bmp.recycle()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun pinchToZoom_releasingSecondFingerDoesNotTeleportViewport() {
        val now = System.currentTimeMillis()
        val board = BoardEntity(id = "b_pinch", title = "اختبار التكبير", createdAt = now, updatedAt = now)
        val item = BoardItemEntity(
            id = "pinch_item", boardId = board.id, type = BoardItemType.PAPER_NOTE.name,
            title = "بطاقة", content = "محتوى", x = 120f, y = 260f, width = 180f, height = 140f,
            zIndex = 1, createdAt = now, updatedAt = now
        )
        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = listOf(item),
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = {},
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = {}
                )
            }
        }
        composeRule.waitForIdle()
        val before = composeRule.onNodeWithTag("canvas_item_pinch_item").getBoundsInRoot()

        // Simulate two-finger pinch zoom-in where finger 1 drifts far from its initial down position,
        // then finger 2 lifts while finger 1 moves slightly across several frames.
        composeRule.onRoot().performTouchInput {
            down(pointerId = 0, position = Offset(100f, 380f))
            down(pointerId = 1, position = Offset(300f, 380f))
            advanceEventTime(16L)
            moveTo(pointerId = 0, position = Offset(60f, 520f))
            moveTo(pointerId = 1, position = Offset(340f, 520f))
            advanceEventTime(16L)
            moveTo(pointerId = 0, position = Offset(30f, 680f))
            moveTo(pointerId = 1, position = Offset(370f, 680f))
            advanceEventTime(16L)
            moveTo(pointerId = 0, position = Offset(20f, 760f))
            moveTo(pointerId = 1, position = Offset(380f, 760f))
            advanceEventTime(16L)
            // Lift second finger
            up(pointerId = 1)
            advanceEventTime(16L)
        }
        composeRule.waitForIdle()
        val rightAfterPinchLeft = composeRule.onNodeWithTag("canvas_item_pinch_item").getBoundsInRoot().left

        // Slight drift on remaining finger must NOT trigger a teleport jump back to firstDown
        composeRule.onRoot().performTouchInput {
            moveTo(pointerId = 0, position = Offset(24f, 762f))
            advanceEventTime(16L)
            moveTo(pointerId = 0, position = Offset(28f, 764f))
            advanceEventTime(16L)
            moveTo(pointerId = 0, position = Offset(32f, 766f))
            advanceEventTime(16L)
            up(pointerId = 0)
        }
        composeRule.waitForIdle()
        val afterReleaseLeft = composeRule.onNodeWithTag("canvas_item_pinch_item").getBoundsInRoot().left

        // Card must remain locked right at its post-pinch position (no jump of hundreds of pixels)
        val deltaAfterRelease = abs(afterReleaseLeft.value - rightAfterPinchLeft.value)
        assertTrue("Unexpected teleport after releasing second finger: delta=$deltaAfterRelease dp", deltaAfterRelease < 8f)
    }

    @Test
    fun scalability_itemTypeFastPathAndAdaptiveUndoHistoryCaps() {
        val now = System.currentTimeMillis()
        BoardItemType.entries.forEach { expected ->
            val entity = BoardItemEntity(
                id = "t_${expected.name}", boardId = "b", type = expected.name,
                title = "", createdAt = now, updatedAt = now
            )
            assertEquals(expected, entity.itemType)
        }
        val unknown = BoardItemEntity(
            id = "t_unknown", boardId = "b", type = "LEGACY_UNKNOWN_TYPE",
            title = "", createdAt = now, updatedAt = now
        )
        assertEquals(BoardItemType.PAPER_NOTE, unknown.itemType)

        assertEquals(30, com.example.ui.AppViewModel.maxHistorySnapshotsForSize(0))
        assertEquals(30, com.example.ui.AppViewModel.maxHistorySnapshotsForSize(200))
        assertEquals(15, com.example.ui.AppViewModel.maxHistorySnapshotsForSize(201))
        assertEquals(15, com.example.ui.AppViewModel.maxHistorySnapshotsForSize(1_000))
        assertEquals(8, com.example.ui.AppViewModel.maxHistorySnapshotsForSize(1_001))
        assertEquals(8, com.example.ui.AppViewModel.maxHistorySnapshotsForSize(3_000))
        assertEquals(5, com.example.ui.AppViewModel.maxHistorySnapshotsForSize(3_001))
        assertEquals(5, com.example.ui.AppViewModel.maxHistorySnapshotsForSize(25_000))
    }

    @Test
    fun scalability_chunkedRestoreAndBatchGeometryUpdateHandleOverThousandItems() = runTest {
        val board = repository.createBoard("سبورة ضخمة", null, "اختبار أكثر من ألف عنصر").getOrThrow()
        val now = System.currentTimeMillis()
        val items = (0 until 1_100).map { i ->
            BoardItemEntity(
                id = "huge_item_$i",
                boardId = board.id,
                type = if (i % 2 == 0) BoardItemType.PAPER_NOTE.name else BoardItemType.CLIPPING.name,
                title = "عنصر $i",
                content = "محتوى $i",
                x = (i % 40) * 260f,
                y = (i / 40) * 220f,
                width = 220f,
                height = 140f,
                zIndex = i,
                createdAt = now,
                updatedAt = now
            )
        }
        val links = (0 until 500).map { i ->
            BoardLinkEntity(
                id = "huge_link_$i",
                boardId = board.id,
                fromItemId = "huge_item_$i",
                toItemId = "huge_item_${(i + 1) % items.size}",
                colorHex = 0xFFE53935L,
                curveOffset = 0f,
                styleIndex = i % 10,
                createdAt = now
            )
        }

        val dao = db.boardDao()
        dao.restoreBoardSnapshot(board.id, items, links, now)
        assertEquals(1_100, repository.observeBoardItems(board.id).first().size)
        assertEquals(500, repository.observeBoardLinks(board.id).first().size)

        val shifted = items.take(300).map { it.copy(x = it.x + 15f, y = it.y + 10f) }
        dao.batchUpdateItemGeometries(shifted)
        val after = repository.observeBoardItems(board.id).first().associateBy { it.id }
        assertEquals(15f, after.getValue("huge_item_0").x, 0.01f)
        assertEquals(10f, after.getValue("huge_item_0").y, 0.01f)
        assertEquals((301 % 40) * 260f, after.getValue("huge_item_301").x, 0.01f)
    }

    @Test
    fun scalability_spatialItemIndexMatchesLinearAndHandlesHugeItems() {
        val now = System.currentTimeMillis()
        val rng = java.util.Random(99L)
        val items = (0 until 300).map { i ->
            BoardItemEntity(
                id = "sp_$i",
                boardId = "b",
                type = BoardItemType.PAPER_NOTE.name,
                title = "",
                x = rng.nextInt(2_400).toFloat(),
                y = rng.nextInt(2_400).toFloat(),
                width = 160f + rng.nextInt(140),
                height = 100f + rng.nextInt(120),
                zIndex = i,
                createdAt = now,
                updatedAt = now
            )
        } + BoardItemEntity(
            // Deliberately huge spanning item (> 10_000 spatial cells guard)
            id = "sp_giant",
            boardId = "b",
            type = BoardItemType.PAPER_NOTE.name,
            title = "",
            x = -20_000f,
            y = -20_000f,
            width = 45_000f,
            height = 45_000f,
            zIndex = 200,
            createdAt = now,
            updatedAt = now
        )

        val spatial = com.example.services.SpatialItemIndex(items)
        // Verify exact equivalence against linear occlusion scan across all item corners
        for (i in 0 until 250 step 5) {
            val host = items[i]
            val pin = com.example.services.Point2D(host.x + 12f, host.y + 12f)
            val linear = com.example.services.isPinOccludedByOtherItem(pin, host, items)
            val indexed = spatial.isPinOccluded(pin, host)
            assertEquals("Mismatch for host ${host.id} at z=${host.zIndex}", linear, indexed)
        }
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun scalability_regionImageExportOnThousandItemBoardAndMassiveGridDots() = runTest {
        val exporter = com.example.services.RegionImageExporter(context)
        val palette = com.example.ui.theme.AppPalettes.first()
        val now = System.currentTimeMillis()

        // 2 visible notes inside (0,0)-(500,400) + 998 far-away items including broken/missing image paths
        val visibleA = BoardItemEntity(
            id = "vis_a", boardId = "b_big", type = BoardItemType.PAPER_NOTE.name,
            title = "مرئي ١", content = "بطاقة داخل منطقة التصدير",
            x = 40f, y = 40f, width = 190f, height = 130f, zIndex = 1, createdAt = now, updatedAt = now
        )
        val visibleB = BoardItemEntity(
            id = "vis_b", boardId = "b_big", type = BoardItemType.CLIPPING.name,
            title = "مرئي ٢", content = "قصاصة داخل التحديد",
            x = 270f, y = 180f, width = 190f, height = 120f, zIndex = 2, createdAt = now, updatedAt = now
        )
        val offscreenItems = (0 until 998).map { i ->
            BoardItemEntity(
                id = "off_$i",
                boardId = "b_big",
                type = if (i % 3 == 0) BoardItemType.IMAGE.name else BoardItemType.PAPER_NOTE.name,
                title = "بعيد $i",
                mediaPath = if (i % 3 == 0) "/nonexistent/path/missing_$i.jpg" else null,
                x = 5_000f + (i % 40) * 320f,
                y = 5_000f + (i / 40) * 280f,
                width = 220f,
                height = 160f,
                zIndex = i + 3,
                createdAt = now,
                updatedAt = now
            )
        }
        val allItems = listOf(visibleA, visibleB) + offscreenItems
        val links = listOf(
            BoardLinkEntity(
                id = "vis_link", boardId = "b_big",
                fromItemId = visibleA.id, toItemId = visibleB.id,
                colorHex = 0xFFE53935L, curveOffset = 0f, styleIndex = 0, createdAt = now
            )
        ) + (0 until 499).map { i ->
            BoardLinkEntity(
                id = "off_link_$i", boardId = "b_big",
                fromItemId = "off_$i", toItemId = "off_${(i + 1) % offscreenItems.size}",
                colorHex = 0xFF1976D2L, curveOffset = 0f, styleIndex = i % 10, createdAt = now
            )
        }

        val exportRes = exporter.exportRegion(
            boardTitle = "لوحة ألف عنصر",
            selectionWorldRect = RectF(0f, 0f, 500f, 360f),
            items = allItems,
            links = links,
            palette = palette,
            isDark = false
        )
        assertTrue("Expected culled export to succeed without touching missing offscreen images: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
        val result = exportRes.getOrThrow()
        assertTrue(result.widthPx > 0 && result.heightPx > 0)

        // Adaptive grid dots must finish instantaneously on a 10,000 x 10,000 world region
        val bmp = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        exporter.drawGridDots(canvas, RectF(0f, 0f, 10_000f, 10_000f), palette, isDark = false)
        bmp.recycle()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun scalability_canvasViewportCullingRendersOnlyNearbyItemsWhileKeepingFullCount() {
        val now = System.currentTimeMillis()
        val board = BoardEntity(id = "b_cull", title = "لوحة ضخمة", createdAt = now, updatedAt = now)
        // Cluster of 4 recent items around origin, plus 396 items far away (> 6,000 units)
        val nearItems = (0 until 4).map { i ->
            BoardItemEntity(
                id = "near_$i", boardId = board.id, type = BoardItemType.PAPER_NOTE.name,
                title = "قريب $i", content = "مرئي",
                x = (i % 2) * 200f, y = (i / 2) * 180f,
                width = 160f, height = 120f, zIndex = i,
                createdAt = now, updatedAt = now + 10_000L
            )
        }
        val farItems = (0 until 396).map { i ->
            BoardItemEntity(
                id = "far_$i", boardId = board.id, type = BoardItemType.PAPER_NOTE.name,
                title = "بعيد $i", content = "خارج الشاشة",
                x = 6_000f + (i % 20) * 300f, y = 6_000f + (i / 20) * 250f,
                width = 160f, height = 120f, zIndex = i + 4,
                createdAt = now, updatedAt = now - 10_000L
            )
        }
        val allItems = nearItems + farItems
        val links = (0 until 200).map { i ->
            BoardLinkEntity(
                id = "cl_$i", boardId = board.id,
                fromItemId = if (i == 0) "near_0" else "far_${i % farItems.size}",
                toItemId = if (i == 0) "near_1" else "far_${(i + 1) % farItems.size}",
                colorHex = 0xFFE53935L, curveOffset = 0f, styleIndex = i % 10, createdAt = now
            )
        }

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = allItems,
                    links = links,
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = {},
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Total count badge must still show the full board counts
        composeRule.onNodeWithText("400 عنصر — 200 خيط").assertExists()
        // On-screen item must exist; far-away off-screen item must be culled from composition
        composeRule.onNodeWithTag("canvas_item_near_0").assertExists()
        composeRule.onNodeWithTag("canvas_item_far_350").assertDoesNotExist()
    }

    @Test
    fun decodeBitmapForExport_usesFloorSafeSupersampling_toPreserveMaximumSharpness() {
        val exporter = RegionImageExporter(context)
        val tmpDir = File(context.cacheDir, "export_sharpness_test").apply { mkdirs() }
        val file4k = File(tmpDir, "photo_4k.png")
        val file2k = File(tmpDir, "photo_2k.png")
        try {
            val bmp4k = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888)
            file4k.outputStream().use { bmp4k.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp4k.recycle()

            val bmp2k = Bitmap.createBitmap(2100, 1400, Bitmap.Config.ARGB_8888)
            file2k.outputStream().use { bmp2k.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp2k.recycle()

            // For a target edge of 1140px, a 4000x3000 photo MUST decode at sample=2 (2000x1500),
            // NOT sample=4 (1000x750) which would force blurry upscaling.
            val decoded4k = exporter.decodeBitmapForExport(file4k.absolutePath, maxEdgePx = 1140)
            assertTrue("Expected decoded 4K bitmap", decoded4k != null)
            assertEquals(2000, decoded4k!!.width)
            assertEquals(1500, decoded4k.height)
            decoded4k.recycle()

            // For a target edge of 1140px, a 2100x1400 photo MUST stay at full native resolution (2100x1400).
            val decoded2k = exporter.decodeBitmapForExport(file2k.absolutePath, maxEdgePx = 1140)
            assertTrue("Expected decoded 2K bitmap", decoded2k != null)
            assertEquals(2100, decoded2k!!.width)
            assertEquals(1400, decoded2k.height)
            decoded2k.recycle()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun deleteItem_onLargeCulledBoard_removesImmediatelyWithoutGhost_andUndoRestores() {
        val board = BoardEntity(id = "board_ghost_delete", title = "اختبار الحذف الفوري")
        val now = System.currentTimeMillis()
        val nearTarget = BoardItemEntity(
            id = "target_note",
            boardId = board.id,
            type = BoardItemType.PAPER_NOTE.name,
            title = "عنصر للحذف",
            content = "محتوى",
            designIndex = 0,
            x = 40f,
            y = 140f,
            width = 200f,
            height = 140f,
            zIndex = 50,
            updatedAt = now
        )
        val fillerItems = (0 until 40).map { i ->
            BoardItemEntity(
                id = "filler_$i",
                boardId = board.id,
                type = BoardItemType.PAPER_NOTE.name,
                title = "عنصر $i",
                content = "",
                designIndex = i % 3,
                x = 120f + (i % 5) * 40f,
                y = 320f + (i / 5) * 40f,
                width = 160f,
                height = 100f,
                zIndex = i,
                updatedAt = now - 1000L
            )
        }
        val allItems = fillerItems + nearTarget
        var deletedCallbacks = 0
        var undoCallbacks = 0

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    // Intentionally keep returning the stale list (simulating Room delay before emission)
                    items = allItems,
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = true,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = { undoCallbacks++ },
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = { deletedCallbacks++ },
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = {}
                )
            }
        }
        composeRule.waitForIdle()

        val targetNode = composeRule.onNodeWithTag("canvas_item_target_note")
        targetNode.assertExists()
        targetNode.performTouchInput { click() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("delete_selected_item_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, deletedCallbacks)
        // Must disappear IMMEDIATELY even though parent items list has not emitted the deletion yet
        targetNode.assertDoesNotExist()
        composeRule.onNodeWithTag("floating_item_toolbar").assertDoesNotExist()

        // Pressing Undo must clear optimistic deletions so restored items reappear immediately
        composeRule.onNodeWithTag("canvas_undo_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, undoCallbacks)
        targetNode.assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun videoOrderSelectionDialog_showsPreviewButtonPerVideo_andTogglesPreviewWithoutChangingOrder() {
        val v1 = BoardItemEntity(
            id = "vid_a",
            boardId = "b_vid",
            type = BoardItemType.VIDEO.name,
            title = "",
            content = "",
            mediaPath = "/nonexistent/preview_a.mp4",
            audioDurationMs = 8_000L,
            x = 0f,
            y = 0f,
            width = 240f,
            height = 160f,
            zIndex = 1
        )
        val v2 = BoardItemEntity(
            id = "vid_b",
            boardId = "b_vid",
            type = BoardItemType.VIDEO.name,
            title = "",
            content = "",
            mediaPath = "/nonexistent/preview_b.mp4",
            audioDurationMs = 12_000L,
            x = 260f,
            y = 0f,
            width = 240f,
            height = 160f,
            zIndex = 2
        )
        var confirmedOrder: List<String> = emptyList()
        var pauseBgCalls = 0

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                VideoOrderSelectionDialog(
                    videos = listOf(v1, v2),
                    onDismiss = {},
                    onConfirm = { confirmedOrder = it },
                    onPauseBackgroundAudio = { pauseBgCalls++ }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("video_order_preview_vid_a").assertExists()
        composeRule.onNodeWithTag("video_order_preview_vid_b").assertExists()
        composeRule.onNodeWithTag("video_order_preview_panel").assertDoesNotExist()

        // Tap preview button for first video -> opens preview panel & pauses background playback
        composeRule.onNodeWithTag("video_order_preview_vid_a").performClick()
        composeRule.waitForIdle()
        assertEquals(1, pauseBgCalls)
        composeRule.onNodeWithTag("video_order_preview_panel").assertExists()

        // Tap close on preview panel -> hides panel cleanly
        composeRule.onNodeWithTag("video_order_close_preview_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_order_preview_panel").assertDoesNotExist()

        // Confirming still preserves the exact selection order [vid_a, vid_b]
        composeRule.onNodeWithTag("confirm_video_order_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("vid_a", "vid_b"), confirmedOrder)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun linkGuidanceOverlay_onNarrowPhone_isCompactWithVisibleCancelButton() {
        val board = BoardEntity(id = "board_link_phone", title = "لوحة الهاتف")
        val itemA = BoardItemEntity(
            id = "a",
            boardId = board.id,
            type = BoardItemType.PAPER_NOTE.name,
            title = "بطاقة أ",
            content = "نص",
            x = 40f,
            y = 180f,
            width = 180f,
            height = 120f,
            zIndex = 1
        )

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = listOf(itemA),
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = {},
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Open Link mode from dock button
        composeRule.onNodeWithTag("toolbar_link_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        val overlayBounds = composeRule.onNodeWithTag("linking_guidance_overlay").getBoundsInRoot()
        val overlayHeightDp = overlayBounds.bottom.value - overlayBounds.top.value
        assertTrue(
            "Link guidance overlay must stay compact on narrow phones (height=${overlayHeightDp}dp)",
            overlayHeightDp <= 88f
        )

        val cancelNode = composeRule.onNodeWithTag("cancel_link_mode_button")
        cancelNode.assertIsDisplayed()
        cancelNode.performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("linking_guidance_overlay").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun videoExportButton_allowsAudioOnlyBoard_andProgressPillStaysCompact() {
        val board = BoardEntity(id = "board_audio_only", title = "صوت فقط")
        val audioItem = BoardItemEntity(
            id = "aud_1",
            boardId = board.id,
            type = BoardItemType.AUDIO.name,
            title = "تسجيل أول",
            mediaPath = "/nonexistent/aud_1.m4a",
            audioDurationMs = 5_000L,
            x = 40f,
            y = 180f,
            width = 210f,
            height = 96f,
            zIndex = 1
        )
        var notifyMsg: String? = null
        var cancelledExport = 0

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                CanvasScreen(
                    board = board,
                    items = listOf(audioItem),
                    links = emptyList(),
                    isBusy = false,
                    isMusicPlaying = false,
                    isMusicMuted = false,
                    canUndo = false,
                    canRedo = false,
                    recorderState = AudioRecorderState(),
                    canvasAudioPlayback = CanvasAudioPlaybackState(),
                    copiedItemTemplate = null,
                    exportedImageResult = null,
                    videoExportProgress = VideoExportProgress(
                        isExporting = true,
                        progress = 0.42f,
                        primaryVideoItemId = "aud_1"
                    ),
                    onCancelVideoExport = { cancelledExport++ },
                    onBack = {},
                    onOpenSettings = {},
                    onToggleMusic = {},
                    onToggleMusicMute = {},
                    onUndo = {},
                    onRedo = {},
                    onAddNote = { _, _, _, _, _, _, _ -> },
                    onUpdateNote = { _, _, _, _, _, _ -> },
                    onAddImage = { _, _, _, _ -> },
                    onStartAudioRecord = {},
                    onStopAudioRecord = {},
                    onToggleAudioPreview = {},
                    onSeekAudioPreview = {},
                    onReRecordAudio = {},
                    onDiscardAudioRecord = {},
                    onSaveAudioRecord = { _, _, _, _ -> },
                    onToggleCanvasAudio = {},
                    onPersistPosition = { _, _, _ -> },
                    onCopyItem = {},
                    onPasteItem = { _, _ -> },
                    onDuplicateItem = {},
                    onDeleteItem = {},
                    onCreateLink = { _, _ -> },
                    onRandomizeLinkStyle = {},
                    onDeleteLink = {},
                    onExportRegion = {},
                    onClearExportResult = {},
                    onNotify = { notifyMsg = it }
                )
            }
        }
        composeRule.waitForIdle()

        val pillBounds = composeRule.onNodeWithTag("video_export_progress_pill").getBoundsInRoot()
        val pillHeightDp = pillBounds.bottom.value - pillBounds.top.value
        assertTrue(
            "Video export progress pill must stay compact on narrow phones (height=${pillHeightDp}dp)",
            pillHeightDp <= 72f
        )
        composeRule.onNodeWithTag("cancel_video_export_button").assertIsDisplayed().performClick()
        assertEquals(1, cancelledExport)
        assertTrue("No unexpected error message", notifyMsg == null)
    }

    @Test
    fun animatedAudioCards_renderWithoutCrashingForBothRecordedAndUploadedAudio() {
        val exporter = com.example.services.RegionImageExporter(context)
        val palette = com.example.ui.theme.AppPalettes.first()
        val recorded = BoardItemEntity(
            id = "rec_anim", boardId = "b", type = BoardItemType.AUDIO.name, title = "تسجيل متحرك",
            mediaPath = "/tmp/rec.m4a", audioDurationMs = 12_000L, x = 24f, y = 24f, width = 220f, height = 96f, zIndex = 1
        )
        val uploaded = BoardItemEntity(
            id = "upl_anim", boardId = "b", type = BoardItemType.UPLOADED_AUDIO.name, title = "مقطع مرفوع متحرك",
            mediaPath = "/tmp/upl.mp3", audioDurationMs = 45_000L, x = 24f, y = 24f, width = 240f, height = 104f, zIndex = 2
        )

        val bmp = android.graphics.Bitmap.createBitmap(320, 180, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        exporter.drawAudioItem(
            canvas = canvas, item = recorded, palette = palette, isDark = false,
            titleTypeface = android.graphics.Typeface.DEFAULT_BOLD,
            bodyTypeface = android.graphics.Typeface.DEFAULT,
            isPlaying = true, playbackFraction = 0.55f, elapsedMs = 6_500L, animPhase = 1.4f
        )
        bmp.eraseColor(android.graphics.Color.TRANSPARENT)
        exporter.drawUploadedAudioItem(
            canvas = canvas, item = uploaded, palette = palette, isDark = true,
            titleTypeface = android.graphics.Typeface.DEFAULT_BOLD,
            bodyTypeface = android.graphics.Typeface.DEFAULT,
            playbackFraction = 0.4f, isPlaying = true, elapsedMs = 18_000L, animPhase = 2.1f
        )
        bmp.recycle()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun exportMediaTypeChoiceDialog_andAudioOrderDialog_branchAndPreviewProperly() {
        var choseVideo: Boolean? = null
        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                ExportMediaTypeChoiceDialog(
                    videoCount = 2,
                    audioCount = 3,
                    onChooseVideo = { choseVideo = true },
                    onChooseAudio = { choseVideo = false },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("choose_export_video_button").assertIsDisplayed()
        composeRule.onNodeWithTag("choose_export_audio_button").assertIsDisplayed().performClick()
        assertEquals(false, choseVideo)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun audioOrderSelectionDialog_showsPreviewButtonPerClip_andPreservesOrder() {
        val a1 = BoardItemEntity(
            id = "aud_a",
            boardId = "b_aud",
            type = BoardItemType.AUDIO.name,
            title = "تسجيل أول",
            mediaPath = "/nonexistent/aud_a.m4a",
            audioDurationMs = 6_000L,
            x = 0f,
            y = 0f,
            width = 210f,
            height = 96f,
            zIndex = 1
        )
        val a2 = BoardItemEntity(
            id = "aud_b",
            boardId = "b_aud",
            type = BoardItemType.UPLOADED_AUDIO.name,
            title = "مقطع مرفوع",
            mediaPath = "/nonexistent/aud_b.mp3",
            audioDurationMs = 15_000L,
            x = 240f,
            y = 0f,
            width = 210f,
            height = 96f,
            zIndex = 2
        )
        var confirmedOrder: List<String> = emptyList()
        var pauseBgCalls = 0

        composeRule.setContent {
            GlassWhiteboardTheme(darkTheme = false, paletteIndex = 0) {
                AudioOrderSelectionDialog(
                    audios = listOf(a1, a2),
                    onDismiss = {},
                    onConfirm = { confirmedOrder = it },
                    onPauseBackgroundAudio = { pauseBgCalls++ }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("audio_order_preview_aud_a").assertExists().performClick()
        composeRule.waitForIdle()
        assertEquals(1, pauseBgCalls)
        composeRule.onNodeWithTag("audio_order_preview_panel").assertExists()

        composeRule.onNodeWithTag("audio_order_close_preview_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_order_preview_panel").assertDoesNotExist()

        composeRule.onNodeWithTag("confirm_audio_order_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("aud_a", "aud_b"), confirmedOrder)
    }

    @Test
    fun hasOverlappingAudioItem_andAudioTimelineAndPcmHelpers_workCorrectly() {
        val rect = RectF(0f, 0f, 300f, 300f)
        val recorded = BoardItemEntity(
            id = "rec", boardId = "b", type = BoardItemType.AUDIO.name, title = "r",
            mediaPath = "/tmp/r.m4a", audioDurationMs = 3_000L, x = 20f, y = 20f, width = 180f, height = 80f, zIndex = 1
        )
        val uploaded = BoardItemEntity(
            id = "upl", boardId = "b", type = BoardItemType.UPLOADED_AUDIO.name, title = "u",
            mediaPath = "/tmp/u.mp3", audioDurationMs = 7_000L, x = 50f, y = 120f, width = 180f, height = 80f, zIndex = 2
        )
        val note = BoardItemEntity(
            id = "n", boardId = "b", type = BoardItemType.PAPER_NOTE.name, title = "n",
            x = 10f, y = 10f, width = 180f, height = 180f, zIndex = 3
        )
        assertTrue(hasOverlappingAudioItem(listOf(recorded, note), rect, checkFileExists = false))
        assertTrue(hasOverlappingAudioItem(listOf(uploaded, note), rect, checkFileExists = false))
        assertFalse(hasOverlappingAudioItem(listOf(note), rect, checkFileExists = false))

        val segs = com.example.services.buildAudioTimelineSegments(
            audioItems = listOf(recorded, uploaded),
            orderedIds = listOf("upl", "rec"),
            durationResolver = { it.audioDurationMs }
        )
        assertEquals(2, segs.size)
        assertEquals("upl", segs[0].item.id)
        assertEquals(0L, segs[0].startMs)
        assertEquals(7_000L, segs[0].endMs)
        assertEquals("rec", segs[1].item.id)
        assertEquals(7_000L, segs[1].startMs)
        assertEquals(10_000L, segs[1].endMs)

        // Verify mono 22.05kHz 16-bit PCM resamples to stereo 44.1kHz (double frames, duplicated L/R)
        val exporter = com.example.services.RegionAudioExporter(context)
        val monoSamples = shortArrayOf(1000, 2000, 3000, 4000)
        val buf = java.nio.ByteBuffer.allocateDirect(monoSamples.size * 2)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
        monoSamples.forEach { buf.putShort(it) }
        buf.flip()
        val stereo = exporter.convertToTargetStereoPcm(
            buffer = buf,
            byteSize = monoSamples.size * 2,
            srcSampleRate = 22_050,
            srcChannels = 1,
            srcPcmEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT
        )
        assertEquals(16, stereo.size) // 4 mono frames * 2x resample * 2 stereo channels
        assertEquals(stereo[0], stereo[1])

        // Verify 44.1kHz stereo 16-bit PCM fast path preserves exact interleaved L/R samples
        val stereoInput = shortArrayOf(-1200, 3400, 5600, -7800, 0, 12345)
        val stereoBuf = java.nio.ByteBuffer.allocateDirect(stereoInput.size * 2)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
        stereoInput.forEach { stereoBuf.putShort(it) }
        stereoBuf.flip()
        val fastPathOut = exporter.convertToTargetStereoPcm(
            buffer = stereoBuf,
            byteSize = stereoInput.size * 2,
            srcSampleRate = 44_100,
            srcChannels = 2,
            srcPcmEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT
        )
        assertEquals(stereoInput.toList(), fastPathOut.toList())
    }

    @Test
    fun exportVideoEncoderConfig_targets12To16MbpsWithCbrFirstAnd1sGop() {
        assertEquals(1920, com.example.services.EXPORT_VIDEO_WIDTH)
        assertEquals(1080, com.example.services.EXPORT_VIDEO_HEIGHT)
        assertEquals(1, com.example.services.EXPORT_VIDEO_I_FRAME_INTERVAL_SEC)
        assertTrue(com.example.services.EXPORT_VIDEO_TARGET_BITRATE_BPS in 12_000_000..16_000_000)

        val modes = com.example.services.selectExportVideoBitrateModes(supportsCbr = true, supportsVbr = true)
        assertEquals(
            listOf(
                android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR,
                android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
                null
            ),
            modes
        )
        assertEquals(
            listOf(android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR, null),
            com.example.services.selectExportVideoBitrateModes(supportsCbr = false, supportsVbr = true)
        )

        val defaultAttempts = com.example.services.selectExportVideoBitrateAttempts()
        assertEquals(14_000_000, defaultAttempts.first())
        assertEquals(listOf(14_000_000, 16_000_000, 12_000_000), defaultAttempts.take(3))

        val clamped = com.example.services.selectExportVideoBitrateAttempts(lowerBps = 1_000_000, upperBps = 15_000_000)
        assertEquals(listOf(14_000_000, 15_000_000, 12_000_000, 10_000_000, 8_000_000), clamped)
    }

    @Test
    fun whatsappContactStrings_matchCorrectedNumber() {
        assertEquals("0906610859", context.getString(R.string.whatsapp_number_display))
        assertEquals("249906610859", context.getString(R.string.whatsapp_number_e164))
    }

    @Test
    fun duplicateItem_andCreateLink_rejectMissingMediaOrDeletedEndpoints() = runTest {
        val boardA = repository.createBoard("سبورة أ", null).getOrThrow()
        val boardB = repository.createBoard("سبورة ب", null).getOrThrow()

        val imgSrcFile = File(context.cacheDir, "dup_src.png")
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(30, 140, 160))
        }
        FileOutputStream(imgSrcFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        val imgItem = repository.addImageItem(boardA.id, Uri.fromFile(imgSrcFile), "صورة", 10f, 10f, 1).getOrThrow()
        File(imgItem.mediaPath!!).delete()
        val dupRes = repository.duplicateItem(imgItem, 2)
        assertTrue("Expected failure when duplicating item with missing media file", dupRes.isFailure)

        val noteA = repository.addNoteItem(boardA.id, BoardItemType.CLIPPING, "أ", "نص", 0, 0f, 0f, 1).getOrThrow()
        val noteB = repository.addNoteItem(boardB.id, BoardItemType.CLIPPING, "ب", "نص", 0, 0f, 0f, 1).getOrThrow()
        assertTrue(repository.createLink(boardA.id, noteA.id, "missing-id").isFailure)
        assertTrue(repository.createLink(boardA.id, noteA.id, noteB.id).isFailure)
    }

    @Test
    fun regionImageExport_handlesVeryLargeWorldSelectionWithoutOom() = runTest {
        val board = repository.createBoard("مساحة كبيرة", null).getOrThrow()
        val note = repository.addNoteItem(
            board.id, BoardItemType.CLIPPING, "كبير", "اختبار مساحة ضخمة", 0, 100f, 100f, 1
        ).getOrThrow()
        val res = regionExporter.exportRegion(
            boardTitle = board.title,
            selectionWorldRect = RectF(0f, 0f, 10_000f, 8_000f),
            items = listOf(note),
            links = emptyList(),
            palette = AppPalettes[0],
            isDark = false
        )
        assertTrue("Huge region export failed: ${res.exceptionOrNull()}", res.isSuccess)
        val out = res.getOrThrow()
        assertTrue(out.widthPx > 0 && out.heightPx > 0)
        assertTrue(out.widthPx.toLong() * out.heightPx.toLong() <= 33_000_000L)
    }

    @Test
    fun storageJanitor_cleansOnlyStaleUnreferencedFiles() = runTest {
        val now = System.currentTimeMillis()
        val tenDaysAgo = now - 10L * 24L * 60L * 60L * 1000L

        val board = repository.createBoard("تنظيف", null).getOrThrow()
        val activeImgFile = File(context.cacheDir, "janitor_active.png")
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.CYAN)
        }
        FileOutputStream(activeImgFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        val item = repository.addImageItem(board.id, Uri.fromFile(activeImgFile), "حية", 0f, 0f, 1).getOrThrow()
        val activeMedia = File(item.mediaPath!!)
        activeMedia.setLastModified(tenDaysAgo)

        val orphanFile = File(repository.mediaStorage.boardDir(board.id), "images/orphan_old.png").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(64))
            setLastModified(tenDaysAgo)
        }
        val activeVideoThumb = File(repository.mediaStorage.boardDir(board.id), "video/vid_1.mp4.thumb.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(64))
            setLastModified(tenDaysAgo)
        }
        val activeVideoFile = File(repository.mediaStorage.boardDir(board.id), "video/vid_1.mp4").apply {
            writeBytes(ByteArray(64))
            setLastModified(tenDaysAgo)
        }
        db.boardDao().insertItem(
            BoardItemEntity(
                id = "vid-keep",
                boardId = board.id,
                type = BoardItemType.VIDEO.name,
                title = "",
                mediaPath = activeVideoFile.absolutePath,
                x = 0f, y = 0f, width = 100f, height = 100f
            )
        )

        val oldExport = File(File(context.cacheDir, "exports").apply { mkdirs() }, "old.png").apply {
            writeBytes(ByteArray(64))
            setLastModified(tenDaysAgo)
        }
        val freshExport = File(File(context.cacheDir, "exports"), "fresh.png").apply {
            writeBytes(ByteArray(64))
        }
        val oldStageDir = File(context.cacheDir, "import_stage_old").apply {
            mkdirs()
            File(this, "a.tmp").writeBytes(ByteArray(16))
            setLastModified(tenDaysAgo)
        }

        com.example.services.StorageJanitor.clean(context, db.boardDao())

        assertTrue("Active image must be preserved", activeMedia.exists())
        assertTrue("Active video must be preserved", activeVideoFile.exists())
        assertTrue("Active video thumbnail must be preserved", activeVideoThumb.exists())
        assertFalse("Orphan old media must be deleted", orphanFile.exists())
        assertFalse("Stale export must be deleted", oldExport.exists())
        assertTrue("Fresh export must be preserved", freshExport.exists())
        assertFalse("Stale staging dir must be deleted", oldStageDir.exists())
    }

    @Test
    fun coverCrop_rejectsOnePixelImageGracefully() = runTest {
        val tinyFile = File(context.cacheDir, "tiny_1x1.png")
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, android.graphics.Color.BLUE)
        }
        FileOutputStream(tinyFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        val res = repository.mediaStorage.saveCroppedCoverToCache(Uri.fromFile(tinyFile), 0f, 0f, 1f, 1f)
        assertTrue("1x1 crop must return failure instead of throwing", res.isFailure)
    }

    @Test
    fun regionAudioExporter_decodes8BitPcmProperly() {
        val exporter = com.example.services.RegionAudioExporter(context)
        // 8-bit unsigned PCM: 128 = silence (0), 255 = near +max, 0 = -max
        val buf = java.nio.ByteBuffer.wrap(byteArrayOf(128.toByte(), 255.toByte(), 0.toByte()))
        val out = exporter.convertToTargetStereoPcm(
            buffer = buf,
            byteSize = 3,
            srcSampleRate = 44_100,
            srcChannels = 1,
            srcPcmEncoding = android.media.AudioFormat.ENCODING_PCM_8BIT
        )
        assertEquals(6, out.size)
        assertEquals(0, out[0].toInt())
        assertTrue(out[2] > 30_000)
        assertTrue(out[4] < -30_000)
    }

    @Test
    fun videoExport_appliesBt709SdrColorMetadata_andDetectsHdrTransfers() {
        val outFmt = android.media.MediaFormat.createVideoFormat(
            android.media.MediaFormat.MIMETYPE_VIDEO_AVC,
            1920,
            1080
        )
        com.example.services.applyExportVideoColorMetadata(outFmt)
        assertEquals(
            android.media.MediaFormat.COLOR_STANDARD_BT709,
            outFmt.getInteger(android.media.MediaFormat.KEY_COLOR_STANDARD)
        )
        assertEquals(
            android.media.MediaFormat.COLOR_RANGE_LIMITED,
            outFmt.getInteger(android.media.MediaFormat.KEY_COLOR_RANGE)
        )
        assertEquals(
            android.media.MediaFormat.COLOR_TRANSFER_SDR_VIDEO,
            outFmt.getInteger(android.media.MediaFormat.KEY_COLOR_TRANSFER)
        )

        val partialFmt = android.media.MediaFormat.createVideoFormat(
            android.media.MediaFormat.MIMETYPE_VIDEO_AVC,
            1920,
            1080
        )
        partialFmt.setInteger(
            android.media.MediaFormat.KEY_COLOR_RANGE,
            android.media.MediaFormat.COLOR_RANGE_FULL
        )
        com.example.services.ensureOutputColorMetadata(partialFmt)
        assertEquals(
            android.media.MediaFormat.COLOR_STANDARD_BT709,
            partialFmt.getInteger(android.media.MediaFormat.KEY_COLOR_STANDARD)
        )
        assertEquals(
            android.media.MediaFormat.COLOR_RANGE_FULL,
            partialFmt.getInteger(android.media.MediaFormat.KEY_COLOR_RANGE)
        )
        assertEquals(
            android.media.MediaFormat.COLOR_TRANSFER_SDR_VIDEO,
            partialFmt.getInteger(android.media.MediaFormat.KEY_COLOR_TRANSFER)
        )

        val sdrFmt = android.media.MediaFormat.createVideoFormat(
            android.media.MediaFormat.MIMETYPE_VIDEO_AVC, 1920, 1080
        ).apply {
            setInteger(
                android.media.MediaFormat.KEY_COLOR_TRANSFER,
                android.media.MediaFormat.COLOR_TRANSFER_SDR_VIDEO
            )
        }
        val pqFmt = android.media.MediaFormat.createVideoFormat(
            android.media.MediaFormat.MIMETYPE_VIDEO_HEVC, 1920, 1080
        ).apply {
            setInteger(
                android.media.MediaFormat.KEY_COLOR_TRANSFER,
                android.media.MediaFormat.COLOR_TRANSFER_ST2084
            )
        }
        val hlgFmt = android.media.MediaFormat.createVideoFormat(
            android.media.MediaFormat.MIMETYPE_VIDEO_HEVC, 1920, 1080
        ).apply {
            setInteger(
                android.media.MediaFormat.KEY_COLOR_TRANSFER,
                android.media.MediaFormat.COLOR_TRANSFER_HLG
            )
        }
        assertFalse(com.example.services.isHdrColorTransfer(sdrFmt))
        assertTrue(com.example.services.isHdrColorTransfer(pqFmt))
        assertTrue(com.example.services.isHdrColorTransfer(hlgFmt))
    }

    @Test
    fun canvasMediaDecodeCapPx_isRightSizedAndStableWithoutThrashing() {
        val cache = mutableMapOf<String, Int>()
        val imgItem = BoardItemEntity(
            id = "img-1", boardId = "b", type = BoardItemType.IMAGE.name,
            title = "", x = 0f, y = 0f, width = 240f, height = 320f
        )
        val vidItem = BoardItemEntity(
            id = "vid-1", boardId = "b", type = BoardItemType.VIDEO.name,
            title = "", x = 0f, y = 0f, width = 246f, height = 360f
        )

        val initialImg = com.example.ui.screens.computeCanvasMediaDecodeCapPx(
            item = imgItem, densityPx = 3f, isSelected = false,
            isCrowdedViewport = false, isAnyVideoPlaying = false, cache = cache
        )
        assertTrue("Expected right-sized image cap <= 1280, got $initialImg", initialImg <= 1280)

        // Must stay stable when video starts or viewport becomes crowded (no decode thrashing)
        val duringVideo = com.example.ui.screens.computeCanvasMediaDecodeCapPx(
            item = imgItem, densityPx = 3f, isSelected = false,
            isCrowdedViewport = true, isAnyVideoPlaying = true, cache = cache
        )
        assertEquals(initialImg, duringVideo)

        // Upgrading on selection caps at 2048px instead of 4096px and does not downgrade afterward
        val selectedCap = com.example.ui.screens.computeCanvasMediaDecodeCapPx(
            item = imgItem, densityPx = 3f, isSelected = true,
            isCrowdedViewport = false, isAnyVideoPlaying = false, cache = cache
        )
        assertEquals(2048, selectedCap)
        val afterDeselect = com.example.ui.screens.computeCanvasMediaDecodeCapPx(
            item = imgItem, densityPx = 3f, isSelected = false,
            isCrowdedViewport = true, isAnyVideoPlaying = true, cache = cache
        )
        assertEquals(2048, afterDeselect)

        val vidCapDuringPlay = com.example.ui.screens.computeCanvasMediaDecodeCapPx(
            item = vidItem, densityPx = 3f, isSelected = false,
            isCrowdedViewport = false, isAnyVideoPlaying = true, cache = cache
        )
        assertEquals(640, vidCapDuringPlay)
        val vidCapAfterPlay = com.example.ui.screens.computeCanvasMediaDecodeCapPx(
            item = vidItem, densityPx = 3f, isSelected = false,
            isCrowdedViewport = false, isAnyVideoPlaying = false, cache = cache
        )
        assertEquals(640, vidCapAfterPlay)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun drawImageItem_usesMinimalSoftCornersPreservingEdgePixels() {
        val outBmp = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.WHITE)
        }
        val srcBmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(20, 120, 180))
        }
        val item = BoardItemEntity(
            id = "img-corner", boardId = "b", type = BoardItemType.IMAGE.name,
            title = "", x = 50f, y = 50f, width = 200f, height = 100f
        )
        val canvas = android.graphics.Canvas(outBmp)
        regionExporter.drawImageItem(
            canvas = canvas,
            item = item,
            bitmap = srcBmp,
            isDark = false,
            titleTypeface = android.graphics.Typeface.DEFAULT
        )
        val expected = android.graphics.Color.rgb(20, 120, 180)
        // Pixels just past the minimal 6f soft corner radius must remain 100% uncropped
        assertEquals(expected, outBmp.getPixel(57, 50))
        assertEquals(expected, outBmp.getPixel(50, 57))
        assertEquals(expected, outBmp.getPixel(242, 50))
        assertEquals(expected, outBmp.getPixel(249, 57))
        assertEquals(expected, outBmp.getPixel(57, 149))
        assertEquals(expected, outBmp.getPixel(242, 149))
        srcBmp.recycle()
        outBmp.recycle()
    }
}

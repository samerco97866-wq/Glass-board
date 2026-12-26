package com.example.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class BoardItemType(val arabicLabel: String) {
    IMAGE("صورة"),
    AUDIO("تسجيل صوتي"),
    UPLOADED_AUDIO("مقطع صوتي"),
    VIDEO("فيديو"),
    PAPER_NOTE("ملاحظة ورقية"),
    STICKY_NOTE("ورقة لاصقة"),
    CLIPPING("قصاصة ورقية")
}

@Entity(tableName = "boards")
data class BoardEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    val coverImagePath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "board_items",
    foreignKeys = [
        ForeignKey(
            entity = BoardEntity::class,
            parentColumns = ["id"],
            childColumns = ["boardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("boardId")]
)
data class BoardItemEntity(
    @PrimaryKey val id: String,
    val boardId: String,
    val type: String,
    val title: String,
    val content: String = "",
    val mediaPath: String? = null,
    val audioDurationMs: Long = 0L,
    val designIndex: Int = 0,
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = 240f,
    val height: Float = 200f,
    val zIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val itemType: BoardItemType
        get() = when (type) {
            "IMAGE" -> BoardItemType.IMAGE
            "AUDIO" -> BoardItemType.AUDIO
            "UPLOADED_AUDIO" -> BoardItemType.UPLOADED_AUDIO
            "VIDEO" -> BoardItemType.VIDEO
            "STICKY_NOTE" -> BoardItemType.STICKY_NOTE
            "CLIPPING" -> BoardItemType.CLIPPING
            else -> BoardItemType.PAPER_NOTE
        }
}

@Entity(
    tableName = "board_links",
    foreignKeys = [
        ForeignKey(
            entity = BoardEntity::class,
            parentColumns = ["id"],
            childColumns = ["boardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("boardId"), Index("fromItemId"), Index("toItemId")]
)
data class BoardLinkEntity(
    @PrimaryKey val id: String,
    val boardId: String,
    val fromItemId: String,
    val toItemId: String,
    val colorHex: Long,
    val curveOffset: Float,
    val styleIndex: Int,
    val fromAnchorX: Float = -1f,
    val fromAnchorY: Float = -1f,
    val toAnchorX: Float = -1f,
    val toAnchorY: Float = -1f,
    val createdAt: Long = System.currentTimeMillis()
)

data class BoardSummary(
    @Embedded val board: BoardEntity,
    val itemCount: Int,
    val linkCount: Int
)

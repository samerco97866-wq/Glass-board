package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BoardDao {
    @Query(
        """
        SELECT b.*,
               (SELECT COUNT(*) FROM board_items i WHERE i.boardId = b.id) AS itemCount,
               (SELECT COUNT(*) FROM board_links l WHERE l.boardId = b.id) AS linkCount
        FROM boards b
        ORDER BY b.updatedAt DESC
        """
    )
    fun observeBoardSummaries(): Flow<List<BoardSummary>>

    @Query("SELECT * FROM boards WHERE id = :boardId LIMIT 1")
    fun observeBoard(boardId: String): Flow<BoardEntity?>

    @Query("SELECT * FROM boards WHERE id = :boardId LIMIT 1")
    suspend fun getBoardById(boardId: String): BoardEntity?

    @Query("SELECT * FROM board_items WHERE boardId = :boardId ORDER BY zIndex ASC, createdAt ASC")
    fun observeBoardItems(boardId: String): Flow<List<BoardItemEntity>>

    @Query("SELECT * FROM board_items WHERE boardId = :boardId ORDER BY zIndex ASC, createdAt ASC")
    suspend fun getBoardItems(boardId: String): List<BoardItemEntity>

    @Query("SELECT * FROM board_items WHERE id = :itemId LIMIT 1")
    suspend fun getItemById(itemId: String): BoardItemEntity?

    @Query("SELECT * FROM board_links WHERE boardId = :boardId ORDER BY createdAt ASC")
    fun observeBoardLinks(boardId: String): Flow<List<BoardLinkEntity>>

    @Query("SELECT * FROM board_links WHERE boardId = :boardId ORDER BY createdAt ASC")
    suspend fun getBoardLinks(boardId: String): List<BoardLinkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBoard(board: BoardEntity)

    @Update
    suspend fun updateBoard(board: BoardEntity)

    @Query("UPDATE boards SET title = :title, updatedAt = :updatedAt WHERE id = :boardId")
    suspend fun updateBoardTitle(boardId: String, title: String, updatedAt: Long)

    @Query("UPDATE boards SET title = :title, description = :description, updatedAt = :updatedAt WHERE id = :boardId")
    suspend fun updateBoardDetails(boardId: String, title: String, description: String, updatedAt: Long)

    @Query("UPDATE boards SET coverImagePath = :coverPath, updatedAt = :updatedAt WHERE id = :boardId")
    suspend fun updateBoardCover(boardId: String, coverPath: String?, updatedAt: Long)

    @Query("UPDATE boards SET updatedAt = :updatedAt WHERE id = :boardId")
    suspend fun touchBoard(boardId: String, updatedAt: Long)

    @Query("DELETE FROM boards WHERE id = :boardId")
    suspend fun deleteBoard(boardId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: BoardItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<BoardItemEntity>)

    @Update
    suspend fun updateItem(item: BoardItemEntity)

    @Query("UPDATE board_items SET x = :x, y = :y, zIndex = :zIndex, updatedAt = :updatedAt WHERE id = :itemId")
    suspend fun updateItemPosition(itemId: String, x: Float, y: Float, zIndex: Int, updatedAt: Long)

    @Query("UPDATE board_items SET x = :x, y = :y, width = :width, height = :height WHERE id = :itemId")
    suspend fun updateItemGeometry(itemId: String, x: Float, y: Float, width: Float, height: Float)

    @Query("DELETE FROM board_items WHERE id = :itemId")
    suspend fun deleteItem(itemId: String)

    @Query("DELETE FROM board_links WHERE fromItemId = :itemId OR toItemId = :itemId")
    suspend fun deleteLinksForItem(itemId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLink(link: BoardLinkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLinks(links: List<BoardLinkEntity>)

    @Query("SELECT * FROM board_links WHERE id = :linkId LIMIT 1")
    suspend fun getLinkById(linkId: String): BoardLinkEntity?

    @Query(
        """
        SELECT * FROM board_links
        WHERE boardId = :boardId
          AND ((fromItemId = :itemA AND toItemId = :itemB) OR (fromItemId = :itemB AND toItemId = :itemA))
        ORDER BY createdAt ASC
        """
    )
    suspend fun getLinksBetween(boardId: String, itemA: String, itemB: String): List<BoardLinkEntity>

    @Query("UPDATE board_links SET colorHex = :colorHex, curveOffset = :curveOffset, styleIndex = :styleIndex WHERE id = :linkId")
    suspend fun updateLinkStyle(linkId: String, colorHex: Long, curveOffset: Float, styleIndex: Int)

    @Query("DELETE FROM board_links WHERE id = :linkId")
    suspend fun deleteLink(linkId: String)

    @Query("DELETE FROM board_items WHERE boardId = :boardId")
    suspend fun deleteAllItemsForBoard(boardId: String)

    @Query("DELETE FROM board_links WHERE boardId = :boardId")
    suspend fun deleteAllLinksForBoard(boardId: String)

    @Transaction
    suspend fun deleteItemAndLinks(itemId: String, boardId: String, now: Long) {
        deleteLinksForItem(itemId)
        deleteItem(itemId)
        touchBoard(boardId, now)
    }

    @Transaction
    suspend fun importBoardTransaction(
        board: BoardEntity,
        items: List<BoardItemEntity>,
        links: List<BoardLinkEntity>
    ) {
        insertBoard(board)
        if (items.isNotEmpty()) {
            for (batch in items.chunked(250)) {
                insertItems(batch)
            }
        }
        if (links.isNotEmpty()) {
            for (batch in links.chunked(250)) {
                insertLinks(batch)
            }
        }
    }

    @Transaction
    suspend fun batchUpdateItemGeometries(items: List<BoardItemEntity>) {
        for (item in items) {
            updateItemGeometry(item.id, item.x, item.y, item.width, item.height)
        }
    }

    @Transaction
    suspend fun restoreBoardSnapshot(
        boardId: String,
        items: List<BoardItemEntity>,
        links: List<BoardLinkEntity>,
        now: Long
    ) {
        deleteAllLinksForBoard(boardId)
        deleteAllItemsForBoard(boardId)
        if (items.isNotEmpty()) {
            for (batch in items.chunked(250)) {
                insertItems(batch)
            }
        }
        if (links.isNotEmpty()) {
            for (batch in links.chunked(250)) {
                insertLinks(batch)
            }
        }
        touchBoard(boardId, now)
    }

    @Query("SELECT mediaPath FROM board_items WHERE mediaPath IS NOT NULL")
    suspend fun getAllItemMediaPaths(): List<String>

    @Query("SELECT coverImagePath FROM boards WHERE coverImagePath IS NOT NULL")
    suspend fun getAllCoverPaths(): List<String>
}

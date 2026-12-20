package com.example.pocketai.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.pocketai.data.local.entity.ChatMessageEntity
import com.example.pocketai.data.local.entity.ConversationEntity

@Dao
interface ChatDao {
    @Transaction
    suspend fun saveMessage(message: ChatMessageEntity, title: String) {
        val id = message.conversationId
        val time = message.createdAtMillis
        insertConversation(ConversationEntity(id, "", time, time))
        insertMessage(message)
        touchConversation(id, time, title)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertConversation(conversation: ConversationEntity)

    @Query("SELECT * FROM conversations ORDER BY updated_at_millis DESC")
    suspend fun getConversations(): List<ConversationEntity>

    @Query("SELECT * FROM conversations ORDER BY updated_at_millis DESC LIMIT 1")
    suspend fun getLatestConversation(): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :conversationId LIMIT 1")
    suspend fun getConversation(conversationId: String): ConversationEntity?

    @Query("DELETE FROM conversations WHERE id = :conversationId")
    suspend fun deleteConversation(conversationId: String)

    @Query(
        "UPDATE conversations " +
            "SET updated_at_millis = :updatedAtMillis, " +
            "title = CASE WHEN title = '' THEN :title ELSE title END " +
            "WHERE id = :conversationId",
    )
    suspend fun touchConversation(
        conversationId: String,
        updatedAtMillis: Long,
        title: String,
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query(
        "SELECT * FROM chat_messages " +
            "WHERE conversation_id = :conversationId " +
            "ORDER BY created_at_millis ASC, id ASC",
    )
    suspend fun getMessages(conversationId: String): List<ChatMessageEntity>
}

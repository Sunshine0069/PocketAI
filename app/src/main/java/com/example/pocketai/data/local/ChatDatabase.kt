package com.example.pocketai.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.pocketai.data.local.entity.ChatMessageEntity
import com.example.pocketai.data.local.entity.ConversationEntity

@Database(
    entities = [
        ConversationEntity::class,
        ChatMessageEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class ChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
}

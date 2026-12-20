package com.example.pocketai.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.domain.chat.MemoryContext
import com.example.pocketai.model.ConversationSummary
import com.example.pocketai.model.MemoryField
import com.example.pocketai.model.PersonalMemory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal data class MemoryState(
    val memory: PersonalMemory? = null,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val editing: MemoryField? = null,
    val draft: String = "",
    val history: List<ConversationSummary>? = null,
)

internal sealed interface MemoryAction {
    data class Enable(val value: Boolean) : MemoryAction
    data class Cloud(val value: Boolean) : MemoryAction
    data class Edit(val field: MemoryField) : MemoryAction
    data class Draft(val text: String) : MemoryAction
    data class Pick(val conversationId: String) : MemoryAction
    data object History : MemoryAction
    data object Save : MemoryAction
    data object Delete : MemoryAction
    data object Clear : MemoryAction
    data object Close : MemoryAction
    data object Retry : MemoryAction
}

internal class MemoryViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as PocketAiApplication).container
    private val repository = container.memoryRepository
    private val mutableState = MutableStateFlow(MemoryState())
    val state = mutableState.asStateFlow()

    init {
        reload {}
    }

    fun handle(action: MemoryAction) {
        val current = state.value
        if (current.busy) return
        when (action) {
            MemoryAction.Retry -> reload {}
            is MemoryAction.Enable -> reload { repository.setEnabled(action.value) }
            is MemoryAction.Cloud -> reload { repository.setCloud(action.value) }
            is MemoryAction.Edit -> mutableState.value = MemoryState(
                memory = current.memory,
                editing = action.field,
                draft = current.memory?.entries?.get(action.field).orEmpty(),
            )
            is MemoryAction.Draft -> mutableState.value = current.copy(draft = action.text, failed = false)
            MemoryAction.History -> perform {
                val chats = container.chatRepository.getConversations().filter { it.title.isNotBlank() }
                current.copy(history = chats, failed = false)
            }
            is MemoryAction.Pick -> perform {
                val chat = checkNotNull(container.chatRepository.getConversation(action.conversationId))
                val topic = checkNotNull(MemoryContext.topicDraft(chat.messages))
                current.copy(draft = topic, history = null, failed = false)
            }
            MemoryAction.Save -> reload { repository.save(checkNotNull(current.editing), current.draft) }
            MemoryAction.Delete -> reload { repository.delete(checkNotNull(current.editing)) }
            MemoryAction.Clear -> reload { repository.clear() }
            MemoryAction.Close -> mutableState.value = if (current.history != null) {
                current.copy(history = null, failed = false)
            } else MemoryState(memory = current.memory)
        }
    }

    private fun reload(change: suspend () -> Unit) = perform {
        change()
        MemoryState(memory = repository.memory.first())
    }

    private fun perform(operation: suspend () -> MemoryState) {
        val previous = state.value
        mutableState.value = previous.copy(busy = true, failed = false)
        viewModelScope.launch {
            try {
                mutableState.value = operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = previous.copy(busy = false, failed = true)
            }
        }
    }
}

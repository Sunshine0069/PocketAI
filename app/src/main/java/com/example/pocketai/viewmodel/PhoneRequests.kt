package com.example.pocketai.viewmodel

import com.example.pocketai.domain.tools.PhoneCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Identity prevents a delayed click from confirming another request for the same action. */
internal class PhoneRequest(val action: PhoneCommand, val voice: Boolean)

internal class PhoneRequests {
    private val pending = MutableStateFlow<PhoneRequest?>(null)
    val state = pending.asStateFlow()

    fun offer(request: PhoneRequest) {
        pending.value = request
    }

    fun clear() {
        pending.value = null
    }

    fun take(request: PhoneRequest): Boolean = pending.compareAndSet(request, null)
}

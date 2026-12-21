package com.example.pocketai.viewmodel

import com.example.pocketai.domain.tools.PhoneCommand
import org.junit.Assert.*
import org.junit.Test

class PhoneRequestsTest {
    @Test fun cancelAndRepeatedClicksCannotLaunch() {
        val requests = PhoneRequests()
        val dial = PhoneCommand.Dial("10086")
        val first = PhoneRequest(dial, voice = false)
        requests.offer(first)
        requests.clear()
        assertFalse(requests.take(first))
        val next = PhoneRequest(dial, voice = true)
        requests.offer(next)
        assertFalse(requests.take(first))
        assertTrue(requests.take(next))
        assertFalse(requests.take(next))
        assertNull(requests.state.value)
    }
}

package dev.securemessenger.data.calls

import dev.securemessenger.data.e2ee.ChatPayload
import dev.securemessenger.shared.UserResponse

fun interface CallSignalHandler {
    fun onSignal(payload: ChatPayload, sender: UserResponse)
}

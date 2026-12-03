package dev.securemessenger.data.calls

import dev.securemessenger.data.e2ee.ChatPayload
import dev.securemessenger.shared.UserResponse
import org.webrtc.SurfaceViewRenderer
import java.io.IOException

class CallFailure(val code: String) : IOException(code)

enum class CallPhase { IDLE, INCOMING, OUTGOING, CONNECTING, ACTIVE, ERROR }
enum class CallDirection { INCOMING, OUTGOING }

data class CallUiState(
    val phase: CallPhase = CallPhase.IDLE,
    val callId: String = "",
    val peer: UserResponse? = null,
    val direction: CallDirection? = null,
    val videoEnabled: Boolean = true,
    val muted: Boolean = false,
    val speaker: Boolean = true,
    val connectedAt: Long = 0L,
    val error: String? = null,
)

interface CallEngine {
    suspend fun start(state: CallUiState)
    suspend fun accept(offer: ChatPayload, pendingIce: List<ChatPayload>)
    suspend fun answer(answer: ChatPayload)
    suspend fun addIce(candidate: ChatPayload)
    fun setMuted(muted: Boolean)
    fun setVideoEnabled(enabled: Boolean)
    fun setSpeaker(enabled: Boolean)
    fun attachRenderer(renderer: SurfaceViewRenderer, remote: Boolean)
    fun detachRenderer(renderer: SurfaceViewRenderer)
    fun close()
}

fun interface CallEngineFactory {
    suspend fun create(
        onSignal: (ChatPayload) -> Unit,
        onConnected: () -> Unit,
        onError: (Throwable) -> Unit,
    ): CallEngine
}

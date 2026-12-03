package dev.securemessenger.data.calls

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.securemessenger.data.AuthRepository
import dev.securemessenger.data.MessageRepository
import dev.securemessenger.data.sync.MessageNotifier
import dev.securemessenger.data.e2ee.ChatPayload
import dev.securemessenger.shared.UserResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallManager internal constructor(
    @ApplicationContext private val context: Context,
    private val accounts: AuthRepository,
    private val messages: MessageRepository,
    private val engineFactory: CallEngineFactory,
) : CallSignalHandler {
    @Inject constructor(
        @ApplicationContext context: Context,
        accounts: AuthRepository,
        messages: MessageRepository,
    ) : this(
        context,
        accounts,
        messages,
        CallEngineFactory { onSignal, onConnected, onError ->
            WebRtcCallEngine(
                context = context,
                credentials = accounts.turnCredentials(),
                onSignal = onSignal,
                onConnected = onConnected,
                onError = onError,
            )
        },
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow(CallUiState())
    val state: StateFlow<CallUiState> = mutableState.asStateFlow()
    private var engine: CallEngine? = null
    private var pendingOffer: ChatPayload? = null
    private val pendingIce = mutableListOf<ChatPayload>()
    private var timeoutJob: Job? = null
    private var incomingRingtone: Ringtone? = null

    init {
        messages.setCallHandler(this)
    }

    override fun onSignal(payload: ChatPayload, sender: UserResponse) {
        if (!isValid(payload)) return
        when (payload.kind) {
            ChatPayload.CALL_OFFER -> handleOffer(payload, sender)
            ChatPayload.CALL_ANSWER -> handleAnswer(payload, sender)
            ChatPayload.CALL_ICE -> handleIce(payload, sender)
            ChatPayload.CALL_END, ChatPayload.CALL_REJECT -> {
                if (state.value.callId == payload.callId && state.value.peer?.accountId == sender.accountId) cleanup()
            }
        }
    }

    fun startCall(peer: UserResponse) {
        if (state.value.phase != CallPhase.IDLE) return
        val callId = UUID.randomUUID().toString()
        mutableState.value = CallUiState(CallPhase.OUTGOING, callId, peer, CallDirection.OUTGOING)
        Log.i("AmiCall", "Outgoing call UI started")
        scope.launch {
            try {
                Log.i("AmiCall", "Creating call engine")
                val created = engineFactory.create(::sendPayload, ::onConnected, ::onError)
                Log.i("AmiCall", "Call engine created")
                engine = created
                created.start(state.value)
                armTimeout()
            } catch (error: Throwable) {
                onError(error)
            }
        }
    }

    fun acceptCall() {
        val current = state.value
        val offer = pendingOffer ?: return
        if (current.phase != CallPhase.INCOMING) return
        stopIncomingAlert()
        MessageNotifier.clearIncomingCall(context)
        mutableState.value = current.copy(phase = CallPhase.CONNECTING)
        scope.launch {
            try {
                val created = engineFactory.create(::sendPayload, ::onConnected, ::onError)
                engine = created
                created.accept(offer, pendingIce.toList())
                pendingOffer = null
                pendingIce.clear()
                armTimeout()
            } catch (error: Throwable) {
                onError(error)
            }
        }
    }

    fun rejectCall() {
        val current = state.value
        if (current.phase != CallPhase.INCOMING) return
        pendingOffer?.copy(kind = ChatPayload.CALL_REJECT, messageId = UUID.randomUUID().toString(), createdAt = System.currentTimeMillis())?.let { sendPayload(it) }
        cleanup()
    }

    fun endCall() {
        val current = state.value
        if (current.callId.isNotBlank()) {
            sendPayload(
                ChatPayload(
                    ChatPayload.CALL_END,
                    UUID.randomUUID().toString(),
                    createdAt = System.currentTimeMillis(),
                    callId = current.callId,
                ),
            )
        }
        cleanup()
    }

    fun dismissError() {
        cleanup()
    }

    fun permissionDenied() {
        stopIncomingAlert()
        MessageNotifier.clearIncomingCall(context)
        mutableState.value = state.value.copy(phase = CallPhase.ERROR, error = "CALL_PERMISSION_DENIED")
    }

    fun toggleMute() {
        val muted = !state.value.muted
        mutableState.value = state.value.copy(muted = muted)
        engine?.setMuted(muted)
    }

    fun toggleVideo() {
        val enabled = !state.value.videoEnabled
        mutableState.value = state.value.copy(videoEnabled = enabled)
        engine?.setVideoEnabled(enabled)
    }

    fun toggleSpeaker() {
        val enabled = !state.value.speaker
        mutableState.value = state.value.copy(speaker = enabled)
        engine?.setSpeaker(enabled)
    }

    fun attachRenderer(renderer: SurfaceViewRenderer, remote: Boolean) = engine?.attachRenderer(renderer, remote)

    fun detachRenderer(renderer: SurfaceViewRenderer) = engine?.detachRenderer(renderer)

    private fun handleOffer(payload: ChatPayload, sender: UserResponse) {
        val current = state.value
        if (current.phase != CallPhase.IDLE) {
            if (current.callId != payload.callId || current.peer?.accountId != sender.accountId) {
                val rejection = payload.copy(kind = ChatPayload.CALL_REJECT, messageId = UUID.randomUUID().toString(), createdAt = System.currentTimeMillis())
                scope.launch { runCatching { messages.sendCallSignal(sender, rejection) } }
            }
            return
        }
        pendingOffer = payload
        pendingIce.clear()
        mutableState.value = CallUiState(
            phase = CallPhase.INCOMING,
            callId = payload.callId!!,
            peer = sender,
            direction = CallDirection.INCOMING,
            videoEnabled = payload.body.contains("m=video"),
        )
        Log.i("AmiCall", "Incoming call UI started")
        startIncomingAlert()
        MessageNotifier.showIncomingCall(context)
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(45_000)
            if (state.value.phase == CallPhase.INCOMING && state.value.callId == payload.callId) {
                sendPayload(payload.copy(kind = ChatPayload.CALL_REJECT, messageId = UUID.randomUUID().toString(), createdAt = System.currentTimeMillis()))
                cleanup()
            }
        }
    }

    private fun handleAnswer(payload: ChatPayload, sender: UserResponse) {
        val current = state.value
        if (current.phase != CallPhase.OUTGOING && current.phase != CallPhase.CONNECTING) return
        if (current.callId != payload.callId || current.peer?.accountId != sender.accountId) return
        scope.launch {
            try {
                engine?.answer(payload)
                val queued = pendingIce.toList()
                pendingIce.clear()
                queued.forEach { engine?.addIce(it) }
            } catch (error: Throwable) {
                onError(error)
            }
        }
    }

    private fun handleIce(payload: ChatPayload, sender: UserResponse) {
        if (state.value.callId != payload.callId || state.value.peer?.accountId != sender.accountId) return
        if (state.value.phase == CallPhase.INCOMING || state.value.phase == CallPhase.OUTGOING) {
            pendingIce += payload
        } else {
            scope.launch {
                runCatching { engine?.addIce(payload) }
            }
        }
    }

    private fun sendPayload(payload: ChatPayload) {
        val peer = state.value.peer ?: return
        scope.launch {
            runCatching { messages.sendCallSignal(peer, payload) }.onFailure { error ->
                if (payload.kind == ChatPayload.CALL_OFFER || payload.kind == ChatPayload.CALL_ANSWER) onError(error)
            }
        }
    }

    private fun onConnected() {
        Log.i("AmiCall", "Call active")
        timeoutJob?.cancel()
        mutableState.value = state.value.copy(phase = CallPhase.ACTIVE, connectedAt = System.currentTimeMillis(), error = null)
        stopIncomingAlert()
        MessageNotifier.clearIncomingCall(context)
    }

    private fun onError(error: Throwable) {
        Log.e("AmiCall", "Call failed: ${(error as? CallFailure)?.code ?: error::class.qualifiedName}")
        timeoutJob?.cancel()
        engine?.close()
        engine = null
        pendingOffer = null
        pendingIce.clear()
        CallService.stop(context)
        stopIncomingAlert()
        MessageNotifier.clearIncomingCall(context)
        mutableState.value = state.value.copy(phase = CallPhase.ERROR, error = "CALL_FAILED")
    }

    private fun armTimeout() {
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(45_000)
            if (state.value.phase != CallPhase.IDLE && state.value.phase != CallPhase.ACTIVE) {
                endCall()
            }
        }
    }

    private fun startIncomingAlert() {
        stopIncomingAlert()
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) ?: return
            incomingRingtone = RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                play()
            }
        }
    }

    private fun stopIncomingAlert() {
        runCatching { incomingRingtone?.stop() }
        incomingRingtone = null
    }

    private fun cleanup() {
        timeoutJob?.cancel()
        engine?.close()
        engine = null
        pendingOffer = null
        pendingIce.clear()
        CallService.stop(context)
        stopIncomingAlert()
        MessageNotifier.clearIncomingCall(context)
        mutableState.value = CallUiState()
    }

    private fun isValid(payload: ChatPayload): Boolean {
        val callId = payload.callId ?: return false
        if (runCatching { UUID.fromString(callId) }.isFailure) return false
        if (payload.body.length > 64 * 1024 || (payload.sdpMid?.length ?: 0) > 128) return false
        if (payload.sdpMLineIndex != null && payload.sdpMLineIndex !in 0..65_535) return false
        val now = System.currentTimeMillis()
        val allowedAge = if (payload.kind == ChatPayload.CALL_OFFER) 45_000L else 300_000L
        return payload.createdAt <= now + 30_000L && now - payload.createdAt <= allowedAge
    }
}

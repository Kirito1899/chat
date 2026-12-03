package dev.securemessenger.data.calls

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.securemessenger.data.AuthRepository
import dev.securemessenger.data.MessageAccounts
import dev.securemessenger.data.MessageCipher
import dev.securemessenger.data.MessageRepository
import dev.securemessenger.data.e2ee.ChatPayload
import dev.securemessenger.data.e2ee.SafetyNumber
import dev.securemessenger.data.local.AppDatabase
import dev.securemessenger.data.local.SessionStore
import dev.securemessenger.data.remote.MessengerApi
import dev.securemessenger.data.sync.AppVisibility
import dev.securemessenger.data.sync.MessageNotifier
import dev.securemessenger.shared.DeliveredMessagesResponse
import dev.securemessenger.shared.DeliveryResponse
import dev.securemessenger.shared.IncomingMessage
import dev.securemessenger.shared.MessageListResponse
import dev.securemessenger.shared.SendMessageRequest
import dev.securemessenger.shared.TokenResponse
import dev.securemessenger.shared.UserResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.runner.RunWith
import org.webrtc.SurfaceViewRenderer
import java.util.Base64
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class CallManagerTest {
    private val json = Json
    private val peer = UserResponse(UUID.randomUUID().toString(), "peer")
    private val localAccountId = UUID.randomUUID().toString()
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private val sent = Channel<SendMessageRequest>(Channel.UNLIMITED)
    private lateinit var manager: CallManager
    private lateinit var engine: FakeCallEngine

    @BeforeTest
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(
            "pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS",
        ).use { }
        AppVisibility.foreground = false
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val session = TokenResponse(
            accessToken = "access",
            refreshToken = "refresh",
            accessExpiresAt = Long.MAX_VALUE,
            refreshExpiresAt = Long.MAX_VALUE,
            accountId = localAccountId,
            deviceId = UUID.randomUUID().toString(),
            username = "local",
        )
        val accounts = AuthRepository(
            MessengerApi("https://127.0.0.1/", OkHttpClient(), json),
            FakeSessionStore(session),
        )
        val messages = MessageRepository(
            database.messages(),
            database.outboxes(),
            FakeCallCipher(json),
            object : MessageAccounts {
                override suspend fun sendMessage(request: SendMessageRequest): DeliveryResponse {
                    sent.send(request)
                    return DeliveryResponse(request.messageId, false)
                }
                override suspend fun fetchMessages(): MessageListResponse = MessageListResponse(emptyList())
                override suspend fun markDelivered(messageId: String) = Unit
                override suspend fun fetchDelivered(): DeliveredMessagesResponse = DeliveredMessagesResponse(emptyList())
                override suspend fun currentAccountId(): String = session.accountId
            },
            json,
            database.groupInfo(),
            database.groupReceipts(),
            database.mediaUploads(),
            database.directConversations(),
        ) { block -> block() }
        manager = CallManager(
            context,
            accounts,
            messages,
            CallEngineFactory { onSignal, onConnected, onError ->
                FakeCallEngine(onSignal, onConnected, onError).also { engine = it }
            },
        )
    }

    @AfterTest
    fun tearDown() {
        if (manager.state.value.phase != CallPhase.IDLE) manager.endCall()
        MessageNotifier.clearIncomingCall(context)
        database.close()
        AppVisibility.foreground = true
    }

    @Test
    fun outgoing_call_uses_e2ee_signals_without_chat_history() = runCallTest {
        manager.startCall(peer)
        awaitPhase(CallPhase.OUTGOING)

        val offer = awaitPayload()
        assertEquals(ChatPayload.CALL_OFFER, offer.kind)
        assertEquals(manager.state.value.callId, offer.callId)
        assertTrue(offer.body.contains("m=video"))
        assertTrue(database.messages().observeChat("direct:${peer.accountId}").first().isEmpty())
        assertTrue(database.directConversations().observe(localAccountId).first().isEmpty())

        engine.connect()
        awaitPhase(CallPhase.ACTIVE)
        manager.endCall()
        awaitPhase(CallPhase.IDLE)
        assertEquals(ChatPayload.CALL_END, awaitPayload().kind)
        assertTrue(engine.closed)
    }

    @Test
    fun incoming_call_queues_ice_and_accepts() = runCallTest {
        val callId = UUID.randomUUID().toString()
        manager.onSignal(payload(ChatPayload.CALL_OFFER, callId, "v=0\r\nm=video"), peer)
        awaitPhase(CallPhase.INCOMING)
        val ice = payload(ChatPayload.CALL_ICE, callId, "candidate:relay").copy(sdpMid = "0", sdpMLineIndex = 0)
        manager.onSignal(ice, peer)

        manager.acceptCall()
        awaitPhase(CallPhase.CONNECTING)
        assertEquals(ChatPayload.CALL_ANSWER, awaitPayload().kind)
        assertEquals(listOf(ice), engine.acceptedIce)
        engine.connect()
        awaitPhase(CallPhase.ACTIVE)
    }

    @Test
    fun stale_offer_is_ignored() = runCallTest {
        val offer = payload(ChatPayload.CALL_OFFER, UUID.randomUUID().toString(), "v=0").copy(
            createdAt = System.currentTimeMillis() - 45_001,
        )
        manager.onSignal(offer, peer)
        delay(250)
        assertEquals(CallPhase.IDLE, manager.state.value.phase)
        assertTrue(sent.tryReceive().isFailure)
    }

    @Test
    fun another_sender_cannot_answer_add_ice_or_end_call() = runCallTest {
        manager.startCall(peer)
        awaitPhase(CallPhase.OUTGOING)
        awaitPayload()
        val callId = manager.state.value.callId
        val stranger = UserResponse(UUID.randomUUID().toString(), "stranger")

        manager.onSignal(payload(ChatPayload.CALL_ANSWER, callId, "v=0"), stranger)
        manager.onSignal(
            payload(ChatPayload.CALL_ICE, callId, "candidate:relay").copy(sdpMid = "0", sdpMLineIndex = 0),
            stranger,
        )
        manager.onSignal(payload(ChatPayload.CALL_END, callId), stranger)
        delay(300)

        assertEquals(CallPhase.OUTGOING, manager.state.value.phase)
        assertTrue(engine.answers.isEmpty())
        assertTrue(engine.candidates.isEmpty())
        assertFalse(engine.closed)

        val answer = payload(ChatPayload.CALL_ANSWER, callId, "v=0")
        manager.onSignal(answer, peer)
        withTimeout(5_000) {
            while (engine.answers.isEmpty()) delay(20)
        }
        assertEquals(answer, engine.answers.single())
    }

    @Test
    fun rejected_call_sends_reject_without_chat_history() = runCallTest {
        val callId = UUID.randomUUID().toString()
        manager.onSignal(payload(ChatPayload.CALL_OFFER, callId, "v=0"), peer)
        awaitPhase(CallPhase.INCOMING)

        manager.rejectCall()
        awaitPhase(CallPhase.IDLE)
        val rejection = awaitPayload()
        assertEquals(ChatPayload.CALL_REJECT, rejection.kind)
        assertEquals(callId, rejection.callId)
        assertTrue(database.messages().observeChat("direct:${peer.accountId}").first().isEmpty())
    }

    private fun runCallTest(block: suspend () -> Unit) = runTest {
        withContext(Dispatchers.IO) { block() }
    }

    private suspend fun awaitPhase(phase: CallPhase) {
        withTimeout(5_000) { manager.state.filter { it.phase == phase }.first() }
    }

    private suspend fun awaitPayload(): ChatPayload {
        val envelope = withTimeout(5_000) { sent.receive() }
        return json.decodeFromString(ChatPayload.serializer(), Base64.getDecoder().decode(envelope.ciphertext).decodeToString())
    }

    private fun payload(kind: String, callId: String, body: String = "") = ChatPayload(
        kind = kind,
        messageId = UUID.randomUUID().toString(),
        body = body,
        createdAt = System.currentTimeMillis(),
        callId = callId,
    )
}

private class FakeCallEngine(
    private val onSignal: (ChatPayload) -> Unit,
    private val onConnected: () -> Unit,
    private val onError: (Throwable) -> Unit,
) : CallEngine {
    val answers = mutableListOf<ChatPayload>()
    val candidates = mutableListOf<ChatPayload>()
    var acceptedIce = listOf<ChatPayload>()
    var closed = false

    override suspend fun start(state: CallUiState) {
        onSignal(
            ChatPayload(
                ChatPayload.CALL_OFFER,
                UUID.randomUUID().toString(),
                "v=0\r\nm=video",
                System.currentTimeMillis(),
                callId = state.callId,
            ),
        )
    }

    override suspend fun accept(offer: ChatPayload, pendingIce: List<ChatPayload>) {
        acceptedIce = pendingIce
        onSignal(offer.copy(kind = ChatPayload.CALL_ANSWER, messageId = UUID.randomUUID().toString()))
    }

    override suspend fun answer(answer: ChatPayload) {
        answers += answer
    }

    override suspend fun addIce(candidate: ChatPayload) {
        candidates += candidate
    }

    override fun setMuted(muted: Boolean) = Unit
    override fun setVideoEnabled(enabled: Boolean) = Unit
    override fun setSpeaker(enabled: Boolean) = Unit
    override fun attachRenderer(renderer: SurfaceViewRenderer, remote: Boolean) = Unit
    override fun detachRenderer(renderer: SurfaceViewRenderer) = Unit

    override fun close() {
        closed = true
    }

    fun connect() = onConnected()
}

private class FakeCallCipher(private val json: Json) : MessageCipher {
    override suspend fun initializeDevice() = Unit
    override suspend fun encryptText(user: UserResponse, messageId: String, body: String): SendMessageRequest =
        throw UnsupportedOperationException()
    override suspend fun encryptReadReceipt(user: UserResponse, originalMessageId: String): SendMessageRequest =
        throw UnsupportedOperationException()
    override suspend fun encryptDirectPayload(user: UserResponse, payload: ChatPayload): SendMessageRequest = SendMessageRequest(
        messageId = payload.messageId,
        recipientDeviceId = UUID.randomUUID().toString(),
        ciphertextType = 2,
        ciphertext = Base64.getEncoder().encodeToString(json.encodeToString(ChatPayload.serializer(), payload).toByteArray()),
    )
    override suspend fun decrypt(message: IncomingMessage): ChatPayload = throw UnsupportedOperationException()
    override suspend fun safetyNumber(user: UserResponse): SafetyNumber = throw UnsupportedOperationException()
    override suspend fun acceptChangedIdentity(user: UserResponse) = Unit
}

private class FakeSessionStore(private var session: TokenResponse?) : SessionStore {
    override suspend fun read(): TokenResponse? = session
    override suspend fun save(session: TokenResponse) {
        this.session = session
    }
    override suspend fun clear() {
        session = null
    }
    override suspend fun deviceId(): String = requireNotNull(session).deviceId
    override suspend fun resetDeviceId(): String = UUID.randomUUID().toString()
}

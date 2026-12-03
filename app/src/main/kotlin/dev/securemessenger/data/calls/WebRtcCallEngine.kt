package dev.securemessenger.data.calls

import android.content.Context
import android.media.AudioManager
import android.util.Log
import dev.securemessenger.data.e2ee.ChatPayload
import dev.securemessenger.shared.TurnCredentialsResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RendererCommon
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class WebRtcCallEngine(
    private val context: Context,
    private val credentials: TurnCredentialsResponse,
    private val onSignal: (ChatPayload) -> Unit,
    private val onConnected: () -> Unit,
    private val onError: (Throwable) -> Unit,
) : CallEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val closed = AtomicBoolean(false)
    private val connected = AtomicBoolean(false)
    private var iceGathered = CompletableDeferred<Unit>()
    private var factory: PeerConnectionFactory? = null
    private var egl: EglBase? = null
    private var peer: PeerConnection? = null
    private var capturer: VideoCapturer? = null
    private var textureHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var audioSource: AudioSource? = null
    private var videoTrack: VideoTrack? = null
    private var audioTrack: AudioTrack? = null
    private var remoteVideoTrack: VideoTrack? = null
    private var callId: String = ""
    private val renderers = mutableMapOf<SurfaceViewRenderer, Boolean>()

    override suspend fun start(state: CallUiState) {
        callId = state.callId
        Log.i(TAG, "Starting WebRTC engine")
        initialize()
        iceGathered = CompletableDeferred()
        val offer = createOffer()
        setLocalDescription(offer)
        awaitIceGathering()
        val completeOffer = peer?.localDescription ?: offer
        Log.i(TAG, "Local offer ready with gathered candidates")
        onSignal(
            ChatPayload(
                ChatPayload.CALL_OFFER,
                UUID.randomUUID().toString(),
                body = completeOffer.description,
                createdAt = System.currentTimeMillis(),
                callId = callId,
            ),
        )
    }

    override suspend fun accept(offer: ChatPayload, pendingIce: List<ChatPayload>) {
        callId = offer.callId!!
        initialize()
        setRemoteDescription(offer, SessionDescription.Type.OFFER)
        val answer = createAnswer()
        iceGathered = CompletableDeferred()
        setLocalDescription(answer)
        awaitIceGathering()
        val completeAnswer = peer?.localDescription ?: answer
        Log.i(TAG, "Local answer ready with gathered candidates")
        onSignal(
            ChatPayload(
                ChatPayload.CALL_ANSWER,
                UUID.randomUUID().toString(),
                body = completeAnswer.description,
                createdAt = System.currentTimeMillis(),
                callId = callId,
            ),
        )
        pendingIce.forEach { addIce(it) }
    }

    override suspend fun answer(answer: ChatPayload) {
        setRemoteDescription(answer, SessionDescription.Type.ANSWER)
        Log.i(TAG, "Remote answer applied")
    }

    override suspend fun addIce(candidate: ChatPayload) {
        val sdpMid = candidate.sdpMid ?: return
        val index = candidate.sdpMLineIndex ?: return
        if (" typ relay" !in candidate.body) {
            Log.w(TAG, "Non-relay remote candidate rejected")
            return
        }
        val added = peer?.addIceCandidate(IceCandidate(sdpMid, index, candidate.body)) ?: false
        Log.i(TAG, "Remote relay candidate accepted: $added")
    }

    override fun setMuted(muted: Boolean) {
        audioTrack?.setEnabled(!muted)
    }

    override fun setVideoEnabled(enabled: Boolean) {
        if (enabled) {
            capturer?.startCapture(640, 480, 30)
        } else {
            capturer?.stopCapture()
        }
        videoTrack?.setEnabled(enabled)
    }

    override fun setSpeaker(enabled: Boolean) {
        audioManager.isSpeakerphoneOn = enabled
    }

    override fun attachRenderer(renderer: SurfaceViewRenderer, remote: Boolean) {
        synchronized(renderers) {
            if (renderers.containsKey(renderer)) return
            val eglContext = egl?.eglBaseContext ?: return
            renderers[renderer] = remote
            renderer.init(eglContext, null)
            renderer.setMirror(!remote)
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            if (remote) remoteVideoTrack?.addSink(renderer) else videoTrack?.addSink(renderer)
        }
    }

    override fun detachRenderer(renderer: SurfaceViewRenderer) {
        synchronized(renderers) {
            if (renderers.remove(renderer) == null) return
            videoTrack?.removeSink(renderer)
            remoteVideoTrack?.removeSink(renderer)
            renderer.release()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        renderers.keys.toList().forEach { detachRenderer(it) }
        capturer?.dispose()
        textureHelper?.dispose()
        peer?.close()
        peer?.dispose()
        videoTrack?.dispose()
        audioTrack?.dispose()
        videoSource?.dispose()
        audioSource?.dispose()
        factory?.dispose()
        egl?.release()
        audioManager.mode = AudioManager.MODE_NORMAL
        CallService.stop(context)
    }

    private fun initialize() {
        Log.i(TAG, "Initializing WebRTC engine")
        check(!closed.get()) { "Call engine is closed" }
        check(credentials.expiresAt > System.currentTimeMillis() + 30_000) { "TURN credentials expired" }
        initializeLibrary(context)
        Log.i(TAG, "WebRTC library initialized")
        if (peer != null) return
        egl = EglBase.create()
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl!!.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl!!.eglBaseContext))
            .createPeerConnectionFactory()
        val servers = credentials.urls.map { url ->
            PeerConnection.IceServer.builder(url)
                .setUsername(credentials.username)
                .setPassword(credentials.credential)
                .createIceServer()
        }
        val configuration = PeerConnection.RTCConfiguration(servers).apply {
            iceTransportsType = PeerConnection.IceTransportsType.RELAY
            tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.DISABLED
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            enableDscp = true
        }
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        audioManager.isSpeakerphoneOn = true
        peer = factory!!.createPeerConnection(configuration, Observer())
        Log.i(TAG, "Peer connection created")
        createMedia()
        Log.i(TAG, "Local media created")
        CallService.start(context)
    }

    private fun createMedia() {
        val currentFactory = requireNotNull(factory)
        audioSource = currentFactory.createAudioSource(MediaConstraints())
        audioTrack = currentFactory.createAudioTrack("audio", audioSource)
        peer?.addTrack(audioTrack)
        val videoSource = currentFactory.createVideoSource(false)
        this.videoSource = videoSource
        videoTrack = currentFactory.createVideoTrack("video", videoSource)
        peer?.addTrack(videoTrack)
        val camera = Camera2Enumerator(context)
        val deviceName = camera.deviceNames.firstOrNull { camera.isFrontFacing(it) } ?: camera.deviceNames.firstOrNull()
        if (deviceName != null) {
            capturer = camera.createCapturer(deviceName, CameraEvents())
            textureHelper = SurfaceTextureHelper.create("WebRTC", egl?.eglBaseContext)
            capturer?.initialize(textureHelper, context, videoSource.capturerObserver)
            capturer?.startCapture(640, 480, 30)
        }
    }

    private suspend fun awaitIceGathering() {
        if (peer?.iceGatheringState() != PeerConnection.IceGatheringState.COMPLETE) {
            withTimeout(20_000) { iceGathered.await() }
        }
        withTimeout(5_000) {
            while (peer?.localDescription?.description?.contains(" typ relay") != true) delay(50)
        }
        delay(150)
    }

    private suspend fun createOffer(): SessionDescription = suspendCancellableCoroutine { continuation ->
        peer?.createOffer(object : SdpObserverAdapter {
            override fun onCreateSuccess(description: SessionDescription) = continuation.resume(description)
            override fun onCreateFailure(error: String) = continuation.resumeWithException(CallFailure("SDP offer failed"))
        }, MediaConstraints()) ?: continuation.resumeWithException(CallFailure("Peer connection is not initialized"))
    }

    private suspend fun createAnswer(): SessionDescription = suspendCancellableCoroutine { continuation ->
        peer?.createAnswer(object : SdpObserverAdapter {
            override fun onCreateSuccess(description: SessionDescription) = continuation.resume(description)
            override fun onCreateFailure(error: String) = continuation.resumeWithException(CallFailure("SDP answer failed"))
        }, MediaConstraints()) ?: continuation.resumeWithException(CallFailure("Peer connection is not initialized"))
    }

    private suspend fun setLocalDescription(description: SessionDescription) = setDescription(description, local = true)

    private suspend fun setRemoteDescription(payload: ChatPayload, type: SessionDescription.Type) =
        setDescription(SessionDescription(type, payload.body), local = false)

    private suspend fun setDescription(description: SessionDescription, local: Boolean) = suspendCancellableCoroutine { continuation ->
        val observer = object : SdpObserverAdapter {
            override fun onSetSuccess() = continuation.resume(Unit)
            override fun onSetFailure(error: String) = continuation.resumeWithException(CallFailure("SDP set failed"))
        }
        if (local) {
            peer?.setLocalDescription(observer, description)
                ?: continuation.resumeWithException(CallFailure("Peer connection is not initialized"))
        } else {
            peer?.setRemoteDescription(observer, description)
                ?: continuation.resumeWithException(CallFailure("Peer connection is not initialized"))
        }
    }

    private inner class Observer : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
            Log.i(TAG, "ICE gathering: ${state.name}")
            if (state == PeerConnection.IceGatheringState.COMPLETE) iceGathered.complete(Unit)
        }
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
        override fun onAddStream(stream: org.webrtc.MediaStream) = Unit
        override fun onRemoveStream(stream: org.webrtc.MediaStream) = Unit
        override fun onDataChannel(channel: org.webrtc.DataChannel) = Unit
        override fun onRenegotiationNeeded() = Unit

        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            if (closed.get()) return
            Log.i(TAG, "ICE connection: ${state.name}")
            when (state) {
                PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> signalConnected()
                PeerConnection.IceConnectionState.FAILED -> scope.launch { onError(CallFailure("ICE connection failed")) }
                else -> Unit
            }
        }

        override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
            if (closed.get()) return
            when (state) {
                PeerConnection.PeerConnectionState.CONNECTED -> signalConnected()
                PeerConnection.PeerConnectionState.FAILED -> scope.launch { onError(CallFailure("Peer connection failed")) }
                else -> Unit
            }
        }

        override fun onIceCandidate(candidate: IceCandidate) {
            if (closed.get()) return
            if (" typ relay" in candidate.sdp) Log.i(TAG, "Local relay candidate gathered")
            else Log.w(TAG, "Non-relay local candidate emitted")
        }

        override fun onTrack(transceiver: org.webrtc.RtpTransceiver) {
            val track = transceiver.receiver.track()
            if (track is VideoTrack) {
                remoteVideoTrack = track
                Log.i(TAG, "Remote video track received")
                synchronized(renderers) {
                    renderers.forEach { (renderer, remote) ->
                        if (remote) track.addSink(renderer)
                    }
                }
            } else if (track is AudioTrack) {
                Log.i(TAG, "Remote audio track received")
            }
        }
    }

    private inner class CameraEvents : CameraVideoCapturer.CameraEventsHandler {
        override fun onCameraError(description: String) = disableCamera()
        override fun onCameraDisconnected() = disableCamera()
        override fun onCameraFreezed(description: String) = disableCamera()
        override fun onCameraOpening(cameraName: String) = Unit
        override fun onCameraClosed() = Unit

        override fun onFirstFrameAvailable() {
            Log.i(TAG, "Local camera frame available")
        }
    }

    private fun disableCamera() {
        if (closed.get()) return
        runCatching { capturer?.stopCapture() }
        videoTrack?.setEnabled(false)
        Log.w(TAG, "Camera unavailable; continuing without local video")
    }

    private fun signalConnected() {
        if (!connected.compareAndSet(false, true)) return
        verifyRelayOnly()
        scope.launch { onConnected() }
    }

    private fun verifyRelayOnly(attempt: Int = 0) {
        peer?.getStats { report ->
            if (closed.get()) return@getStats
            val stats = report.statsMap.values
            val pairs = stats.filter { it.type == "candidate-pair" }
            val pair = pairs.firstOrNull { it.members["nominated"] == true || it.members["nominated"] == "true" }
                ?: pairs.firstOrNull { it.members["state"] == "succeeded" }
            val local = stats.firstOrNull { it.id == pair?.members?.get("localCandidateId") }
            if (pair == null || local == null) {
                if (attempt < 3) scope.launch {
                    delay(1_000)
                    verifyRelayOnly(attempt + 1)
                }
                return@getStats
            }
            when (local.members["candidateType"]) {
                "relay" -> Log.i(TAG, "Relay-only ICE connection verified")
                else -> onError(CallFailure("Non-relay ICE candidate selected"))
            }
        }
    }

    private interface SdpObserverAdapter : org.webrtc.SdpObserver {
        override fun onCreateSuccess(description: SessionDescription) = Unit
        override fun onCreateFailure(error: String) = Unit
        override fun onSetSuccess() = Unit
        override fun onSetFailure(error: String) = Unit
    }

    companion object {
        private const val TAG = "AmiCall"
        @Volatile private var initialized = false

        @Synchronized
        private fun initializeLibrary(context: Context) {
            if (initialized) return
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions(),
            )
            initialized = true
        }
    }
}

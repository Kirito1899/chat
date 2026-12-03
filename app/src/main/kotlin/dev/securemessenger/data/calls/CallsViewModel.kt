package dev.securemessenger.data.calls

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.securemessenger.shared.UserResponse
import javax.inject.Inject

@HiltViewModel
class CallsViewModel @Inject constructor(
    private val calls: CallManager,
) : ViewModel() {
    val state = calls.state

    fun startCall(peer: UserResponse) = calls.startCall(peer)
    fun acceptCall() = calls.acceptCall()
    fun rejectCall() = calls.rejectCall()
    fun endCall() = calls.endCall()
    fun dismissError() = calls.dismissError()
    fun toggleMute() = calls.toggleMute()
    fun toggleVideo() = calls.toggleVideo()
    fun toggleSpeaker() = calls.toggleSpeaker()
    fun attachRenderer(renderer: org.webrtc.SurfaceViewRenderer, remote: Boolean) = calls.attachRenderer(renderer, remote)
    fun detachRenderer(renderer: org.webrtc.SurfaceViewRenderer) = calls.detachRenderer(renderer)
    fun permissionDenied() = calls.permissionDenied()
}

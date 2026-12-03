package dev.securemessenger.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.securemessenger.data.remote.ApiException
import dev.securemessenger.data.updates.UpdateManager
import dev.securemessenger.shared.UpdateManifest
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class UpdateUiState(
    val available: UpdateManifest? = null,
    val checking: Boolean = false,
    val busy: Boolean = false,
    val downloadedBytes: Long = 0,
    val downloadedFile: File? = null,
    val info: String? = null,
    val error: String? = null,
)

@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val updates: UpdateManager,
) : ViewModel() {
    private val mutableState = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = mutableState.asStateFlow()

    fun check(manual: Boolean = false) {
        if (mutableState.value.checking || mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(checking = true, error = null, info = null)
        viewModelScope.launch {
            try {
                val available = updates.check()
                mutableState.value = mutableState.value.copy(
                    available = available,
                    info = when {
                        available != null -> "UPDATE_AVAILABLE"
                        manual -> "NO_UPDATES"
                        else -> null
                    },
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: ApiException) {
                if (manual) mutableState.value = mutableState.value.copy(error = error.code)
            } catch (_: Exception) {
                if (manual) mutableState.value = mutableState.value.copy(error = "UPDATE_CHECK_FAILED")
            } finally {
                mutableState.value = mutableState.value.copy(checking = false)
            }
        }
    }

    fun downloadAndInstall() {
        val current = mutableState.value
        if (current.busy) return
        current.downloadedFile?.let { file ->
            if (updates.canInstall()) updates.install(file) else updates.openInstallSettings()
            return
        }
        val manifest = current.available ?: return
        if (!updates.canInstall()) {
            updates.openInstallSettings()
            mutableState.value = current.copy(info = "INSTALL_PERMISSION_REQUIRED")
            return
        }
        mutableState.value = current.copy(busy = true, downloadedBytes = 0, error = null, info = null)
        viewModelScope.launch {
            var lastReported = 0L
            try {
                val file = updates.download(manifest) { bytes ->
                    if (bytes - lastReported >= 256 * 1024 || bytes == manifest.sizeBytes) {
                        lastReported = bytes
                        mutableState.value = mutableState.value.copy(downloadedBytes = bytes)
                    }
                }
                mutableState.value = mutableState.value.copy(
                    downloadedFile = file,
                    downloadedBytes = manifest.sizeBytes,
                    info = "UPDATE_READY",
                )
                updates.install(file)
            } catch (error: CancellationException) {
                throw error
            } catch (error: ApiException) {
                mutableState.value = mutableState.value.copy(error = error.code)
            } catch (_: IOException) {
                mutableState.value = mutableState.value.copy(error = "UPDATE_DOWNLOAD_FAILED")
            } catch (_: Exception) {
                mutableState.value = mutableState.value.copy(error = "UPDATE_VERIFICATION_FAILED")
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }
}

package dev.securemessenger.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.securemessenger.data.AuthRepository
import dev.securemessenger.data.AvatarRepository
import dev.securemessenger.data.remote.ApiException
import dev.securemessenger.shared.UserProfileResponse
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(-90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
    }
    return if (matrix.isIdentity) source else {
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
}

internal fun editAvatarCrop(
    source: Bitmap,
    rotation: Int,
    cropScale: Float,
    centerX: Float,
    centerY: Float,
): Bitmap {
    val angle = ((rotation % 360) + 360) % 360
    val rotated = if (angle == 0) source else {
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { setRotate(angle.toFloat()) }, true)
    }
    val side = (minOf(rotated.width, rotated.height) * cropScale.coerceIn(0.2f, 1f)).toInt().coerceAtLeast(1)
    val left = ((rotated.width - side) * centerX.coerceIn(0f, 1f)).toInt()
    val top = ((rotated.height - side) * centerY.coerceIn(0f, 1f)).toInt()
    val cropped = if (left == 0 && top == 0 && side == rotated.width && side == rotated.height) {
        rotated
    } else {
        Bitmap.createBitmap(rotated, left, top, side, side)
    }
    if (cropped !== rotated && rotated !== source) rotated.recycle()
    return cropped
}

data class ProfileUiState(
    val profile: UserProfileResponse? = null,
    val displayName: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    val passwordChangeId: Int = 0,
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val accounts: AuthRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = mutableState.asStateFlow()

    fun load() = run {
        val profile = accounts.profile()
        mutableState.value = mutableState.value.copy(profile = profile, displayName = profile.displayName)
    }

    fun reset() {
        mutableState.value = ProfileUiState()
    }

    fun updateDisplayName(value: String) {
        mutableState.value = mutableState.value.copy(displayName = value, error = null, info = null)
    }

    fun saveDisplayName() = run {
        val profile = accounts.updateProfile(mutableState.value.displayName)
        mutableState.value = mutableState.value.copy(profile = profile, displayName = profile.displayName, info = "PROFILE_SAVED")
    }

    fun updateAvatar(
        uri: Uri,
        rotation: Int = 0,
        cropScale: Float = 1f,
        centerX: Float = 0.5f,
        centerY: Float = 0.5f,
    ) = run {
        val bytes = readAvatar(uri, rotation, cropScale, centerX, centerY)
        val profile = accounts.updateAvatar(bytes)
        mutableState.value = mutableState.value.copy(profile = profile, info = "AVATAR_SAVED")
    }

    fun removeAvatar() = run {
        val profile = accounts.deleteAvatar()
        mutableState.value = mutableState.value.copy(profile = profile, info = "AVATAR_REMOVED")
    }

    fun changePassword(currentPassword: String, newPassword: String) = run {
        accounts.changePassword(currentPassword, newPassword)
        mutableState.value = mutableState.value.copy(
            info = "PASSWORD_CHANGED",
            passwordChangeId = mutableState.value.passwordChangeId + 1,
        )
    }

    private fun run(block: suspend () -> Unit) {
        if (mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(busy = true, error = null, info = null)
        viewModelScope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: ApiException) {
                mutableState.value = mutableState.value.copy(error = error.code)
            } catch (_: IOException) {
                mutableState.value = mutableState.value.copy(error = "NETWORK_ERROR")
            } catch (_: Exception) {
                mutableState.value = mutableState.value.copy(error = "PROFILE_SAVE_FAILED")
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    private fun readAvatar(
        uri: Uri,
        rotation: Int,
        cropScale: Float,
        centerX: Float,
        centerY: Float,
    ): ByteArray {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Avatar cannot be decoded")
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= 1024) sampleSize *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val source = context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, options)
        } ?: throw IOException("Avatar cannot be read")
        val maxDimension = maxOf(source.width, source.height)
        if (maxDimension <= 0) throw IOException("Avatar cannot be decoded")
        val scale = minOf(1f, 1024f / maxDimension)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            source
        }
        val oriented = applyExifOrientation(scaled, orientation)
        val edited = editAvatarCrop(oriented, rotation, cropScale, centerX, centerY)
        val output = ByteArrayOutputStream()
        if (!edited.compress(Bitmap.CompressFormat.JPEG, 90, output)) throw IOException("Avatar cannot be encoded")
        if (edited !== oriented) edited.recycle()
        if (oriented !== scaled) oriented.recycle()
        if (scaled !== source) scaled.recycle()
        source.recycle()
        return output.toByteArray()
    }
}

@HiltViewModel
class AvatarViewModel @Inject constructor(
    private val avatars: AvatarRepository,
) : ViewModel() {
    private val mutableAvatars = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val values: StateFlow<Map<String, ByteArray>> = mutableAvatars.asStateFlow()
    private val requestedVersions = mutableMapOf<String, Long>()

    fun load(username: String, version: Long) {
        if (requestedVersions[username] == version) return
        requestedVersions[username] = version
        if (version <= 0) {
            mutableAvatars.value = mutableAvatars.value - username
            return
        }
        viewModelScope.launch {
            try {
                val value = avatars.get(username, version)
                if (requestedVersions[username] == version) {
                    mutableAvatars.value = if (value == null) {
                        mutableAvatars.value - username
                    } else {
                        mutableAvatars.value + (username to value)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
            }
        }
    }
}

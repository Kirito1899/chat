package dev.securemessenger.data.updates

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.securemessenger.BuildConfig
import dev.securemessenger.data.remote.ApiException
import dev.securemessenger.data.remote.MessengerApi
import dev.securemessenger.shared.UpdateManifest
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: MessengerApi,
) {
    suspend fun check(): UpdateManifest? {
        val manifest = try {
            api.updateManifest(BuildConfig.UPDATE_VARIANT)
        } catch (error: ApiException) {
            if (error.code == "UPDATE_NOT_FOUND") return null else throw error
        }
        require(manifest.variant == BuildConfig.UPDATE_VARIANT) { "Update variant mismatch" }
        require(manifest.versionCode >= 0 && manifest.versionName.length <= 40) { "Invalid update version" }
        require(manifest.sha256.matches(Regex("[0-9a-f]{64}"))) { "Invalid update digest" }
        require(manifest.sizeBytes in 1..MAX_UPDATE_BYTES) { "Invalid update size" }
        return manifest.takeIf { it.versionCode > BuildConfig.VERSION_CODE }
    }

    suspend fun download(manifest: UpdateManifest, onProgress: (Long) -> Unit): File {
        val directory = File(context.filesDir, "updates")
        val finalFile = File(directory, "ami-${manifest.versionCode}.apk")
        if (!finalFile.isFile || !validFile(finalFile, manifest)) {
            val temporary = File(directory, "ami-${manifest.versionCode}.download")
            temporary.delete()
            try {
                api.downloadUpdate(manifest.variant, temporary, onProgress)
                require(validFile(temporary, manifest)) { "Update integrity check failed" }
                if (!temporary.renameTo(finalFile)) throw IllegalStateException("Cannot finalize update")
            } finally {
                if (temporary.exists()) temporary.delete()
            }
        }
        verifyPackage(finalFile)
        return finalFile
    }

    fun canInstall(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallSettings() {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun install(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }

    private fun validFile(file: File, manifest: UpdateManifest): Boolean {
        if (!file.isFile || file.length() != manifest.sizeBytes) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == manifest.sha256
    }

    private fun verifyPackage(file: File) {
        val manager = context.packageManager
        val archive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
        } ?: throw SecurityException("Update package cannot be read")
        require(archive.packageName == context.packageName) { "Update application id differs" }
        val current = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        require(certificateDigests(archive) == certificateDigests(current)) { "Update signing certificate differs" }
    }

    private fun certificateDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            requireNotNull(info.signingInfo).apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            requireNotNull(info.signatures)
        }
        return signatures.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private companion object {
        const val MAX_UPDATE_BYTES = 300L * 1024 * 1024
    }
}

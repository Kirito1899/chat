package dev.securemessenger.ui

import android.os.Build
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.securemessenger.BuildConfig

@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onLogout: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
    updateViewModel: UpdateViewModel = hiltViewModel(),
) {
    BackHandler(onBack = onBack)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val profile = state.profile
    var currentPassword by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var passwordError by rememberSaveable { mutableStateOf<String?>(null) }
    var editingUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        editingUri = uri
    }
    LaunchedEffect(state.passwordChangeId) {
        if (state.passwordChangeId > 0) {
            currentPassword = ""
            newPassword = ""
            confirmPassword = ""
            passwordError = null
        }
    }
    editingUri?.let { uri ->
        AvatarEditorDialog(
            uri = uri,
            onDismiss = { editingUri = null },
            onSave = { rotation, cropScale, centerX, centerY ->
                viewModel.updateAvatar(uri, rotation, cropScale, centerX, centerY)
                editingUri = null
            },
        )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).testTag("profile_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.testTag("profile_back")) { Text("Назад") }
            Text("Профиль", style = MaterialTheme.typography.headlineSmall)
        }
        if (profile == null) {
            if (state.busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            state.error?.let { Text(profileMessage(it), color = MaterialTheme.colorScheme.error) }
            return@Column
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            ChatAvatar(
                label = profile.displayName.ifBlank { profile.username },
                username = profile.username,
                avatarVersion = profile.avatarVersion,
                modifier = Modifier.size(112.dp).testTag("profile_avatar"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    onClick = {
                        picker.launch(
                            PickVisualMediaRequest.Builder()
                                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                .build(),
                        )
                    },
                    enabled = !state.busy,
                    modifier = Modifier.testTag("change_avatar"),
                ) { Text(if (profile.avatarVersion > 0) "Изменить фото" else "Добавить фото") }
                if (profile.avatarVersion > 0) {
                    TextButton(onClick = viewModel::removeAvatar, enabled = !state.busy) { Text("Удалить фото") }
                }
            }
        }
        OutlinedTextField(
            value = state.displayName,
            onValueChange = viewModel::updateDisplayName,
            label = { Text("Отображаемое имя") },
            supportingText = { Text("До 40 символов. Можно оставить пустым.") },
            singleLine = true,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().testTag("display_name_input"),
        )
        Button(
            onClick = viewModel::saveDisplayName,
            enabled = !state.busy && state.displayName.length <= 40,
            modifier = Modifier.fillMaxWidth().testTag("save_profile"),
        ) { Text("Сохранить профиль") }
        Text("@${profile.username}", style = MaterialTheme.typography.bodyLarge)
        Text(profile.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.info?.let { Text(profileMessage(it), color = MaterialTheme.colorScheme.primary) }
        state.error?.let { Text(profileMessage(it), color = MaterialTheme.colorScheme.error) }
        HorizontalDivider()
        Text("Смена пароля", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = currentPassword,
            onValueChange = { currentPassword = it; passwordError = null },
            label = { Text("Текущий пароль") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("current_password"),
        )
        OutlinedTextField(
            value = newPassword,
            onValueChange = { newPassword = it; passwordError = null },
            label = { Text("Новый пароль") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("new_password"),
        )
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = { confirmPassword = it; passwordError = null },
            label = { Text("Повторите новый пароль") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("confirm_password"),
        )
        passwordError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                if (newPassword != confirmPassword) {
                    passwordError = "Пароли не совпадают"
                } else {
                    viewModel.changePassword(currentPassword, newPassword)
                }
            },
            enabled = !state.busy && currentPassword.isNotBlank() && newPassword.isNotBlank() && confirmPassword.isNotBlank(),
            modifier = Modifier.fillMaxWidth().testTag("change_password"),
        ) { Text("Изменить пароль") }
        HorizontalDivider()
        Text("Обновление Ami", style = MaterialTheme.typography.titleLarge)
        Text("Установлена версия ${BuildConfig.VERSION_NAME}")
        updateState.available?.let { update ->
            Text("Доступна версия ${update.versionName}", color = MaterialTheme.colorScheme.primary)
            Button(
                onClick = updateViewModel::downloadAndInstall,
                enabled = !updateState.busy,
                modifier = Modifier.fillMaxWidth().testTag("profile_download_update"),
            ) {
                Text(
                    if (updateState.busy) {
                        "Скачано ${updateState.downloadedBytes / 1024 / 1024} из ${update.sizeBytes / 1024 / 1024} МБ"
                    } else {
                        "Скачать и установить"
                    },
                )
            }
        }
        TextButton(
            onClick = { updateViewModel.check(manual = true) },
            enabled = !updateState.checking && !updateState.busy,
            modifier = Modifier.testTag("check_updates"),
        ) { Text(if (updateState.checking) "Проверка…" else "Проверить обновление") }
        updateState.info?.let { Text(updateMessage(it), color = MaterialTheme.colorScheme.primary) }
        updateState.error?.let { Text(updateMessage(it), color = MaterialTheme.colorScheme.error) }
        HorizontalDivider()
        Text("Это устройство", style = MaterialTheme.typography.titleMedium)
        Text("ID: ${profile.deviceId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "Ami ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onLogout, modifier = Modifier.testTag("profile_logout")) { Text("Выйти из аккаунта") }
    }
}

private fun updateMessage(code: String): String = when (code) {
    "NO_UPDATES" -> "Установлена последняя версия"
    "UPDATE_AVAILABLE" -> "Доступно новое обновление"
    "INSTALL_PERMISSION_REQUIRED" -> "Разрешите установку из этого источника и нажмите кнопку ещё раз"
    "UPDATE_READY" -> "Обновление скачано и проверено"
    "UPDATE_DOWNLOAD_FAILED" -> "Не удалось скачать обновление"
    "UPDATE_VERIFICATION_FAILED" -> "Обновление не прошло проверку целостности или подписи"
    else -> "Не удалось проверить обновления"
}

private fun profileMessage(code: String): String = when (code) {
    "PROFILE_SAVED" -> "Профиль сохранён"
    "AVATAR_SAVED" -> "Фото обновлено"
    "AVATAR_REMOVED" -> "Фото удалено"
    "PASSWORD_CHANGED" -> "Пароль изменён. Другие сессии завершены."
    "INVALID_CREDENTIALS" -> "Текущий пароль неверен"
    "PASSWORD_TOO_SHORT" -> "Новый пароль слишком короткий"
    "PASSWORD_TOO_LONG" -> "Новый пароль слишком длинный"
    "INVALID_DISPLAY_NAME" -> "Некорректное отображаемое имя"
    "INVALID_AVATAR" -> "Выберите корректное изображение"
    "NETWORK_ERROR" -> "Сервер недоступен"
    else -> "Не удалось сохранить изменения"
}

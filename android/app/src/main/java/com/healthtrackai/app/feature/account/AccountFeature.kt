package com.healthtrackai.app.feature.account

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

import androidx.compose.material.icons.rounded.Refresh

import androidx.compose.material.icons.automirrored.rounded.ArrowBack

import com.healthtrackai.app.core.presentation.UiStrings
import com.healthtrackai.app.core.presentation.AndroidUiStrings
import androidx.compose.ui.res.stringResource
import com.healthtrackai.app.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.feature.auth.AuthFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.auth.AuthUserDto
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import java.time.Instant

private val Teal: Color
    @Composable get() = MaterialTheme.colorScheme.primary
private val Ink: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface
private val Muted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val AccountExportJson = Json { prettyPrint = true }

data class AccountUiState(
    val user: AuthUserDto? = null,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSigningOut: Boolean = false,
    val isExporting: Boolean = false,
    val isDeletingAccount: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val verification: ContactVerificationState = ContactVerificationState(),
)

sealed interface AccountUiEvent {
    data object Load : AccountUiEvent
    data object Refresh : AccountUiEvent
    data class SaveFullName(val fullName: String) : AccountUiEvent
    data object SignOut : AccountUiEvent
    data object SignOutAll : AccountUiEvent
    data object ExportData : AccountUiEvent
    data class DeleteAccount(val password: String) : AccountUiEvent
    data object RequestVerification : AccountUiEvent
    data object ResendVerification : AccountUiEvent
    data object ConfirmVerification : AccountUiEvent
    data object CancelVerification : AccountUiEvent
    data class VerificationCodeChanged(val code: String) : AccountUiEvent
}

sealed interface AccountUiEffect {
    data class SignedOut(val message: String?) : AccountUiEffect
    data class ExportReady(val suggestedName: String, val jsonContent: String) : AccountUiEffect
}

class AccountViewModel(
    private val repository: AuthRepository,
    private val strings: UiStrings,
    private val now: () -> Instant = { Instant.now() },
) : ViewModel() {
    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()
    private val effectChannel = Channel<AccountUiEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()
    private var verificationJob: Job? = null

    init {
        onEvent(AccountUiEvent.Load)
    }

    fun onEvent(event: AccountUiEvent) {
        when (event) {
            AccountUiEvent.Load, AccountUiEvent.Refresh -> load()
            is AccountUiEvent.SaveFullName -> saveFullName(event.fullName)
            AccountUiEvent.SignOut -> signOut(allDevices = false)
            AccountUiEvent.SignOutAll -> signOut(allDevices = true)
            AccountUiEvent.ExportData -> exportData()
            is AccountUiEvent.DeleteAccount -> deleteAccount(event.password)
            AccountUiEvent.RequestVerification -> verifyContact(requestNew = true)
            AccountUiEvent.ResendVerification -> verifyContact(requestNew = false)
            AccountUiEvent.ConfirmVerification -> confirmContact()
            AccountUiEvent.CancelVerification -> cancelVerification()
            is AccountUiEvent.VerificationCodeChanged -> {
                if (!_uiState.value.verification.isWorking) updateVerification {
                    copy(code = event.code.filter { it in '0'..'9' }.take(6), errorMessage = null)
                }
            }
        }
    }

    private fun load() {
        if (_uiState.value.isLoading || _uiState.value.isSigningOut || _uiState.value.verification.isWorking) return
        cancelVerification()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                _uiState.value = AccountUiState(user = repository.currentUser(), isLoading = false)
            } catch (failure: AuthFailure) {
                _uiState.value = AccountUiState(isLoading = false, errorMessage = failure.message)
            }
        }
    }

    private fun saveFullName(value: String) {
        val name = value.trim()
        if (name.codePointCount(0, name.length) !in 2..80) {
            _uiState.value = _uiState.value.copy(errorMessage = strings.get(R.string.ui_auth_name_invalid))
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null)
            try {
                val user = repository.updateFullName(name)
                _uiState.value = _uiState.value.copy(user = user, isSaving = false)
            } catch (failure: AuthFailure) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
            }
        }
    }

    private fun signOut(allDevices: Boolean) {
        if (_uiState.value.isSigningOut) return
        cancelVerification()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSigningOut = true, errorMessage = null)
            try {
                if (allDevices) repository.signOutAll() else repository.signOut()
                _uiState.value = AccountUiState()
                effectChannel.send(AccountUiEffect.SignedOut(if (allDevices) "Đã đăng xuất khỏi tất cả thiết bị." else null))
            } catch (failure: AuthFailure) {
                if (failure.code == "SESSION_STORAGE_ERROR") {
                    _uiState.value = AccountUiState(
                        isLoading = false,
                        errorMessage = failure.message,
                    )
                } else {
                    _uiState.value = AccountUiState()
                    effectChannel.send(AccountUiEffect.SignedOut(failure.message))
                }
            }
        }
    }

    private fun exportData() {
        if (_uiState.value.isExporting || _uiState.value.isSigningOut || _uiState.value.isDeletingAccount) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isExporting = true, errorMessage = null, statusMessage = null)
            try {
                val payload: JsonObject = repository.exportPersonalData()
                val prettyJson = AccountExportJson.encodeToString(payload)
                val date = java.time.LocalDate.now().toString()
                _uiState.value = _uiState.value.copy(isExporting = false, statusMessage = "Đã chuẩn bị tệp dữ liệu cá nhân. Chọn thư mục để lưu.")
                effectChannel.send(AccountUiEffect.ExportReady("healthtrack-data-$date.json", prettyJson))
            } catch (failure: AuthFailure) {
                _uiState.value = _uiState.value.copy(isExporting = false, errorMessage = failure.message ?: "Không xuất được dữ liệu cá nhân.")
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(isExporting = false, errorMessage = "Không xuất được dữ liệu cá nhân.")
            }
        }
    }

    private fun deleteAccount(password: String) {
        if (_uiState.value.isDeletingAccount || _uiState.value.isSigningOut) return
        if (password.isBlank()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Vui lòng nhập mật khẩu hiện tại để xác nhận xóa tài khoản.")
            return
        }
        cancelVerification()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isDeletingAccount = true, errorMessage = null, statusMessage = null)
            try {
                repository.deleteAccount(password)
                _uiState.value = AccountUiState()
                effectChannel.send(AccountUiEffect.SignedOut("Tài khoản đã được xóa vĩnh viễn và toàn bộ phiên đăng nhập đã bị thu hồi."))
            } catch (failure: AuthFailure) {
                _uiState.value = _uiState.value.copy(isDeletingAccount = false, errorMessage = failure.message ?: "Không thể xóa tài khoản. Kiểm tra lại mật khẩu.")
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(isDeletingAccount = false, errorMessage = "Không thể xóa tài khoản lúc này.")
            }
        }
    }

    private fun updateVerification(update: ContactVerificationState.() -> ContactVerificationState) {
        _uiState.value = _uiState.value.copy(verification = _uiState.value.verification.update())
    }

    private fun cancelVerification() {
        verificationJob?.cancel()
        verificationJob = null
        updateVerification { ContactVerificationState() }
    }

    private fun verifyContact(requestNew: Boolean) {
        val state = _uiState.value
        if (state.user == null || state.isSigningOut || state.isLoading || state.verification.isWorking) return
        val current = state.verification
        val challenge = current.challenge
        if (!requestNew && challenge == null) return
        val nextAllowed = if (requestNew && challenge != null) current.newRequestAvailableAt() else current.resendAvailableAt()
        if (nextAllowed != null && now().isBefore(nextAllowed)) return
        updateVerification { copy(isOpen = true, isWorking = true, code = "", errorMessage = null) }
        verificationJob = viewModelScope.launch {
            try {
                val result = if (requestNew) repository.requestContactVerification()
                    else repository.resendContactVerification(challenge!!.challengeId)
                updateVerification { copy(challenge = result, isWorking = false, retryAt = null) }
            } catch (failure: AuthFailure) {
                verificationFailure(failure)
            }
        }
    }

    private fun confirmContact() {
        val state = _uiState.value
        val verification = state.verification
        val challenge = verification.challenge ?: return
        if (state.isSigningOut || verification.isWorking) return
        if (!Regex("^[0-9]{6}$").matches(verification.code)) {
            updateVerification { copy(errorMessage = strings.get(R.string.ui_auth_otp_invalid)) }
            return
        }
        updateVerification { copy(isWorking = true, errorMessage = null) }
        verificationJob = viewModelScope.launch {
            try {
                if (!repository.confirmContactVerification(challenge.challengeId, verification.code)) throw AuthFailure("SERVER_RESPONSE_INVALID")
                refreshVerifiedContact()
            } catch (failure: AuthFailure) {
                verificationFailure(failure)
            }
        }
    }

    private suspend fun refreshVerifiedContact() {
        // Clear the entered code even if reloading Me fails after a successful confirmation.
        updateVerification { ContactVerificationState() }
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        try {
            val user = repository.currentUser()
            _uiState.value = _uiState.value.copy(user = user)
            if (user == null) effectChannel.send(AccountUiEffect.SignedOut(strings.get(R.string.ui_account_sign_in_again)))
        } finally {
            _uiState.value = _uiState.value.copy(isLoading = false)
        }
    }

    private suspend fun verificationFailure(failure: AuthFailure) {
        when {
            failure.code == "AUTH_CONTACT_ALREADY_VERIFIED" -> {
                try { refreshVerifiedContact() } catch (reloadFailure: AuthFailure) { verificationFailure(reloadFailure) }
            }
            failure.httpStatus == 401 || failure.code in setOf("AUTH_REQUIRED", "AUTH_REFRESH_INVALID", "AUTH_TOKEN_INVALID", "AUTH_TOKEN_EXPIRED", "AUTH_ACCOUNT_LOCKED", "AUTH_ACCOUNT_DISABLED") -> {
                _uiState.value = AccountUiState(errorMessage = failure.message)
                effectChannel.send(AccountUiEffect.SignedOut(failure.message))
            }
            _uiState.value.verification.isOpen -> updateVerification {
                copy(isWorking = false, errorMessage = failure.message,
                    retryAt = failure.retryAfterSeconds?.let { now().plusSeconds(it.coerceIn(0, 86_400)) })
            }
            else -> _uiState.value = _uiState.value.copy(errorMessage = failure.message)
        }
    }
}

@Composable
fun AccountRoute(
    onSignIn: () -> Unit,
    onSignedOut: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val repository = remember(context) { healthTrackEntryPoint(context).authRepository() }
    val factory = remember(repository) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass != AccountViewModel::class.java) {
                    throw IllegalArgumentException("Unsupported ViewModel type: ${modelClass.name}")
                }
                return AccountViewModel(repository, AndroidUiStrings(context)) as T
            }
        }
    }
    val accountViewModel: AccountViewModel = viewModel(factory = factory)
    val state by accountViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingExportJson by remember { mutableStateOf<String?>(null) }
    val saveExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val content = pendingExportJson
        pendingExportJson = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    LaunchedEffect(accountViewModel) {
        accountViewModel.effects.collect { effect ->
            when (effect) {
                is AccountUiEffect.SignedOut -> onSignedOut(effect.message)
                is AccountUiEffect.ExportReady -> {
                    pendingExportJson = effect.jsonContent
                    runCatching { saveExportLauncher.launch(effect.suggestedName) }
                }
            }
        }
    }

    AccountScreen(
        state = state,
        onEvent = accountViewModel::onEvent,
        onSignIn = onSignIn,
        onBack = onBack,
        snackbarHostState = snackbarHostState,
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AccountScreen(
    state: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit,
    onSignIn: () -> Unit,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    var editDialogVisible by remember { mutableStateOf(false) }
    var showAccountInfo by remember { mutableStateOf(false) }
    var editedName by remember(state.user?.fullName) { mutableStateOf(state.user?.fullName.orEmpty()) }

    Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text(stringResource(R.string.profile_account_action), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = { androidx.compose.material3.IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    androidx.compose.material3.IconButton(onClick = { showAccountInfo = true }) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = "Thông tin tài khoản",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    androidx.compose.material3.IconButton(onClick = { onEvent(AccountUiEvent.Refresh) }, enabled = !state.isLoading) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh)) }
                },
                expandedHeight = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) 96.dp else 64.dp,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isLoading) {
                item {
                    com.healthtrackai.app.ui.components.HealthSkeletonCard()
                }
            } else if (state.user == null) {
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(stringResource(R.string.overview_sign_in), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text(
                                state.errorMessage ?: stringResource(R.string.ui_account_sign_in_description),
                                color = Muted,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.profile_sign_in_action))
                            }
                        }
                    }
                }
            } else {
                val user = state.user
                item {
                    AccountIdentityCard(
                        user = user,
                        onEditName = {
                            editedName = user.fullName
                            editDialogVisible = true
                        },
                    )
                }
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(stringResource(R.string.ui_account_contact), fontWeight = FontWeight.Bold, color = Ink)
                            AccountValue("Email", user.email ?: stringResource(R.string.ui_account_missing))
                            AccountValue(stringResource(R.string.ui_account_phone), user.phone ?: stringResource(R.string.ui_account_missing))
                            AccountValue(
                                stringResource(R.string.ui_account_email_status),
                                if (user.emailVerifiedAt != null) stringResource(R.string.ui_account_verified) else stringResource(R.string.ui_account_unverified),
                            )
                            AccountValue(
                                stringResource(R.string.ui_account_phone_status),
                                if (user.phoneVerifiedAt != null) stringResource(R.string.ui_account_verified) else stringResource(R.string.ui_account_unverified),
                            )
                            val contactUnverified = if (user.email != null) user.emailVerifiedAt == null
                                else user.phone != null && user.phoneVerifiedAt == null
                            if (contactUnverified) {
                                Text(stringResource(R.string.ui_account_verification_description), color = Muted)
                                Button(
                                    onClick = { onEvent(AccountUiEvent.RequestVerification) },
                                    enabled = !state.isSigningOut && !state.verification.isWorking,
                                ) {
                                    Text(if (user.email != null) stringResource(R.string.ui_account_verify_email) else stringResource(R.string.ui_account_verify_phone))
                                }
                            }
                        }
                    }
                }
                item {
                    var confirmSignOutAll by remember { mutableStateOf(false) }
                    var confirmDeleteAccount by remember { mutableStateOf(false) }
                    var deletePassword by remember { mutableStateOf("") }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { onEvent(AccountUiEvent.SignOut) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = !state.isSigningOut && !state.isDeletingAccount,
                        ) {
                            Text(if (state.isSigningOut) stringResource(R.string.ui_account_signing_out) else stringResource(R.string.ui_account_sign_out))
                        }
                        TextButton(
                            onClick = { confirmSignOutAll = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = !state.isSigningOut && !state.isDeletingAccount,
                        ) {
                            Text("Đăng xuất tất cả thiết bị")
                        }
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Quyền riêng tư & Dữ liệu cá nhân", fontWeight = FontWeight.Bold, color = Ink)
                                Text(
                                    "Tải bản sao dữ liệu hoặc xóa tài khoản của bạn.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                                androidx.compose.material3.OutlinedButton(
                                    onClick = { onEvent(AccountUiEvent.ExportData) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    enabled = !state.isExporting && !state.isSigningOut && !state.isDeletingAccount,
                                ) {
                                    Text(if (state.isExporting) "Đang chuẩn bị bản sao…" else "Tải xuống bản sao dữ liệu của tôi")
                                }
                                Button(
                                    onClick = {
                                        deletePassword = ""
                                        confirmDeleteAccount = true
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    enabled = !state.isDeletingAccount && !state.isSigningOut,
                                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                ) {
                                    Text(if (state.isDeletingAccount) "Đang xóa tài khoản…" else "Xóa vĩnh viễn tài khoản")
                                }
                            }
                        }
                    }
                    if (confirmSignOutAll) {
                        AlertDialog(
                            onDismissRequest = { confirmSignOutAll = false },
                            title = { Text("Đăng xuất tất cả thiết bị?") },
                            text = { Text("Tất cả phiên đăng nhập trên các thiết bị khác sẽ bị thu hồi ngay lập tức.") },
                            confirmButton = {
                                TextButton(onClick = {
                                    confirmSignOutAll = false
                                    onEvent(AccountUiEvent.SignOutAll)
                                }) {
                                    Text("Đăng xuất tất cả", color = MaterialTheme.colorScheme.error)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { confirmSignOutAll = false }) {
                                    Text("Hủy")
                                }
                            },
                        )
                    }
                    if (confirmDeleteAccount) {
                        AlertDialog(
                            onDismissRequest = { if (!state.isDeletingAccount) confirmDeleteAccount = false },
                            title = { Text("Xóa vĩnh viễn tài khoản?") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Hành động này sẽ vô hiệu hóa tài khoản, thu hồi mọi phiên đăng nhập và xóa tệp hồ sơ y tế đã tải lên. Không thể hoàn tác.")
                                    OutlinedTextField(
                                        value = deletePassword,
                                        onValueChange = { deletePassword = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("Nhập mật khẩu hiện tại") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        enabled = !state.isDeletingAccount,
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    enabled = deletePassword.isNotBlank() && !state.isDeletingAccount,
                                    onClick = {
                                        confirmDeleteAccount = false
                                        onEvent(AccountUiEvent.DeleteAccount(deletePassword))
                                    },
                                ) {
                                    Text("Xác nhận xóa", color = MaterialTheme.colorScheme.error)
                                }
                            },
                            dismissButton = {
                                TextButton(enabled = !state.isDeletingAccount, onClick = { confirmDeleteAccount = false }) {
                                    Text("Hủy")
                                }
                            },
                        )
                    }
                }
                state.statusMessage?.let { message ->
                    item { Text(message, color = Teal) }
                }
                state.errorMessage?.let { message ->
                    item { Text(message, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    if (showAccountInfo) {
        AlertDialog(
            onDismissRequest = { showAccountInfo = false },
            title = { Text("Tài khoản & Dữ liệu") },
            text = {
                Text(
                    "Bạn có thể đổi tên hiển thị, xác minh thông tin liên hệ, tải bản sao dữ liệu sức khỏe hoặc xóa tài khoản bất cứ lúc nào.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton(onClick = { showAccountInfo = false }) { Text("Đã hiểu") } },
        )
    }

    if (state.verification.isOpen && state.user != null) {
        ContactVerificationDialog(state.verification, onEvent)
    }

    if (editDialogVisible && state.user != null) {
        AlertDialog(
            onDismissRequest = { editDialogVisible = false },
            title = { Text(stringResource(R.string.ui_account_edit_name)) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.ui_auth_full_name)) },
                    singleLine = true,
                    enabled = !state.isSaving,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEvent(AccountUiEvent.SaveFullName(editedName))
                        if (editedName.trim().codePointCount(0, editedName.trim().length) in 2..80) {
                            editDialogVisible = false
                        }
                    },
                    enabled = !state.isSaving,
                ) {
                    Text(if (state.isSaving) stringResource(R.string.ui_overview_saving) else stringResource(R.string.ui_overview_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editDialogVisible = false }, enabled = !state.isSaving) {
                    Text(stringResource(R.string.smart_alerts_cancel))
                }
            },
        )
    }
}

@Composable
private fun AccountIdentityCard(
    user: AuthUserDto,
    onEditName: () -> Unit,
) {
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        if (largeText) {
            Column(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AccountAvatar(user.fullName)
                Text(user.fullName, style = MaterialTheme.typography.titleMedium, color = Ink,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text(stringResource(R.string.ui_account_signed_in), style = MaterialTheme.typography.bodySmall,
                    color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                TextButton(onClick = onEditName, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.smart_alerts_edit), color = Teal)
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountAvatar(user.fullName)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(user.fullName, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.ui_account_signed_in), fontSize = 12.sp, color = Muted)
                }
                TextButton(onClick = onEditName) {
                    Text(stringResource(R.string.smart_alerts_edit), color = Teal)
                }
            }
        }
    }
}

@Composable
private fun AccountAvatar(fullName: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(54.dp)) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            Text(fullName.firstOrNull()?.uppercase() ?: "?", color = Teal, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
    }
}

@Composable
private fun AccountValue(label: String, value: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Muted, style = MaterialTheme.typography.labelMedium)
        Text(
            value,
            color = Ink,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

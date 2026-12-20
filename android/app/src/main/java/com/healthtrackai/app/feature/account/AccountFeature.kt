package com.healthtrackai.app.feature.account

import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon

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

data class AccountUiState(
    val user: AuthUserDto? = null,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSigningOut: Boolean = false,
    val errorMessage: String? = null,
    val verification: ContactVerificationState = ContactVerificationState(),
)

sealed interface AccountUiEvent {
    data object Load : AccountUiEvent
    data object Refresh : AccountUiEvent
    data class SaveFullName(val fullName: String) : AccountUiEvent
    data object SignOut : AccountUiEvent
    data object SignOutAll : AccountUiEvent
    data object RequestVerification : AccountUiEvent
    data object ResendVerification : AccountUiEvent
    data object ConfirmVerification : AccountUiEvent
    data object CancelVerification : AccountUiEvent
    data class VerificationCodeChanged(val code: String) : AccountUiEvent
}

sealed interface AccountUiEffect {
    data class SignedOut(val message: String?) : AccountUiEffect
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

    LaunchedEffect(accountViewModel) {
        accountViewModel.effects.collect { effect ->
            when (effect) {
                is AccountUiEffect.SignedOut -> onSignedOut(effect.message)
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
    var editedName by remember(state.user?.fullName) { mutableStateOf(state.user?.fullName.orEmpty()) }

    Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text(stringResource(R.string.profile_account_action), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { androidx.compose.material3.IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = { androidx.compose.material3.IconButton(onClick = { onEvent(AccountUiEvent.Refresh) }, enabled = !state.isLoading) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh)) } },
                expandedHeight = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) 128.dp else 64.dp,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Text(stringResource(R.string.ui_account_description), style = MaterialTheme.typography.bodyMedium, color = Muted) }
            if (state.isLoading) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        Column(
                            Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(color = Teal)
                            Text(stringResource(R.string.ui_account_loading), color = Muted)
                        }
                    }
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
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                    Text(
                        stringResource(R.string.ui_account_help),
                        fontSize = 12.sp,
                        color = Muted,
                        lineHeight = 18.sp,
                    )
                }
                item {
                    var confirmSignOutAll by remember { mutableStateOf(false) }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onEvent(AccountUiEvent.SignOut) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = !state.isSigningOut,
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                            ),
                        ) {
                            Text(if (state.isSigningOut) stringResource(R.string.ui_account_signing_out) else stringResource(R.string.ui_account_sign_out))
                        }
                        androidx.compose.material3.OutlinedButton(
                            onClick = { confirmSignOutAll = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = !state.isSigningOut,
                        ) {
                            Text("Đăng xuất tất cả thiết bị", color = MaterialTheme.colorScheme.error)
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
                }
                state.errorMessage?.let { message ->
                    item { Text(message, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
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
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, color = Muted, style = MaterialTheme.typography.bodySmall)
            Text(value, color = Ink, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
    } else {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(0.4f), color = Muted, fontSize = 13.sp)
            Text(value, Modifier.weight(0.6f), color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

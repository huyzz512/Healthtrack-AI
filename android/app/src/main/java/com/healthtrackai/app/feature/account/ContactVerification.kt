package com.healthtrackai.app.feature.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.feature.auth.AuthChallengeDto
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay

data class ContactVerificationState(
    val isOpen: Boolean = false,
    val isWorking: Boolean = false,
    val challenge: AuthChallengeDto? = null,
    val code: String = "",
    val errorMessage: String? = null,
    val retryAt: Instant? = null,
) {
    fun resendAvailableAt(): Instant? = listOfNotNull(parse(challenge?.resendAvailableAt), retryAt).maxOrNull()
    // Last attempt = expiresAt - 5 minutes; new request after 15 quiet minutes.
    fun newRequestAvailableAt(): Instant? = listOfNotNull(parse(challenge?.expiresAt)?.plusSeconds(600), retryAt).maxOrNull()
    fun expiresAt(): Instant? = parse(challenge?.expiresAt)
    private fun parse(value: String?): Instant? = value?.let { runCatching { Instant.parse(it) }.getOrNull() }
}

@Composable
internal fun ContactVerificationDialog(state: ContactVerificationState, onEvent: (AccountUiEvent) -> Unit) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) { delay(1_000); now = Instant.now() }
    }
    fun waitSeconds(until: Instant?): Long = until?.let { ((Duration.between(now, it).toMillis() + 999) / 1_000).coerceAtLeast(0) } ?: 0
    val challenge = state.challenge
    val exhausted = challenge?.resendsRemaining == 0
    val resendWait = waitSeconds(if (exhausted) state.newRequestAvailableAt() else state.resendAvailableAt())
    val expiryWait = waitSeconds(state.expiresAt())
    AlertDialog(
        onDismissRequest = { onEvent(AccountUiEvent.CancelVerification) },
        title = { Text("Xác minh thông tin liên hệ") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Bạn có thể đóng cửa sổ này và tiếp tục sử dụng tài khoản.")
                if (challenge != null) {
                    Text("Nhập mã 6 chữ số gửi đến email/số điện thoại đăng ký. Nếu chưa nhận được mã, bạn có thể yêu cầu gửi lại.")
                    Text(if (expiryWait > 0) "Mã hết hạn sau ${expiryWait}s." else "Mã đã hết hạn. Hãy yêu cầu mã mới.")
                    OutlinedTextField(
                        value = state.code,
                        onValueChange = { onEvent(AccountUiEvent.VerificationCodeChanged(it)) },
                        label = { Text("Mã OTP") },
                        singleLine = true,
                        enabled = !state.isWorking,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    )
                    Text("Số lần gửi lại còn lại: ${challenge.resendsRemaining}")
                    TextButton(
                        enabled = !state.isWorking && resendWait == 0L,
                        onClick = { onEvent(if (exhausted) AccountUiEvent.RequestVerification else AccountUiEvent.ResendVerification) },
                    ) {
                        Text(when {
                            resendWait > 0 -> "Có thể yêu cầu mã sau ${resendWait}s"
                            exhausted -> "Yêu cầu mã mới"
                            else -> "Gửi lại mã OTP"
                        })
                    }
                } else if (state.isWorking) {
                    Text("Đang yêu cầu mã xác minh…")
                } else {
                    TextButton(
                        onClick = { onEvent(AccountUiEvent.RequestVerification) },
                        enabled = resendWait == 0L,
                    ) { Text(if (resendWait > 0) "Thử lại sau ${resendWait}s" else "Thử yêu cầu mã lại") }
                }
                state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onEvent(AccountUiEvent.ConfirmVerification) },
                enabled = !state.isWorking && challenge != null && state.code.length == 6 && expiryWait > 0,
            ) { Text(if (state.isWorking) "Đang xử lý…" else "Xác minh") }
        },
        dismissButton = { TextButton(onClick = { onEvent(AccountUiEvent.CancelVerification) }) { Text("Để sau") } },
    )
}

package com.healthtrackai.app.feature.aiassistant

import com.healthtrackai.app.core.presentation.formatHealthLocalTime

import com.healthtrackai.app.core.presentation.UiStrings
import com.healthtrackai.app.core.presentation.AndroidUiStrings
import androidx.compose.ui.res.stringResource
import com.healthtrackai.app.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.core.network.contract.apiFailureMessage
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import retrofit2.Response
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class AiChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val createdAt: String? = null,
    val provider: String? = null,
)

internal val aiSelectableContextSections = listOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "NUTRITION", "MOOD")
private val aiUserInputSourceFields = mapOf(
    "BODY_METRICS" to "bodySource",
    "VITAL_SIGNS" to "vitalsSource",
    "ACTIVITY" to "activitySource",
)

data class AiUiState(
    val loading: Boolean = true, val sending: Boolean = false, val options: JsonObject? = null,
    val consents: List<JsonObject> = emptyList(), val mode: String = "GENERAL", val prompt: String = "",
    val preview: JsonObject? = null, val answer: String? = null, val statusMessage: String? = null,
    val error: String? = null,
    val savedConversationId: String? = null, val savedConversationVersion: Int? = null,
    val useSavedHistory: Boolean = false, val includePriorMessages: Boolean = false,
    val selectedSections: Set<String> = setOf("NUTRITION", "MOOD"),
    val contextDays: Long = 7L,
    val conversations: List<JsonObject> = emptyList(),
    val threadMessages: List<AiChatMessage> = emptyList(),
    val loadingConversations: Boolean = false,
)

data class AiProviderState(val provider: String, val model: String, val ready: Boolean)

/** Capabilities contain the protocol identifier; policy.provider is only a display name. */
internal fun aiProviderState(options: JsonObject?): AiProviderState {
    val capabilities = options?.obj("capabilities")
    val provider = capabilities?.str("provider") ?: "unknown"
    return AiProviderState(
        provider = provider,
        model = capabilities?.str("model") ?: options?.obj("policies")?.obj("provider")?.str("model").orEmpty(),
        ready = when (provider) {
            "openai" -> capabilities?.bool("realProviderConfigured") == true
            "mock" -> true
            else -> false
        },
    )
}

private object DefaultAiUiStrings : UiStrings {
    override fun get(id: Int, vararg args: Any): String = when (id) {
        R.string.ui_ai_budget_exceeded -> "Đã chạm giới hạn sử dụng AI. Hãy thử lại sau."
        R.string.ui_ai_rate_limited -> "Bạn gửi yêu cầu AI quá nhanh. Hãy thử lại sau."
        R.string.ui_ai_capacity_unavailable -> "Dịch vụ AI đang bận. Hãy thử lại sau."
        R.string.ui_ai_prompt_required -> "Nhập câu hỏi trước khi gửi."
        R.string.ui_ai_preview_required -> "Hãy xem trước dữ liệu được chia sẻ trước khi gửi."
        R.string.ui_ai_turn_missing -> "Máy chủ không trả mã lượt AI."
        R.string.ui_ai_turn_pending -> "Yêu cầu vẫn đang xử lý. Bấm gửi lại để tiếp tục kiểm tra cùng lượt, tránh tạo yêu cầu tính phí trùng."
        R.string.ui_ai_answer_empty -> "Lượt đã kết thúc nhưng chưa có nội dung trả lời."
        R.string.ui_ai_history_sync_error -> "Không đọc được phiên bản cuộc trò chuyện."
        R.string.ui_ai_send_error -> "Không gửi được yêu cầu AI."
        R.string.ui_ai_policy_load_error -> "Không tải được chính sách AI."
        R.string.ui_ai_consent_error -> "Không cập nhật được đồng ý AI."
        R.string.ui_ai_consent_sent -> "Đã cập nhật đồng ý chia sẻ dữ liệu sức khỏe."
        R.string.ui_ai_consent_revoked -> "Đã thu hồi đồng ý chia sẻ dữ liệu sức khỏe."
        R.string.ui_ai_preview_ready -> "Đã chuẩn bị bản xem trước dữ liệu."
        else -> ""
    }

    override fun quantity(id: Int, count: Int, vararg args: Any): String = count.toString()
}

class AiAssistantViewModel(
    private val api: PhaseApi,
    private val auth: AuthRepository,
    private val strings: UiStrings = DefaultAiUiStrings,
) : ViewModel() {
    private val mutable = MutableStateFlow(AiUiState())
    val state = mutable.asStateFlow()
    private var pendingTurnKey: String? = null
    private var pendingTurnSignature: String? = null
    private var pendingTurnBody: JsonObject? = null
    private var pendingConversationKey: String? = null
    private var pendingConversationSignature: String? = null
    private fun aiMessage(code: String): String = when (code) {
        "AI_BUDGET_EXCEEDED" -> strings.get(R.string.ui_ai_budget_exceeded)
        "AI_RATE_LIMITED" -> strings.get(R.string.ui_ai_rate_limited)
        "AI_CAPACITY_UNAVAILABLE" -> strings.get(R.string.ui_ai_capacity_unavailable)
        else -> apiFailureMessage(code)
    }
    private fun failureMessage(failure: Throwable, fallback: Int): String =
        (failure as? com.healthtrackai.app.core.network.contract.ApiFailure)?.let { aiMessage(it.code) }
            ?: strings.get(fallback)
    init { refresh() }
    fun setMode(mode: String) {
        if (mode == mutable.value.mode || mutable.value.sending) return
        pendingTurnKey = null; pendingTurnSignature = null; pendingTurnBody = null
        pendingConversationKey = null; pendingConversationSignature = null
        mutable.value = mutable.value.copy(
            mode = mode, preview = null, answer = null, statusMessage = null, error = null,
            savedConversationId = null, savedConversationVersion = null, includePriorMessages = false,
            threadMessages = emptyList(),
        )
    }
    fun toggleSection(section: String) {
        if (section !in aiSelectableContextSections || mutable.value.sending) return
        val current = mutable.value.selectedSections
        val next = if (section in current) current - section else current + section
        if (next.isEmpty()) return
        mutable.value = mutable.value.copy(selectedSections = next, preview = null, error = null)
    }
    fun setContextDays(days: Long) {
        if (days !in setOf(7L, 14L, 30L) || mutable.value.sending) return
        mutable.value = mutable.value.copy(contextDays = days, preview = null, error = null)
    }
    fun setPrompt(prompt: String) {
        val normalized = prompt.take(4000)
        if (normalized != mutable.value.prompt) { pendingTurnKey = null; pendingTurnSignature = null; pendingTurnBody = null }
        mutable.value = mutable.value.copy(prompt = normalized)
    }
    fun setHistory(enabled: Boolean) {
        mutable.value = mutable.value.copy(
            useSavedHistory = enabled,
            savedConversationId = null,
            savedConversationVersion = null,
            threadMessages = if (!enabled) emptyList() else mutable.value.threadMessages,
        )
    }
    fun setIncludeHistory(enabled: Boolean) { mutable.value = mutable.value.copy(includePriorMessages = enabled) }
    fun startNewConversation() {
        if (mutable.value.sending) return
        pendingTurnKey = null; pendingTurnSignature = null; pendingTurnBody = null
        pendingConversationKey = null; pendingConversationSignature = null
        mutable.value = mutable.value.copy(
            savedConversationId = null,
            savedConversationVersion = null,
            answer = null,
            threadMessages = emptyList(),
            error = null,
            statusMessage = null,
        )
    }
    fun loadConversations() = viewModelScope.launch {
        mutable.value = mutable.value.copy(loadingConversations = true)
        try {
            val response = auth.authorizedRequest { api.conversations(page = 1, pageSize = 20) }
            if (!response.isSuccessful) throw parseApiFailure(response.code(), response.errorBody()?.string(), Json { ignoreUnknownKeys = true }, response.headers()["Retry-After"])
            val list = response.body()?.data.orEmpty()
            mutable.value = mutable.value.copy(loadingConversations = false, conversations = list)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            mutable.value = mutable.value.copy(loadingConversations = false)
        }
    }
    fun openConversation(conversation: JsonObject) = viewModelScope.launch {
        val id = conversation.str("id") ?: return@launch
        val convMode = conversation.str("mode") ?: mutable.value.mode
        val version = conversation.int("version")
        mutable.value = mutable.value.copy(loadingConversations = true, error = null)
        try {
            val response = auth.authorizedRequest { api.aiMessages(id, page = 1, pageSize = 50) }
            if (!response.isSuccessful) throw parseApiFailure(response.code(), response.errorBody()?.string(), Json { ignoreUnknownKeys = true }, response.headers()["Retry-After"])
            val messages = response.body()?.data.orEmpty().mapNotNull { item ->
                val content = item.str("content") ?: return@mapNotNull null
                AiChatMessage(
                    id = item.str("id") ?: UUID.randomUUID().toString(),
                    role = item.str("role") ?: "ASSISTANT",
                    content = content,
                    createdAt = item.str("createdAt"),
                    provider = item.str("provider"),
                )
            }
            mutable.value = mutable.value.copy(
                loadingConversations = false,
                mode = if (convMode in setOf("GENERAL", "HEALTH_CONTEXT", "PERSONAL_SUMMARY")) convMode else mutable.value.mode,
                useSavedHistory = true,
                includePriorMessages = true,
                savedConversationId = id,
                savedConversationVersion = version,
                preview = null,
                threadMessages = messages,
                answer = messages.lastOrNull { it.role == "ASSISTANT" }?.content,
            )
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            mutable.value = mutable.value.copy(loadingConversations = false, error = failureMessage(failure, R.string.ui_ai_policy_load_error))
        }
    }
    fun deleteConversation(conversation: JsonObject) = viewModelScope.launch {
        val id = conversation.str("id") ?: return@launch
        val version = conversation.int("version") ?: return@launch
        mutable.value = mutable.value.copy(sending = true, error = null, statusMessage = null)
        try {
            val response = auth.authorizedRequest {
                api.deleteConversation(id, UUID.randomUUID().toString(), buildJsonObject { put("expectedVersion", version) })
            }
            if (!response.isSuccessful) throw parseApiFailure(response.code(), response.errorBody()?.string(), Json { ignoreUnknownKeys = true }, response.headers()["Retry-After"])
            val clearedActive = mutable.value.savedConversationId == id
            mutable.value = mutable.value.copy(
                sending = false,
                conversations = mutable.value.conversations.filterNot { it.str("id") == id },
                savedConversationId = if (clearedActive) null else mutable.value.savedConversationId,
                savedConversationVersion = if (clearedActive) null else mutable.value.savedConversationVersion,
                threadMessages = if (clearedActive) emptyList() else mutable.value.threadMessages,
                answer = if (clearedActive) null else mutable.value.answer,
                statusMessage = "Đã xóa cuộc hội thoại khỏi lịch sử.",
            )
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            mutable.value = mutable.value.copy(sending = false, error = failureMessage(failure, R.string.ui_ai_consent_error))
        }
    }

    fun refresh() = viewModelScope.launch {
        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            val options = request(auth.authorizedRequest { api.aiOptions() }).data
            val consents = request(auth.authorizedRequest { api.aiConsents() }).data
            mutable.value = mutable.value.copy(loading = false, options = options, consents = consents)
        } catch (failure: Throwable) { mutable.value = mutable.value.copy(loading = false, error = failureMessage(failure, R.string.ui_ai_policy_load_error)) }
    }

    fun grantContextConsent(allowedSections: List<String>) = viewModelScope.launch {
        val state = mutable.value; val policies = state.options?.obj("policies") ?: return@launch
        val contextPolicy = policies.obj("context") ?: return@launch; val providerPolicy = policies.obj("provider") ?: return@launch
        val current = state.consents.firstOrNull { it.str("type") == "AI_HEALTH_CONTEXT" }
        val request = buildJsonObject {
            put("status", "GRANTED"); put("expectedRevision", current?.int("revision") ?: 0)
            put("policyVersion", contextPolicy.str("version") ?: ""); put("providerPolicyVersion", providerPolicy.str("version") ?: "")
            put("allowedSections", JsonArray(allowedSections.map(::JsonPrimitive)))
        }
        mutate { request(auth.authorizedRequest { api.setAiConsent("AI_HEALTH_CONTEXT", UUID.randomUUID().toString(), request) }); strings.get(R.string.ui_ai_consent_sent) }
    }

    fun revokeContextConsent() = viewModelScope.launch {
        val state = mutable.value; val policies = state.options?.obj("policies") ?: return@launch
        val current = state.consents.firstOrNull { it.str("type") == "AI_HEALTH_CONTEXT" } ?: return@launch
        val request = buildJsonObject { put("status", "REVOKED"); put("expectedRevision", current.int("revision") ?: 0) }
        mutable.value = state.copy(preview = null, answer = null)
        mutate { request(auth.authorizedRequest { api.setAiConsent("AI_HEALTH_CONTEXT", UUID.randomUUID().toString(), request) }); strings.get(R.string.ui_ai_consent_revoked) }
    }

    fun previewContext() = viewModelScope.launch {
        val state = mutable.value; val providerVersion = state.options?.obj("policies")?.obj("provider")?.str("version") ?: return@launch
        val sections = aiSelectableContextSections.filter { it in state.selectedSections }.ifEmpty { listOf("NUTRITION", "MOOD") }
        val now = LocalDate.now(ZoneId.systemDefault())
        val context = buildJsonObject {
            put("startDate", now.minusDays(state.contextDays - 1).toString())
            put("endDate", now.toString())
            put("timezone", ZoneId.systemDefault().id)
            put("sections", JsonArray(sections.map(::JsonPrimitive)))
            sections.forEach { section ->
                aiUserInputSourceFields[section]?.let { field ->
                    put(field, buildJsonObject { put("sourceType", "USER_INPUT") })
                }
            }
        }
        mutate { val result = request(auth.authorizedRequest { api.previewAiContext(buildJsonObject { put("mode", state.mode); put("context", context); put("providerPolicyVersion", providerVersion) }) }); mutable.value = mutable.value.copy(preview = result.data); strings.get(R.string.ui_ai_preview_ready) }
    }

    fun send() = viewModelScope.launch {
        val state = mutable.value; val options = state.options ?: return@launch
        if (state.sending) return@launch
        val providerVersion = options.obj("policies")?.obj("provider")?.str("version") ?: return@launch
        if (state.prompt.isBlank()) { mutable.value = state.copy(error = strings.get(R.string.ui_ai_prompt_required)); return@launch }
        if (state.mode != "GENERAL" && state.preview == null) { mutable.value = state.copy(error = strings.get(R.string.ui_ai_preview_required)); return@launch }
        mutable.value = state.copy(sending = true, error = null, answer = null, statusMessage = null)
        try {
            var conversationId = if (state.useSavedHistory) state.savedConversationId else null
            var version = if (state.useSavedHistory) state.savedConversationVersion else null
            val createdThisCall = state.useSavedHistory && conversationId == null
            if (createdThisCall) {
                val historyPolicy = options.obj("policies")?.obj("history")?.str("version") ?: ""
                val signature = "${state.mode}:$historyPolicy:$providerVersion"
                if (pendingConversationSignature != signature) { pendingConversationSignature = signature; pendingConversationKey = UUID.randomUUID().toString() }
                val created = request(auth.authorizedRequest { api.createConversation(pendingConversationKey!!, buildJsonObject { put("mode", state.mode); put("saveHistory", true); put("historyPolicyVersion", historyPolicy); put("providerPolicyVersion", providerVersion) }) }).data
                conversationId = created.str("id"); version = created.int("version")
                pendingConversationKey = null; pendingConversationSignature = null
                mutable.value = mutable.value.copy(savedConversationId = conversationId, savedConversationVersion = version)
            }
            if (!createdThisCall && conversationId != null && (version == null || pendingTurnKey == null)) {
                version = request(auth.authorizedRequest { api.conversation(conversationId!!) }).data.int("version")
                    ?: error(strings.get(R.string.ui_ai_history_sync_error))
            }
            val body = buildJsonObject {
                put("mode", state.mode); put("prompt", state.prompt.trim()); put("providerPolicyVersion", providerVersion)
                put("saveHistory", state.useSavedHistory); put("conversationId", conversationId?.let(::JsonPrimitive) ?: JsonNull)
                put("expectedConversationVersion", version?.let(::JsonPrimitive) ?: JsonNull); put("includeHistory", state.useSavedHistory && state.includePriorMessages)
                if (state.mode != "GENERAL") { put("context", state.preview?.get("context") ?: JsonNull); put("previewToken", state.preview?.str("previewToken") ?: "") }
            }
            val turnSignature = listOf(state.mode, state.prompt.trim(), state.preview?.str("previewToken").orEmpty(), state.useSavedHistory.toString(), conversationId.orEmpty()).joinToString("|")
            if (pendingTurnSignature != turnSignature || pendingTurnKey == null || pendingTurnBody == null) {
                pendingTurnSignature = turnSignature; pendingTurnKey = UUID.randomUUID().toString(); pendingTurnBody = body
            }
            // An uncertain network result must replay the exact original payload.
            val started = try {
                request(auth.authorizedRequest { api.sendAiTurn(pendingTurnKey!!, pendingTurnBody!!) }).data
            } catch (failure: ApiFailure) {
                val pendingId = (failure.details as? JsonObject)?.str("turnId")
                if (failure.code == "AI_REQUEST_IN_PROGRESS" && pendingId != null) {
                    request(auth.authorizedRequest { api.aiTurn(pendingId) }).data
                } else throw failure
            }
            val id = started.str("turnId") ?: error(strings.get(R.string.ui_ai_turn_missing))
            var turn = started
            var terminal = turn.str("status") in setOf("SUCCEEDED", "FAILED", "CANCELLED")
            for (attempt in 0 until 30) {
                if (terminal) break
                delay(900)
                turn = request(auth.authorizedRequest { api.aiTurn(id) }).data
                terminal = turn.str("status") in setOf("SUCCEEDED", "FAILED", "CANCELLED")
            }
            if (terminal) { pendingTurnKey = null; pendingTurnSignature = null; pendingTurnBody = null }
            val completedAnswer = turn.str("answer")
            val appendedMessages = if (terminal && !completedAnswer.isNullOrBlank()) {
                mutable.value.threadMessages + listOf(
                    AiChatMessage(id = "user-${UUID.randomUUID()}", role = "USER", content = state.prompt.trim()),
                    AiChatMessage(
                        id = "assistant-$id",
                        role = "ASSISTANT",
                        content = completedAnswer,
                        provider = aiProviderState(state.options).provider,
                    ),
                )
            } else {
                mutable.value.threadMessages
            }
            mutable.value = mutable.value.copy(
                sending = terminal && conversationId != null,
                answer = completedAnswer,
                threadMessages = appendedMessages,
                savedConversationId = conversationId,
                savedConversationVersion = if (terminal && conversationId != null) null else version,
                error = turn.str("errorCode")?.let(::aiMessage) ?: if (!terminal) strings.get(R.string.ui_ai_turn_pending) else if (completedAnswer.isNullOrBlank()) strings.get(R.string.ui_ai_answer_empty) else null,
            )
            val completedConversationId = conversationId
            if (terminal && completedConversationId != null) {
                try {
                    val confirmed = request(auth.authorizedRequest { api.conversation(completedConversationId) }).data.int("version")
                        ?: error(strings.get(R.string.ui_ai_history_sync_error))
                    mutable.value = mutable.value.copy(savedConversationVersion = confirmed)
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    // Keep the completed answer; the next send refreshes the unknown revision first.
                    mutable.value = mutable.value.copy(error = strings.get(R.string.ui_ai_history_sync_error))
                } finally {
                    mutable.value = mutable.value.copy(sending = false)
                }
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Throwable) {
            // Clear only definitive server outcomes. No automatic paid retry.
            if (failure is ApiFailure && failure.code in setOf(
                    "AI_PROVIDER_UNAVAILABLE", "AI_PROVIDER_TIMEOUT", "AI_OUTPUT_REJECTED",
                    "AI_TURN_FAILED", "AI_TURN_CANCELLED", "AI_EPHEMERAL_RESULT_UNAVAILABLE",
                    "RESOURCE_VERSION_CONFLICT",
                )
            ) {
                pendingTurnKey = null; pendingTurnSignature = null; pendingTurnBody = null
            }
            mutable.value = mutable.value.copy(
                sending = false,
                error = failureMessage(failure, R.string.ui_ai_send_error),
            )
        }
    }

    private suspend fun mutate(block: suspend () -> String) {
        mutable.value = mutable.value.copy(sending = true, error = null, statusMessage = null)
        try { val message = block(); mutable.value = mutable.value.copy(sending = false, statusMessage = message); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(sending = false, error = failureMessage(failure, R.string.ui_ai_consent_error)) }
    }
}

@Composable
fun AiAssistantRoute(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current.applicationContext; val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) { object : ViewModelProvider.Factory { @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = AiAssistantViewModel(entry.phaseApi(), entry.authRepository(), AndroidUiStrings(context)) as T } }
    val vm: AiAssistantViewModel = viewModel(key = "ai-assistant", factory = factory); val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.loadConversations() }
    AiAssistantScreen(
        state = state,
        onBack = onBack,
        refresh = { vm.refresh(); vm.loadConversations() },
        setMode = vm::setMode,
        setPrompt = vm::setPrompt,
        setHistory = vm::setHistory,
        setIncludeHistory = vm::setIncludeHistory,
        toggleSection = vm::toggleSection,
        setContextDays = vm::setContextDays,
        grant = vm::grantContextConsent,
        revoke = vm::revokeContextConsent,
        preview = vm::previewContext,
        send = vm::send,
        onNewChat = vm::startNewConversation,
        onOpenConversation = vm::openConversation,
        onDeleteConversation = vm::deleteConversation,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AiAssistantScreen(
    state: AiUiState,
    onBack: (() -> Unit)?,
    refresh: () -> Unit,
    setMode: (String) -> Unit,
    setPrompt: (String) -> Unit,
    setHistory: (Boolean) -> Unit,
    setIncludeHistory: (Boolean) -> Unit,
    toggleSection: (String) -> Unit,
    setContextDays: (Long) -> Unit,
    grant: (List<String>) -> Unit,
    revoke: () -> Unit,
    preview: () -> Unit,
    send: () -> Unit,
    onNewChat: () -> Unit,
    onOpenConversation: (JsonObject) -> Unit,
    onDeleteConversation: (JsonObject) -> Unit,
) {
    val consent = state.consents.firstOrNull { it.str("type") == "AI_HEALTH_CONTEXT" }
    val granted = consent?.bool("effective") == true
    val grantedSections = (consent?.get("allowedSections") as? JsonArray).orEmpty()
        .mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }.toSet()
    val scopeMatchesGrant = granted && state.selectedSections.all { it in grantedSections }
    val orderedSelectedSections = aiSelectableContextSections.filter { it in state.selectedSections }
    val options = state.options
    val providerState = aiProviderState(options)
    val provider = providerState.provider
    val model = providerState.model
    val providerReady = providerState.ready
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.takeIf { it.isNotBlank() }?.let { snackbar.showSnackbar(it) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_ai_title)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = refresh, enabled = !state.loading) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.refresh))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { AiIntroCard() }
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }

            if (state.error != null) {
                item { AiMessageCard(title = stringResource(R.string.ui_ai_error_title), message = state.error, isError = true) }
            }

            item {
                AiProviderCard(
                    provider = provider,
                    model = model,
                    ready = options != null && providerReady,
                    loading = state.loading && options == null,
                    largeText = largeText,
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ui_ai_question_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        when (state.mode) {
                            "HEALTH_CONTEXT" -> stringResource(R.string.ui_ai_context_description)
                            "PERSONAL_SUMMARY" -> stringResource(R.string.ui_ai_summary_description)
                            else -> stringResource(R.string.ui_ai_general_description)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("GENERAL" to stringResource(R.string.ui_ai_general_mode), "HEALTH_CONTEXT" to stringResource(R.string.ui_ai_health_mode), "PERSONAL_SUMMARY" to stringResource(R.string.ui_ai_summary_mode))
                            .forEach { (mode, label) ->
                                FilterChip(
                                    selected = state.mode == mode,
                                    onClick = { setMode(mode) },
                                    enabled = !state.sending,
                                    label = { Text(label, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                    }
                }
            }

            if (state.mode != "GENERAL") {
                item {
                    AiConsentCard(
                        granted = granted,
                        scopeMatchesGrant = scopeMatchesGrant,
                        selectedSections = state.selectedSections,
                        contextDays = state.contextDays,
                        sending = state.sending,
                        onToggleSection = toggleSection,
                        onSelectDays = setContextDays,
                        onGrant = { grant(orderedSelectedSections) },
                        onRevoke = revoke,
                        onPreview = preview,
                    )
                }
                state.preview?.let { previewData ->
                    val sections = previewData.obj("context")?.get("sections")
                        ?.let { runCatching { it.jsonArray }.getOrNull() }
                        ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                        ?.joinToString(" · ") { aiSectionLabel(it) }
                        .orEmpty()
                    item {
                        AiPreviewCard(
                            expiresAt = previewData.str("expiresAt").orEmpty(),
                            sections = sections,
                        )
                    }
                }
            }

            if (state.conversations.isNotEmpty() || state.savedConversationId != null) {
                item(key = "ai-saved-conversations") {
                    AiSavedConversationsCard(
                        conversations = state.conversations,
                        activeId = state.savedConversationId,
                        busy = state.sending || state.loadingConversations,
                        onNewChat = onNewChat,
                        onOpen = onOpenConversation,
                        onDelete = onDeleteConversation,
                    )
                }
            }

            if (state.threadMessages.isNotEmpty()) {
                item(key = "ai-chat-thread") {
                    AiConversationThreadCard(
                        messages = state.threadMessages,
                        provider = provider,
                    )
                }
            } else if (!state.answer.isNullOrBlank()) {
                item { AiAnswerCard(answer = state.answer, provider = provider) }
            }

            item {
                OutlinedTextField(
                    value = state.prompt,
                    onValueChange = setPrompt,
                    enabled = !state.sending,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 8,
                    shape = RoundedCornerShape(20.dp),
                    label = { Text(stringResource(R.string.ui_ai_prompt)) },
                    placeholder = { Text(stringResource(R.string.ui_ai_prompt_hint)) },
                    supportingText = {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.ui_ai_prompt_limit))
                            Text(state.prompt.length.toString() + "/4.000")
                        }
                    },
                )
            }

            if (state.prompt.isBlank()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ui_ai_suggestions), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val smartPrompts = when (state.mode) {
                            "PERSONAL_SUMMARY" -> listOf(
                                "Tổng kết sức khỏe ${state.contextDays} ngày qua của tôi theo từng chỉ số.",
                                "Từ dữ liệu gần đây, tôi nên ưu tiên cải thiện thói quen nào trước?",
                                "Gợi ý 5 câu hỏi tôi nên hỏi bác sĩ ở buổi khám sắp tới.",
                            )
                            "HEALTH_CONTEXT" -> listOf(
                                "Xu hướng dữ liệu tôi vừa chia sẻ có điểm gì đáng chú ý không?",
                                "Đánh giá độ đều đặn dinh dưỡng và tâm trạng gần đây của tôi.",
                                "Gợi ý điều chỉnh nhỏ để cải thiện chỉ số hằng ngày.",
                            )
                            else -> listOf(
                                stringResource(R.string.ui_ai_suggestion_metric),
                                stringResource(R.string.ui_ai_suggestion_water),
                                "Gợi ý câu hỏi chuẩn bị trước khi đi khám sức khỏe định kỳ.",
                            )
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            smartPrompts.forEach { suggestion ->
                                AssistChip(
                                    onClick = { setPrompt(suggestion) },
                                    enabled = !state.sending,
                                    label = { Text(suggestion, maxLines = 2) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                    }
                }
            }

            item {
                AiHistoryCard(
                    enabled = state.useSavedHistory,
                    includePrior = state.includePriorMessages,
                    busy = state.sending,
                    onHistoryChange = setHistory,
                    onIncludePriorChange = setIncludeHistory,
                )
            }

            item {
                Button(
                    onClick = send,
                    enabled = !state.sending && !state.loading && providerReady && state.prompt.isNotBlank() &&
                        (state.mode == "GENERAL" || (scopeMatchesGrant && state.preview != null)),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    if (state.sending) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.ui_ai_sending), maxLines = 2)
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.ui_ai_send))
                    }
                }
                if (state.mode == "GENERAL") {
                    Text(
                        stringResource(R.string.ui_ai_provider_notice),
                        Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AiIntroCard() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = .72f)) {
                Box(Modifier.size(42.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.ui_ai_intro_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.ui_ai_intro_description), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AiProviderCard(provider: String, model: String, ready: Boolean, loading: Boolean, largeText: Boolean) {
    val status = when {
        loading -> stringResource(R.string.ui_ai_checking)
        ready -> stringResource(R.string.report_ready)
        else -> stringResource(R.string.ui_ai_configuration_required)
    }
    val container = if (ready || loading) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer
    val content = if (ready || loading) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (largeText) {
                AiProviderIdentity(provider, model, Modifier.fillMaxWidth())
                AiProviderStatus(status, ready, loading, container, content, largeText)
            } else {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AiProviderIdentity(provider, model, Modifier.weight(1f))
                    AiProviderStatus(status, ready, loading, container, content, largeText)
                }
            }
            if (!ready && !loading) {
                Text(
                    stringResource(R.string.ui_ai_provider_unconfigured),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun AiProviderIdentity(provider: String, model: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Box(Modifier.size(38.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(aiProviderLabel(provider), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (model.isNotBlank()) Text(model, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AiProviderStatus(status: String, ready: Boolean, loading: Boolean, container: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color, largeText: Boolean) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Row(
            Modifier.heightIn(min = 36.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Icon(if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(status, style = if (largeText) MaterialTheme.typography.bodySmall else MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiConsentCard(
    granted: Boolean,
    scopeMatchesGrant: Boolean,
    selectedSections: Set<String>,
    contextDays: Long,
    sending: Boolean,
    onToggleSection: (String) -> Unit,
    onSelectDays: (Long) -> Unit,
    onGrant: () -> Unit,
    onRevoke: () -> Unit,
    onPreview: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.ui_ai_health_data), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                stringResource(R.string.ui_ai_consent_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Chọn nhóm dữ liệu chia sẻ (không gửi hồ sơ y tế gốc):", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                aiSelectableContextSections.forEach { section ->
                    FilterChip(
                        selected = section in selectedSections,
                        onClick = { onToggleSection(section) },
                        enabled = !sending,
                        label = { Text(aiSectionLabel(section)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Khoảng thời gian:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(7L, 14L, 30L).forEach { days ->
                    FilterChip(
                        selected = contextDays == days,
                        onClick = { onSelectDays(days) },
                        enabled = !sending,
                        label = { Text("$days ngày") },
                    )
                }
            }
            Surface(
                shape = CircleShape,
                color = if (scopeMatchesGrant) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    when {
                        scopeMatchesGrant -> stringResource(R.string.ui_ai_consent_granted)
                        granted -> "Phạm vi đã chọn khác quyền hiện tại · Cần cập nhật đồng ý"
                        else -> stringResource(R.string.ui_ai_consent_missing)
                    },
                    Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (scopeMatchesGrant) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!scopeMatchesGrant) {
                Button(onClick = onGrant, enabled = !sending && selectedSections.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (granted) "Cập nhật phạm vi đồng ý" else stringResource(R.string.ui_ai_grant))
                }
            } else {
                OutlinedButton(onClick = onPreview, enabled = !sending, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.ui_ai_preview))
                }
            }
            if (granted) {
                TextButton(onClick = onRevoke, enabled = !sending, modifier = Modifier.align(androidx.compose.ui.Alignment.End).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.ui_ai_revoke))
                }
            }
        }
    }
}

@Composable
private fun AiSavedConversationsCard(
    conversations: List<JsonObject>,
    activeId: String?,
    busy: Boolean,
    onNewChat: () -> Unit,
    onOpen: (JsonObject) -> Unit,
    onDelete: (JsonObject) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("Hội thoại đã lưu (${conversations.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onNewChat, enabled = !busy) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Mới")
                }
            }
            conversations.take(5).forEach { conv ->
                val id = conv.str("id").orEmpty()
                val selected = id == activeId
                val updated = formatHealthLocalTime(conv.str("updatedAt")) ?: conv.str("mode").orEmpty()
                Surface(
                    onClick = { if (!busy) onOpen(conv) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(conv.str("title") ?: "Cuộc hội thoại AI", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(updated, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDelete(conv) }, enabled = !busy) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa hội thoại", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiConversationThreadCard(messages: List<AiChatMessage>, provider: String) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Cuộc trò chuyện với Trợ lý AI", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            messages.forEach { msg ->
                val isUser = msg.role == "USER"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(0.9f),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isUser) "Bạn" else "Trợ lý AI · ${aiProviderLabel(msg.provider ?: provider)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            )
                            androidx.compose.foundation.text.selection.SelectionContainer {
                                Text(
                                    text = msg.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun aiSectionLabel(section: String): String = when (section) {
    "BODY_METRICS" -> "Chỉ số cơ thể"
    "VITAL_SIGNS" -> "Sinh tồn"
    "ACTIVITY" -> "Vận động"
    "NUTRITION" -> "Dinh dưỡng"
    "MOOD" -> "Tâm trạng"
    "GOALS" -> "Mục tiêu"
    "SLEEP" -> "Giấc ngủ"
    else -> section
}

@Composable
private fun AiPreviewCard(expiresAt: String, sections: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.ui_ai_preview_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(sections.ifBlank { stringResource(R.string.ui_ai_preview_sections) }, style = MaterialTheme.typography.bodyLarge)
            if (expiresAt.isNotBlank()) Text(stringResource(R.string.ui_ai_preview_expiry, formatHealthLocalTime(expiresAt) ?: stringResource(R.string.ui_profile_metric_missing)), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.ui_ai_preview_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AiHistoryCard(
    enabled: Boolean,
    includePrior: Boolean,
    busy: Boolean,
    onHistoryChange: (Boolean) -> Unit,
    onIncludePriorChange: (Boolean) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(stringResource(R.string.ui_ai_history_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.ui_ai_history_description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = enabled, onCheckedChange = onHistoryChange, enabled = !busy)
            }
            if (enabled) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(R.string.ui_ai_history_share_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.ui_ai_history_share_description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = includePrior, onCheckedChange = onIncludePriorChange, enabled = !busy)
                }
            }
        }
    }
}

@Composable
private fun AiMessageCard(title: String, message: String, isError: Boolean) {
    val background = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val foreground = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = background)) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.Top,
        ) {
            Icon(if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.Info, contentDescription = null, tint = foreground)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = foreground)
                Text(message, style = MaterialTheme.typography.bodyMedium, color = foreground)
            }
        }
    }
}

@Composable
private fun AiAnswerCard(answer: String, provider: String) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.ui_ai_answer_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(answer, style = MaterialTheme.typography.bodyLarge)
            }
            Text(aiProviderLabel(provider), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun aiProviderLabel(provider: String): String = when (provider) {
    "openai" -> "OpenAI"
    "mock" -> stringResource(R.string.ui_ai_provider_demo)
    else -> stringResource(R.string.ui_ai_provider_name)
}

private suspend fun <T> request(response: Response<ApiDataEnvelope<T>>): ApiDataEnvelope<T> {
    if (!response.isSuccessful) throw parseApiFailure(
        httpStatus = response.code(),
        responseBody = response.errorBody()?.string(),
        json = Json { ignoreUnknownKeys = true },
        retryAfterHeader = response.headers()["Retry-After"],
    )
    return response.body() ?: throw ApiFailure("SERVER_RESPONSE_INVALID")
}
private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
private fun JsonObject.bool(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull
private fun JsonObject.obj(key: String): JsonObject? = this[key]?.let { runCatching { it.jsonObject }.getOrNull() }

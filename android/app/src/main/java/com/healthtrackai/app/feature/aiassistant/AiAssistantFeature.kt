package com.healthtrackai.app.feature.aiassistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.core.network.contract.apiFailureMessage
import com.healthtrackai.app.core.network.contract.PhaseApi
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

data class AiUiState(
    val loading: Boolean = true, val sending: Boolean = false, val options: JsonObject? = null,
    val consents: List<JsonObject> = emptyList(), val mode: String = "GENERAL", val prompt: String = "",
    val preview: JsonObject? = null, val answer: String? = null, val error: String? = null,
    val savedConversationId: String? = null, val savedConversationVersion: Int? = null,
    val useSavedHistory: Boolean = false, val includePriorMessages: Boolean = false,
)

class AiAssistantViewModel(private val api: PhaseApi, private val auth: AuthRepository) : ViewModel() {
    private val mutable = MutableStateFlow(AiUiState())
    val state = mutable.asStateFlow()
    private var pendingTurnKey: String? = null
    private var pendingTurnSignature: String? = null
    private var pendingTurnBody: JsonObject? = null
    private var pendingConversationKey: String? = null
    private var pendingConversationSignature: String? = null
    init { refresh() }
    fun setMode(mode: String) {
        if (mode == mutable.value.mode) return
        pendingTurnKey = null; pendingTurnSignature = null; pendingTurnBody = null
        mutable.value = mutable.value.copy(mode = mode, preview = null, answer = null, error = null, savedConversationId = null, savedConversationVersion = null)
    }
    fun setPrompt(prompt: String) {
        val normalized = prompt.take(4000)
        if (normalized != mutable.value.prompt) { pendingTurnKey = null; pendingTurnSignature = null; pendingTurnBody = null }
        mutable.value = mutable.value.copy(prompt = normalized)
    }
    fun setHistory(enabled: Boolean) { mutable.value = mutable.value.copy(useSavedHistory = enabled, savedConversationId = null, savedConversationVersion = null) }
    fun setIncludeHistory(enabled: Boolean) { mutable.value = mutable.value.copy(includePriorMessages = enabled) }

    fun refresh() = viewModelScope.launch {
        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            val options = request(auth.authorizedRequest { api.aiOptions() }).data
            val consents = request(auth.authorizedRequest { api.aiConsents() }).data
            mutable.value = mutable.value.copy(loading = false, options = options, consents = consents)
        } catch (failure: Throwable) { mutable.value = mutable.value.copy(loading = false, error = failure.message ?: "Không tải được chính sách AI.") }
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
        mutate { request(auth.authorizedRequest { api.setAiConsent("AI_HEALTH_CONTEXT", UUID.randomUUID().toString(), request) }); "Đã gửi lựa chọn đồng ý. Tải lại để xác nhận trạng thái." }
    }

    fun revokeContextConsent() = viewModelScope.launch {
        val state = mutable.value; val policies = state.options?.obj("policies") ?: return@launch
        val current = state.consents.firstOrNull { it.str("type") == "AI_HEALTH_CONTEXT" } ?: return@launch
        val request = buildJsonObject { put("status", "REVOKED"); put("expectedRevision", current.int("revision") ?: 0) }
        mutable.value = state.copy(preview = null, answer = null)
        mutate { request(auth.authorizedRequest { api.setAiConsent("AI_HEALTH_CONTEXT", UUID.randomUUID().toString(), request) }); "Đã gửi yêu cầu thu hồi đồng ý." }
    }

    fun previewContext() = viewModelScope.launch {
        val state = mutable.value; val providerVersion = state.options?.obj("policies")?.obj("provider")?.str("version") ?: return@launch
        val now = LocalDate.now(ZoneId.systemDefault()); val context = buildJsonObject {
            put("startDate", now.minusDays(6).toString()); put("endDate", now.toString()); put("timezone", ZoneId.systemDefault().id)
            put("sections", buildJsonArray { add("NUTRITION"); add("MOOD") })
        }
        mutate { val result = request(auth.authorizedRequest { api.previewAiContext(buildJsonObject { put("mode", state.mode); put("context", context); put("providerPolicyVersion", providerVersion) }) }); mutable.value = mutable.value.copy(preview = result.data); "Đã xem trước dữ liệu tổng hợp sẽ được chia sẻ." }
    }

    fun send() = viewModelScope.launch {
        val state = mutable.value; val options = state.options ?: return@launch
        if (state.sending) return@launch
        val providerVersion = options.obj("policies")?.obj("provider")?.str("version") ?: return@launch
        if (state.prompt.isBlank()) { mutable.value = state.copy(error = "Nhập câu hỏi trước khi gửi."); return@launch }
        if (state.mode != "GENERAL" && state.preview == null) { mutable.value = state.copy(error = "Hãy xem trước dữ liệu được chia sẻ trước khi gửi."); return@launch }
        mutable.value = state.copy(sending = true, error = null, answer = null)
        try {
            var conversationId = if (state.useSavedHistory) state.savedConversationId else null
            var version = if (state.useSavedHistory) state.savedConversationVersion else null
            if (state.useSavedHistory && conversationId == null) {
                val historyPolicy = options.obj("policies")?.obj("history")?.str("version") ?: ""
                val signature = "${state.mode}:$historyPolicy:$providerVersion"
                if (pendingConversationSignature != signature) { pendingConversationSignature = signature; pendingConversationKey = UUID.randomUUID().toString() }
                val created = request(auth.authorizedRequest { api.createConversation(pendingConversationKey!!, buildJsonObject { put("mode", state.mode); put("saveHistory", true); put("historyPolicyVersion", historyPolicy); put("providerPolicyVersion", providerVersion) }) }).data
                conversationId = created.str("id"); version = created.int("version")
                pendingConversationKey = null; pendingConversationSignature = null
                mutable.value = mutable.value.copy(savedConversationId = conversationId, savedConversationVersion = version)
            }
            if (conversationId != null && pendingTurnKey == null) {
                version = request(auth.authorizedRequest { api.conversation(conversationId!!) }).data.int("version")
                    ?: error("Không đọc được phiên bản cuộc trò chuyện.")
            }
            val body = buildJsonObject {
                put("mode", state.mode); put("prompt", state.prompt.trim()); put("providerPolicyVersion", providerVersion)
                put("saveHistory", state.useSavedHistory); put("conversationId", conversationId?.let(::JsonPrimitive) ?: JsonNull)
                put("expectedConversationVersion", version?.let(::JsonPrimitive) ?: JsonNull); put("includeHistory", state.useSavedHistory && state.includePriorMessages)
                if (state.mode != "GENERAL") { put("context", state.preview?.get("context") ?: JsonNull); put("previewToken", state.preview?.str("previewToken") ?: "") }
            }
            val turnSignature = listOf(state.mode, state.prompt.trim(), state.preview?.str("previewToken").orEmpty(), state.useSavedHistory.toString(), conversationId.orEmpty()).joinToString("|")
            if (pendingTurnSignature != turnSignature || pendingTurnKey == null) {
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
            val id = started.str("turnId") ?: error("Máy chủ không trả mã lượt AI.")
            var turn = started
            var terminal = turn.str("status") in setOf("SUCCEEDED", "FAILED", "CANCELLED")
            for (attempt in 0 until 30) {
                if (terminal) break
                delay(900)
                turn = request(auth.authorizedRequest { api.aiTurn(id) }).data
                terminal = turn.str("status") in setOf("SUCCEEDED", "FAILED", "CANCELLED")
            }
            if (terminal) { pendingTurnKey = null; pendingTurnSignature = null; pendingTurnBody = null }
            mutable.value = mutable.value.copy(sending = false, answer = turn.str("answer"), savedConversationId = conversationId, savedConversationVersion = version, error = turn.str("errorCode")?.let(::apiFailureMessage) ?: if (!terminal) "Yêu cầu vẫn đang xử lý. Bấm gửi lại để tiếp tục kiểm tra cùng lượt, tránh tạo yêu cầu tính phí trùng." else if (turn.str("answer").isNullOrBlank()) "Lượt đã kết thúc nhưng chưa có nội dung trả lời." else null)
            if (conversationId != null) {
                val current = request(auth.authorizedRequest { api.conversation(conversationId!!) }).data
                mutable.value = mutable.value.copy(savedConversationVersion = current.int("version"))
            }
        } catch (failure: CancellationException) { throw failure
        } catch (failure: Throwable) {
            // Clear only definitive server outcomes. No automatic paid retry.
            if (failure is ApiFailure && failure.code in setOf("AI_PROVIDER_UNAVAILABLE", "AI_PROVIDER_TIMEOUT", "AI_OUTPUT_REJECTED", "AI_TURN_FAILED", "AI_TURN_CANCELLED", "AI_EPHEMERAL_RESULT_UNAVAILABLE", "RESOURCE_VERSION_CONFLICT")) {
                pendingTurnKey = null; pendingTurnSignature = null; pendingTurnBody = null
            }
            mutable.value = mutable.value.copy(sending = false, error = failure.message ?: "Không gửi được yêu cầu AI.")
        }
    }

    private suspend fun mutate(block: suspend () -> String) {
        mutable.value = mutable.value.copy(sending = true, error = null)
        try { val message = block(); mutable.value = mutable.value.copy(sending = false, answer = message); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(sending = false, error = failure.message ?: "Không cập nhật được consent.") }
    }
}

@Composable
fun AiAssistantRoute(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current.applicationContext; val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) { object : ViewModelProvider.Factory { @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = AiAssistantViewModel(entry.phaseApi(), entry.authRepository()) as T } }
    val vm: AiAssistantViewModel = viewModel(key = "ai-assistant", factory = factory); val state by vm.state.collectAsStateWithLifecycle()
    AiAssistantScreen(state, onBack, vm::refresh, vm::setMode, vm::setPrompt, vm::setHistory, vm::setIncludeHistory, vm::grantContextConsent, vm::revokeContextConsent, vm::previewContext, vm::send)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiAssistantScreen(state: AiUiState, onBack: (() -> Unit)?, refresh: () -> Unit, setMode: (String) -> Unit, setPrompt: (String) -> Unit, setHistory: (Boolean) -> Unit, setIncludeHistory: (Boolean) -> Unit, grant: (List<String>) -> Unit, revoke: () -> Unit, preview: () -> Unit, send: () -> Unit) {
    val consent = state.consents.firstOrNull { it.str("type") == "AI_HEALTH_CONTEXT" }
    val granted = consent?.bool("effective") == true
    val options = state.options
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.answer) { state.answer?.let { snackbar.showSnackbar(it) } }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, topBar = { TopAppBar(title = { Text("Trợ lý AI") }, navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } }, actions = { IconButton(onClick = refresh) { Icon(Icons.Rounded.Refresh, "Tải chính sách") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("AI có thể sai và không đưa ra chẩn đoán hay lời khuyên y tế. Yêu cầu tạm thời mặc định không lưu lịch sử.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            item { Text("Chế độ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            item { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("GENERAL", "HEALTH_CONTEXT", "PERSONAL_SUMMARY").forEach { FilterChip(selected = state.mode == it, onClick = { setMode(it) }, label = { Text(it.replace('_', ' ')) }) } } }
            item { Text("Nhà cung cấp: ${options?.obj("policies")?.obj("provider")?.str("provider") ?: "chưa rõ"} · ${options?.obj("policies")?.obj("provider")?.str("model") ?: ""}", style = MaterialTheme.typography.bodySmall) }
            if (state.mode != "GENERAL") {
                item { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text("Đồng ý dùng dữ liệu tổng hợp", fontWeight = FontWeight.Bold); Text("Phạm vi hiện hỗ trợ: dinh dưỡng và tâm trạng trong 7 ngày. Không gửi ghi chú, tên món ăn, thông tin liên hệ hoặc bản ghi thô."); Text("Trạng thái: ${if (granted) "đã đồng ý" else "chưa đồng ý"}") } } }
                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(enabled = !state.sending && !granted, onClick = { grant(listOf("NUTRITION", "MOOD")) }) { Text("Đồng ý cho phạm vi này") }; if (granted) TextButton(enabled = !state.sending, onClick = revoke) { Text("Thu hồi") } } }
                item { OutlinedButton(enabled = granted && !state.sending, onClick = preview, modifier = Modifier.fillMaxWidth()) { Text("Xem trước dữ liệu sẽ chia sẻ") } }
                state.preview?.let { item { Card(shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(14.dp)) { Text("Xem trước · ${it.str("expiresAt").orEmpty()}", fontWeight = FontWeight.Bold); Text(it.obj("context")?.get("sections")?.toString().orEmpty()); Text("Preview chỉ gồm dữ liệu đã tổng hợp.") } } } }
            }
            item { OutlinedTextField(value = state.prompt, onValueChange = setPrompt, enabled = !state.sending, modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 8, label = { Text("Câu hỏi cho AI") }, supportingText = { Text("Tối đa 4.000 ký tự. Chế độ chung vẫn gửi nội dung bạn nhập tới nhà cung cấp AI.") }) }
            item { Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Checkbox(checked = state.useSavedHistory, onCheckedChange = setHistory, enabled = !state.sending); Text("Lưu cuộc trò chuyện trên máy chủ") } }
            if (state.useSavedHistory) item { Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Checkbox(checked = state.includePriorMessages, onCheckedChange = setIncludeHistory); Text("Chia sẻ tối đa 3 lượt trước trong cùng phạm vi") } }
            item { Button(onClick = send, enabled = !state.sending && !state.loading && state.prompt.isNotBlank() && (state.mode == "GENERAL" || (granted && state.preview != null)), modifier = Modifier.fillMaxWidth()) { if (state.sending) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Gửi yêu cầu") } }
            state.answer?.let { answer -> if (answer.length > 100) item { Card { Column(Modifier.padding(16.dp)) { Text("Nội dung phản hồi · AI", fontWeight = FontWeight.Bold); Text(answer); Text(state.options?.obj("policies")?.obj("provider")?.str("provider") ?: "AI", style = MaterialTheme.typography.labelSmall) } } } }
        }
    }
}

private suspend fun <T> request(response: Response<ApiDataEnvelope<T>>): ApiDataEnvelope<T> {
    if (!response.isSuccessful) throw parseApiFailure(response.code(), response.errorBody()?.string(), Json { ignoreUnknownKeys = true }, response.headers()["Retry-After"])
    return response.body() ?: error("Phản hồi máy chủ không hợp lệ.")
}
private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
private fun JsonObject.bool(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull
private fun JsonObject.obj(key: String): JsonObject? = this[key]?.let { runCatching { it.jsonObject }.getOrNull() }

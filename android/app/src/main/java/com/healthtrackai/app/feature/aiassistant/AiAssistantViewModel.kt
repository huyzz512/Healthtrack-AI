package com.healthtrackai.app.feature.aiassistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.core.network.contract.apiFailureMessage
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.healthdata.HEALTH_SECTIONS
import com.healthtrackai.app.feature.healthdata.HealthDataRepository
import com.healthtrackai.app.feature.healthdata.SECTION_LABELS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import retrofit2.Response
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class AiAssistantViewModel(
    private val api: PhaseApi,
    private val auth: AuthRepository,
    private val health: HealthDataRepository? = null,
) : ViewModel() {
    private val mutable = MutableStateFlow(AiUiState())
    val state = mutable.asStateFlow()
    private var pendingTurnKey: String? = null
    private var pendingTurnSignature: String? = null
    private var pendingTurnBody: JsonObject? = null
    private var pendingConversationKey: String? = null
    private var pendingConversationSignature: String? = null
    private var turnJob: Job? = null
    private var activeOwner: String? = null
    init {
        refresh()
    }

    init {
        if (health != null) viewModelScope.launch {
            health.context.restoreOrNull()
            health.context.state.collectLatest { selection ->
                turnJob?.cancel()
                clearPreview()
                if (activeOwner != selection.accountId) {
                    activeOwner = selection.accountId
                    mutable.value = AiUiState(loading = selection.accountId != null)
                    if (selection.accountId != null) refresh()
                }
                if (selection.accountId == null) mutable.value = AiUiState(loading = false)
            }
        }
    }

    private fun clearPendingTurn() {
        pendingTurnKey = null
        pendingTurnSignature = null
        pendingTurnBody = null
    }

    private fun clearPreview() {
        clearPendingTurn()
        pendingConversationKey = null
        pendingConversationSignature = null
        mutable.value = mutable.value.copy(
            preview = null,
            answer = null,
            briefingText = null,
            briefingAsOf = null,
            messages = emptyList(),
            sending = false,
            savedConversationId = null,
            savedConversationVersion = null
        )
    }

    fun startInsight(kind: String, section: String? = null, metric: String? = null, days: Int = 7) {
        turnJob?.cancel()
        clearPreview()
        val sections = section?.let { setOf(it) } ?: (setOf("NUTRITION", "MOOD") + health?.context?.state?.value?.sources.orEmpty().keys.filter { it in HEALTH_SECTIONS })
        mutable.value = mutable.value.copy(
            mode = if (kind == "BRIEFING") "PERSONAL_SUMMARY" else "HEALTH_CONTEXT",
            insightDays = days,
            insight = buildJsonObject {
                put("kind", kind)
                section?.let { put("section", it) }
                metric?.let { put("metric", it) }
            },
            sections = sections,
            goalIds = emptySet(),
            useSavedHistory = false,
            includePriorMessages = false,
            error = null,
            prompt = if (kind == "BRIEFING") "Tóm tắt sức khỏe ${if(days == 1) "hôm nay" else "7 ngày gần nhất"} và gợi ý một thói quen nhỏ."
                else "Giải thích ${com.healthtrackai.app.feature.analytics.analysisMetricLabels[metric] ?: SECTION_LABELS[section] ?: "nhóm dữ liệu"} đang xem, nêu rõ nguồn và giới hạn dữ liệu."
        )
    }

    fun setIncludeCurrentBody(enabled: Boolean) {
        if (mutable.value.sending || "BODY_METRICS" !in mutable.value.sections) return
        val insight = mutable.value.insight ?: return
        clearPreview()
        mutable.value = mutable.value.copy(insight = JsonObject(insight.toMutableMap().apply { put("includeCurrentBody", JsonPrimitive(enabled)) }))
    }

    fun toggleSection(section: String) {
        val selected = mutable.value.sections.toMutableSet()
        if (!selected.add(section)) selected.remove(section)
        clearPreview()
        val insight = mutable.value.insight?.let {
            JsonObject(it.toMutableMap().apply { if ("BODY_METRICS" !in selected) remove("includeCurrentBody") })
        }
        mutable.value = mutable.value.copy(sections = selected, insight = insight)
    }

    fun toggleGoal(id: String) {
        val selected = mutable.value.goalIds.toMutableSet()
        if (!selected.add(id)) selected.remove(id)
        if (selected.size <= 5) {
            clearPreview()
            mutable.value = mutable.value.copy(goalIds = selected)
        }
    }

    private suspend fun <T> ownedRequest(block: suspend() -> Response<T>): Response<T> {
        val fence = health?.context?.fence()
        val response = auth.authorizedRequest(block)
        if (fence != null && !health.context.isCurrent(fence)) throw CancellationException("Account changed")
        return response
    }

    fun setMode(mode: String) {
        if (mode == mutable.value.mode) return
        clearPendingTurn()
        mutable.value = mutable.value.copy(
            mode = mode,
            insight = null,
            preview = null,
            answer = null,
            statusMessage = null,
            briefingText = null,
            briefingAsOf = null,
            messages = emptyList(),
            error = null,
            includePriorMessages = false,
            savedConversationId = null,
            savedConversationVersion = null
        )
    }

    fun setContextDays(days: Long) {
        val clamped = days.coerceIn(1L, 31L)
        if (clamped == mutable.value.contextDays) return
        clearPreview()
        mutable.value = mutable.value.copy(contextDays = clamped)
    }

    fun loadConversations() = viewModelScope.launch {
        if (mutable.value.loadingConversations) return@launch
        mutable.value = mutable.value.copy(loadingConversations = true, error = null)
        try {
            val response = ownedRequest { api.conversations(page = 1, pageSize = 20) }
            if (!response.isSuccessful) {
                throw parseApiFailure(response.code(), response.errorBody()?.string(), Json { ignoreUnknownKeys = true }, response.headers()["Retry-After"])
            }
            val list = response.body()?.data.orEmpty()
            mutable.value = mutable.value.copy(loadingConversations = false, conversations = list)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Throwable) {
            mutable.value = mutable.value.copy(loadingConversations = false, error = failure.message ?: "Không tải được danh sách hội thoại.")
        }
    }

    fun openConversation(conversation: JsonObject) = viewModelScope.launch {
        val id = conversation.str("id") ?: return@launch
        val mode = conversation.str("mode") ?: mutable.value.mode
        val version = conversation.int("version")
        clearPendingTurn()
        mutable.value = mutable.value.copy(loading = true, error = null, statusMessage = null)
        try {
            val response = ownedRequest { api.aiMessages(id, page = 1, pageSize = 50) }
            if (!response.isSuccessful) {
                throw parseApiFailure(response.code(), response.errorBody()?.string(), Json { ignoreUnknownKeys = true }, response.headers()["Retry-After"])
            }
            val loaded = response.body()?.data.orEmpty().mapNotNull { row ->
                val text = row.str("content") ?: return@mapNotNull null
                val msgId = row.str("id") ?: UUID.randomUUID().toString()
                val role = row.str("role").orEmpty()
                AiChatMessage(id = msgId, text = text, fromUser = role.equals("USER", ignoreCase = true))
            }
            mutable.value = mutable.value.copy(
                loading = false,
                mode = mode,
                useSavedHistory = true,
                savedConversationId = id,
                savedConversationVersion = version,
                messages = loaded.takeLast(20),
                answer = loaded.lastOrNull { !it.fromUser }?.text,
            )
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Throwable) {
            mutable.value = mutable.value.copy(loading = false, error = failure.message ?: "Không mở được hội thoại.")
        }
    }

    fun deleteConversation(conversation: JsonObject) = viewModelScope.launch {
        val id = conversation.str("id") ?: return@launch
        val version = conversation.int("version") ?: 1
        mutable.value = mutable.value.copy(sending = true, error = null, statusMessage = null)
        try {
            val response = ownedRequest {
                api.deleteConversation(
                    id = id,
                    key = UUID.randomUUID().toString(),
                    body = buildJsonObject { put("expectedVersion", version) },
                )
            }
            if (!response.isSuccessful) {
                throw parseApiFailure(response.code(), response.errorBody()?.string(), Json { ignoreUnknownKeys = true }, response.headers()["Retry-After"])
            }
            val remaining = mutable.value.conversations.filterNot { it.str("id") == id }
            val clearedCurrent = mutable.value.savedConversationId == id
            mutable.value = mutable.value.copy(
                sending = false,
                conversations = remaining,
                savedConversationId = if (clearedCurrent) null else mutable.value.savedConversationId,
                savedConversationVersion = if (clearedCurrent) null else mutable.value.savedConversationVersion,
                messages = if (clearedCurrent) emptyList() else mutable.value.messages,
                answer = if (clearedCurrent) null else mutable.value.answer,
                statusMessage = "Đã xóa cuộc hội thoại.",
            )
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Throwable) {
            mutable.value = mutable.value.copy(sending = false, error = failure.message ?: "Không xóa được cuộc hội thoại.")
        }
    }

    fun setPrompt(prompt: String) {
        val normalized = prompt.take(4000)
        if (normalized != mutable.value.prompt) {
            clearPendingTurn()
        }
        mutable.value = mutable.value.copy(prompt = normalized)
    }

    fun setHistory(enabled: Boolean) {
        mutable.value = mutable.value.copy(useSavedHistory = enabled, savedConversationId = null, savedConversationVersion = null)
    }

    fun setIncludeHistory(enabled: Boolean) { mutable.value = mutable.value.copy(includePriorMessages = enabled) }

    fun refresh() = viewModelScope.launch {
        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            val fence = health?.context?.fence()
            val options = request(ownedRequest { api.aiOptions() }).data
            val consents = request(ownedRequest { api.aiConsents() }).data
            val goals = if (health != null)ownedRequest { api.goals() }.body()?.data.orEmpty() else emptyList()
            if (fence != null && !health.context.isCurrent(fence)) throw CancellationException("Account changed")
            mutable.value = mutable.value.copy(loading = false, options = options, consents = consents, goals = goals)
        } catch (failure: CancellationException) { throw failure } catch (failure: Throwable) {
            mutable.value = mutable.value.copy(loading = false, error = failure.message ?: "Không tải được chính sách AI.")
        }
    }

    fun grantContextConsent(allowedSections: List<String>) = viewModelScope.launch {
        val state = mutable.value
        val policies = state.options?.obj("policies") ?: return@launch
        val contextPolicy = policies.obj("context") ?: return@launch
        val providerPolicy = policies.obj("provider") ?: return@launch
        val current = state.contextConsent
        val request = buildJsonObject {
            put("status", "GRANTED")
            put("expectedRevision", current?.int("revision") ?: 0)
            put("policyVersion", contextPolicy.str("version") ?: "")
            put("providerPolicyVersion", providerPolicy.str("version") ?: "")
            put("allowedSections", JsonArray(allowedSections.map(::JsonPrimitive)))
        }
        clearPreview()
        mutate {
            request(ownedRequest { api.setAiConsent("AI_HEALTH_CONTEXT", UUID.randomUUID().toString(), request) })
            "Đã cập nhật phạm vi đồng ý."
        }
    }

    fun revokeContextConsent() = viewModelScope.launch {
        val state = mutable.value
        if (state.options?.obj("policies") == null) return@launch
        val current = state.contextConsent ?: return@launch
        val request = buildJsonObject {
            put("status", "REVOKED")
            put("expectedRevision", current.int("revision") ?: 0)
        }
        mutable.value = state.copy(preview = null, answer = null)
        clearPreview()
        mutate {
            request(ownedRequest { api.setAiConsent("AI_HEALTH_CONTEXT", UUID.randomUUID().toString(), request) })
            "Đã gửi yêu cầu thu hồi đồng ý."
        }
    }

    fun previewContext() = viewModelScope.launch {
        val state = mutable.value
        val providerVersion = state.options?.obj("policies")?.obj("provider")?.str("version") ?: return@launch
        mutate {
            val now = LocalDate.now(ZoneId.systemDefault())
            val selection = health?.context?.load()
            if (health != null && selection != null)health.validate(selection, state.sections)
            val context = selection?.analyticsBody(state.sections, state.goalIds, maxDays = 31) ?: buildJsonObject {
                put("startDate", now.minusDays((state.contextDays - 1).coerceAtLeast(0L)).toString())
                put("endDate", now.toString())
                put("timezone", ZoneId.systemDefault().id)
                put("sections", JsonArray(state.sections.map(::JsonPrimitive)))
                val userInputSource = buildJsonObject { put("sourceType", "USER_INPUT") }
                if ("VITAL_SIGNS" in state.sections) put("vitalsSource", userInputSource)
                if ("BODY_METRICS" in state.sections) put("bodySource", userInputSource)
                if ("ACTIVITY" in state.sections) put("activitySource", userInputSource)
            }
            val result = request(
                ownedRequest {
                    api.previewAiContext(
                        buildJsonObject {
                            put("mode", state.mode)
                            put(
                                "context",
                                if (state.insight?.str("kind") == "BRIEFING") JsonObject(
                                    context.toMutableMap().apply {
                                        put("startDate", JsonPrimitive(now.minusDays((state.insightDays - 1).toLong()).toString()))
                                        put("endDate", JsonPrimitive(now.toString()))
                                    }
                                ) else context
                            )
                            state.insight?.let { put("insight", it) }
                            put("providerPolicyVersion", providerVersion)
                        }
                    )
                }
            )
            if (selection != null && health.context.state.value.revision != selection.revision) throw CancellationException("Selection changed")
            val latest = mutable.value
            if (latest.mode != state.mode || latest.sections != state.sections || latest.goalIds != state.goalIds || latest.insight != state.insight || latest.insightDays != state.insightDays) throw CancellationException("Insight selection changed")
            mutable.value = mutable.value.copy(preview = result.data)
            "Đã tải dữ liệu tổng hợp để bạn xem trước."
        }
    }

    fun send(): Job {
        if (mutable.value.sending && turnJob?.isActive == true) return turnJob!!
        turnJob?.cancel()
        return viewModelScope.launch {
            val state = mutable.value
            val options = state.options ?: return@launch
            if (state.sending) return@launch
            val providerVersion = options.obj("policies")?.obj("provider")?.str("version") ?: return@launch
            if (state.prompt.isBlank()) {
                mutable.value = state.copy(error = "Nhập câu hỏi trước khi gửi.")
                return@launch
            }
            if (state.mode != "GENERAL" && state.preview == null) {
                mutable.value = state.copy(error = "Hãy xem trước dữ liệu được chia sẻ trước khi gửi.")
                return@launch
            }
            mutable.value = state.copy(sending = true, error = null, answer = null)
            try {
                var conversationId = if (state.useSavedHistory) state.savedConversationId else null
                var version = if (state.useSavedHistory) state.savedConversationVersion else null
                var createdThisCall = false
                if (state.useSavedHistory && conversationId == null) {
                    val historyPolicy = options.obj("policies")?.obj("history")?.str("version") ?: ""
                    val signature = "${state.mode}:$historyPolicy:$providerVersion"
                    if (pendingConversationSignature != signature) {
                        pendingConversationSignature = signature
                        pendingConversationKey = UUID.randomUUID().toString()
                    }
                    val created = request(
                        ownedRequest {
                            api.createConversation(
                                pendingConversationKey!!,
                                buildJsonObject {
                                    put("mode", state.mode)
                                    put("saveHistory", true)
                                    put("historyPolicyVersion", historyPolicy)
                                    put("providerPolicyVersion", providerVersion)
                                }
                            )
                        }
                    ).data
                    conversationId = created.str("id")
                    version = created.int("version")
                    createdThisCall = true
                    pendingConversationKey = null
                    pendingConversationSignature = null
                    mutable.value = mutable.value.copy(savedConversationId = conversationId, savedConversationVersion = version)
                }
                if (conversationId != null && !createdThisCall && pendingTurnKey == null) {
                    version = request(ownedRequest { api.conversation(conversationId) }).data.int("version")
                        ?: error("Không đọc được phiên bản cuộc trò chuyện.")
                }
                val body = buildJsonObject {
                    put("mode", state.mode)
                    put("prompt", state.prompt.trim())
                    put("providerPolicyVersion", providerVersion)
                    put("saveHistory", state.useSavedHistory)
                    put("conversationId", conversationId?.let(::JsonPrimitive) ?: JsonNull)
                    put("expectedConversationVersion", version?.let(::JsonPrimitive) ?: JsonNull)
                    put("includeHistory", state.useSavedHistory && state.includePriorMessages)
                    if (state.mode != "GENERAL") {
                        put("context", state.preview?.get("context") ?: JsonNull)
                        put("previewToken", state.preview?.str("previewToken") ?: "")
                        state.preview?.get("insight")?.let { put("insight", it) }
                    }
                }
                val turnSignature = listOf(
                    state.mode,
                    state.prompt.trim(),
                    state.preview?.str("previewToken").orEmpty(),
                    state.useSavedHistory.toString(),
                    conversationId.orEmpty()
                ).joinToString("|")
                if (pendingTurnSignature != turnSignature || pendingTurnKey == null) {
                    pendingTurnSignature = turnSignature
                    pendingTurnKey = UUID.randomUUID().toString()
                    pendingTurnBody = body
                }
                val uiTurnKey = pendingTurnKey!!
                mutable.value = mutable.value.copy(messages = mutable.value.messages.withMessage(AiChatMessage("$uiTurnKey:user", state.prompt.trim(), true)))
                // An uncertain network result must replay the exact original payload.
                val started = try {
                    request(ownedRequest { api.sendAiTurn(pendingTurnKey!!, pendingTurnBody!!) }).data
                } catch (failure: ApiFailure) {
                    val pendingId = (failure.details as? JsonObject)?.str("turnId")
                    if (failure.code == "AI_REQUEST_IN_PROGRESS" && pendingId != null) {
                        request(ownedRequest { api.aiTurn(pendingId) }).data
                    } else throw failure
                }
                val id = started.str("turnId") ?: error("Máy chủ không trả mã lượt AI.")
                var turn = started
                var terminal = turn.str("status") in setOf("SUCCEEDED", "FAILED", "CANCELLED")
                for (attempt in 0 until 30) {
                    if (terminal) break
                    delay(900)
                    turn = request(ownedRequest { api.aiTurn(id) }).data
                    terminal = turn.str("status") in setOf("SUCCEEDED", "FAILED", "CANCELLED")
                }
                if (terminal) {
                    clearPendingTurn()
                }
                val answer = turn.str("answer")
                if (!answer.isNullOrBlank()) mutable.value = mutable.value.copy(
                    messages = mutable.value.messages.withMessage(AiChatMessage("$uiTurnKey:answer", answer, false)),
                    prompt = if (terminal && turn.str("status") == "SUCCEEDED") "" else mutable.value.prompt,
                )
                mutable.value = mutable.value.copy(
                    sending = false,
                    answer = turn.str("answer"),
                    briefingText = if (state.insight?.str("kind") == "BRIEFING" && turn.str("status") == "SUCCEEDED" && mutable.value.briefingText == null) answer else mutable.value.briefingText,
                    briefingAsOf = if (state.insight?.str("kind") == "BRIEFING" && answer != null && mutable.value.briefingText == null) state.preview?.str("asOf") else mutable.value.briefingAsOf,
                    savedConversationId = conversationId,
                    savedConversationVersion = version,
                    error = turn.str("errorCode")?.let(::apiFailureMessage) ?: if (!terminal) "Yêu cầu vẫn đang xử lý. Bấm gửi lại để tiếp tục kiểm tra cùng lượt, tránh tạo yêu cầu tính phí trùng." else if (turn.str("answer").isNullOrBlank()) "Lượt đã kết thúc nhưng chưa có nội dung trả lời." else null
                )
                if (conversationId != null) {
                    try {
                        val current = request(ownedRequest { api.conversation(conversationId) }).data
                        mutable.value = mutable.value.copy(savedConversationVersion = current.int("version"))
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Throwable) {
                        mutable.value = mutable.value.copy(
                            savedConversationVersion = null,
                            error = "Đã nhận câu trả lời nhưng chưa đồng bộ được phiên bản hội thoại. Lượt gửi tiếp theo sẽ tự tải lại.",
                        )
                    }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Throwable) {
                // Clear only definitive server outcomes. No automatic paid retry.
                if (failure is ApiFailure && failure.code in setOf(
                        "AI_PROVIDER_UNAVAILABLE",
                        "AI_PROVIDER_TIMEOUT",
                        "AI_OUTPUT_REJECTED",
                        "AI_TURN_FAILED",
                        "AI_TURN_CANCELLED",
                        "AI_EPHEMERAL_RESULT_UNAVAILABLE",
                        "RESOURCE_VERSION_CONFLICT"
                    )) {
                    clearPendingTurn()
                }
                mutable.value = mutable.value.copy(sending = false, error = failure.message ?: "Không gửi được yêu cầu AI.")
            }
        }.also { turnJob = it }
    }

    private suspend fun mutate(block: suspend () -> String) {
        mutable.value = mutable.value.copy(sending = true, error = null, statusMessage = null)
        try {
            val message = block()
            mutable.value = mutable.value.copy(sending = false, statusMessage = message)
            refresh()
        }
        catch (failure: CancellationException) { throw failure } catch (failure: Throwable) {
            mutable.value = mutable.value.copy(sending = false, error = failure.message ?: "Không cập nhật được consent.")
        }
    }
}

private suspend fun <T> request(response: Response<ApiDataEnvelope<T>>): ApiDataEnvelope<T> {
    if (!response.isSuccessful) throw parseApiFailure(response.code(), response.errorBody()?.string(), Json { ignoreUnknownKeys = true }, response.headers()["Retry-After"])
    return response.body() ?: error("Phản hồi máy chủ không hợp lệ.")
}
private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
private fun JsonObject.obj(key: String): JsonObject? = this[key]?.let { runCatching { it.jsonObject }.getOrNull() }

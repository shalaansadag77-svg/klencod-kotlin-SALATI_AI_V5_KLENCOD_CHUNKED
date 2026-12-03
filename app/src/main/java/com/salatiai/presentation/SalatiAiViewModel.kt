package com.salatiai.presentation

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.salatiai.core.llm.InferenceTelemetry
import com.salatiai.core.llm.SalatiModelMetadata
import com.salatiai.core.llm.SalatiTransformerEngine
import com.salatiai.core.llm.SamplingConfig
import com.salatiai.core.safety.IslamicVerificationLayer
import com.salatiai.core.online.OnlineKnowledgeClient
import com.salatiai.core.online.OnlineSourceSnippet
import com.salatiai.core.online.SourceOriginBadge
import com.salatiai.core.safety.VerificationReport
import com.salatiai.data.ChatMessageEntity
import com.salatiai.data.SalatiAiDatabase
import com.salatiai.data.UserMemoryEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ModelRuntimeStatus(val arabicLabel: String) {
    UNLOADED("غير محمّل"),
    LOADING("جاري التحميل..."),
    READY("جاهز (GQA + KV-Cache)"),
    ERROR("تعذر التحميل")
}

@OptIn(ExperimentalCoroutinesApi::class)
class SalatiAiViewModel(application: Application) : AndroidViewModel(application) {
    private val db = SalatiAiDatabase.getInstance(application)
    private val dao = db.chatDao()
    private val memDao = db.userMemoryDao()
    private val engine = SalatiTransformerEngine(application)
    private val verifier = IslamicVerificationLayer(application)
    private val onlineClient = OnlineKnowledgeClient(application)

    val metadata: SalatiModelMetadata = engine.loadMetadata()

    private val _currentSessionId = MutableStateFlow(newSessionKey())
    val currentSessionId: StateFlow<String> = _currentSessionId.asStateFlow()

    val sessions: StateFlow<List<String>> = dao.observeSessionIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val messages: StateFlow<List<ChatMessageEntity>> = _currentSessionId
        .flatMapLatest { sid -> dao.observeSession(sid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<UserMemoryEntity>> = memDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _modelStatus = MutableStateFlow(ModelRuntimeStatus.UNLOADED)
    val modelStatus: StateFlow<ModelRuntimeStatus> = _modelStatus.asStateFlow()

    private val _statusMessage = MutableStateFlow("النموذج جاهز للتحميل من الذاكرة المحلية (.saim)")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _streamingText = MutableStateFlow<String?>(null)
    val streamingText: StateFlow<String?> = _streamingText.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _sampling = MutableStateFlow(SamplingConfig())
    val sampling: StateFlow<SamplingConfig> = _sampling.asStateFlow()

    private val _telemetry = MutableStateFlow(InferenceTelemetry(usedHeapMb = engine.currentHeapMb()))
    val telemetry: StateFlow<InferenceTelemetry> = _telemetry.asStateFlow()

    private val _lastVerification = MutableStateFlow<VerificationReport?>(null)
    val lastVerification: StateFlow<VerificationReport?> = _lastVerification.asStateFlow()

    private val _onlineLookupEnabled = MutableStateFlow(false)
    val onlineLookupEnabled: StateFlow<Boolean> = _onlineLookupEnabled.asStateFlow()
    fun toggleOnlineLookup(enabled: Boolean) { _onlineLookupEnabled.value = enabled }

    private val _lastOnlineSnippet = MutableStateFlow<OnlineSourceSnippet?>(null)
    val lastOnlineSnippet: StateFlow<OnlineSourceSnippet?> = _lastOnlineSnippet.asStateFlow()

    fun isNetworkOnline(): Boolean = onlineClient.isOnline()

    private val _isDarkTheme = MutableStateFlow(false)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    fun toggleDarkTheme(enabled: Boolean) { _isDarkTheme.value = enabled }

    fun renameSession(oldId: String, newId: String) {
        val clean = newId.trim()
        if (clean.isEmpty() || clean == oldId) return
        viewModelScope.launch {
            dao.renameSession(oldId, clean)
            if (_currentSessionId.value == oldId) _currentSessionId.value = clean
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            dao.deleteSession(sessionId)
            if (_currentSessionId.value == sessionId) {
                _lastVerification.value = null
                _currentSessionId.value = newSessionKey()
            }
        }
    }

    fun regenerateLast() {
        val lastUser = messages.value.lastOrNull { it.isUser } ?: return
        sendQuestion(lastUser.text)
    }

    private var genJob: Job? = null

    init {
        loadModel()
    }

    fun loadModel() {
        if (_modelStatus.value == ModelRuntimeStatus.LOADING) return
        viewModelScope.launch {
            _modelStatus.value = ModelRuntimeStatus.LOADING
            _statusMessage.value = "جاري فك تكميم أوزان النموذج v2.1 (.saim) وتحميلها..."
            val res = engine.loadBundledModel()
            res.onSuccess { cfg ->
                _modelStatus.value = ModelRuntimeStatus.READY
                _telemetry.update { it.copy(usedHeapMb = engine.currentHeapMb()) }
                _statusMessage.value = "تم تحميل ${cfg.model_name} (${engine.parameterCount} معلمة • GQA ${cfg.n_heads}Q/${cfg.n_kv_heads}KV)."
            }.onFailure { err ->
                _modelStatus.value = ModelRuntimeStatus.ERROR
                _statusMessage.value = err.localizedMessage ?: "تعذر تحميل ملف النموذج."
            }
        }
    }

    fun importExternalModel(uri: Uri) {
        viewModelScope.launch {
            _modelStatus.value = ModelRuntimeStatus.LOADING
            _statusMessage.value = "جاري التحقق من توافق ملف .saim المستورد..."
            val res = engine.importExternalSaimModel(uri)
            res.onSuccess { cfg ->
                _modelStatus.value = ModelRuntimeStatus.READY
                _telemetry.update { it.copy(usedHeapMb = engine.currentHeapMb()) }
                _statusMessage.value = "تم استيراد وتشغيل ${cfg.model_name} (${engine.parameterCount} معلمة)."
            }.onFailure { err ->
                _modelStatus.value = ModelRuntimeStatus.ERROR
                _statusMessage.value = err.localizedMessage ?: "ملف النموذج غير متوافق."
            }
        }
    }

    fun unloadModel() {
        stopGeneration()
        engine.unloadModel()
        _modelStatus.value = ModelRuntimeStatus.UNLOADED
        _telemetry.update { it.copy(usedHeapMb = engine.currentHeapMb()) }
        _statusMessage.value = "تم تفريغ النموذج من الذاكرة."
    }

    fun updateSampling(transform: (SamplingConfig) -> SamplingConfig) = _sampling.update(transform)

    fun saveMemory(label: String, value: String) {
        if (label.isBlank() || value.isBlank()) return
        viewModelScope.launch {
            memDao.upsert(UserMemoryEntity(label = label.trim(), value = value.trim()))
        }
    }

    fun deleteMemory(item: UserMemoryEntity) {
        viewModelScope.launch { memDao.delete(item) }
    }

    fun clearMemories() {
        viewModelScope.launch { memDao.clearAll() }
    }

    fun sendQuestion(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        if (!engine.isLoaded) {
            _statusMessage.value = "يرجى تحميل النموذج أولاً من تبويب «النموذج والتدريب»."
            return
        }
        genJob?.cancel()
        val sid = _currentSessionId.value
        val recentTurns = messages.value.takeLast(2)
        val memSummary = memories.value.take(3).joinToString("؛ ") { "${it.label}: ${it.value}" }

        // Build clean prompt with bounded conversation context + local memory (separate from model weights)
        val prompt = buildString {
            append("<|system|>أنت صلاتي، مساعد ذكاء اصطناعي إسلامي عربي موثّق.")
            if (memSummary.isNotBlank()) append(" تفضيلات: $memSummary.")
            recentTurns.forEach { t ->
                if (t.isUser) append("<|user|>${t.text.take(60)}")
                else append("<|assistant|>${t.text.take(60)}")
            }
            append("<|user|>$trimmed<|assistant|>")
        }

        genJob = viewModelScope.launch {
            _isGenerating.value = true
            _streamingText.value = ""
            val ver = verifier.verify(trimmed)
            _lastVerification.value = ver
            val onlineHit = if (_onlineLookupEnabled.value && ver.references.isEmpty()) onlineClient.fetchArabicReference(trimmed) else null
            _lastOnlineSnippet.value = onlineHit
            val originBadge = when {
                onlineHit != null -> SourceOriginBadge.ONLINE_VERIFIED
                ver.references.isNotEmpty() -> SourceOriginBadge.VERIFIED_LOCAL
                else -> SourceOriginBadge.LOCAL_MODEL
            }
            dao.insert(ChatMessageEntity(sessionId = sid, isUser = true, text = trimmed))

            val res = engine.generateStreaming(
                prompt = prompt,
                sampling = _sampling.value,
                onPartialText = { acc -> _streamingText.value = acc }
            )
            res.onSuccess { (text, tel) ->
                _telemetry.value = tel
                val out = text.ifBlank { "لم يولّد النموذج نصاً لهذا السؤال (نموذج بحثي 1.87M معلمة)." }
                dao.insert(
                    ChatMessageEntity(
                        sessionId = sid,
                        isUser = false,
                        text = out,
                        metaNote = "${originBadge.arabicLabel} • ${tel.tokensGenerated} رمز • ${"%.1f".format(tel.tokensPerSec)} tok/s • TTFT ${tel.ttftMs}ms"
                    )
                )
            }.onFailure { err ->
                dao.insert(
                    ChatMessageEntity(
                        sessionId = sid,
                        isUser = false,
                        text = "خطأ أثناء الاستدلال المحلي: ${err.localizedMessage ?: "خطأ غير معروف"}",
                        metaNote = "خطأ محرك الاستدلال"
                    )
                )
            }
            _streamingText.value = null
            _isGenerating.value = false
        }
    }

    fun stopGeneration() {
        engine.cancelGeneration()
        genJob?.cancel()
        val partial = _streamingText.value
        if (!partial.isNullOrBlank()) {
            val sid = _currentSessionId.value
            viewModelScope.launch {
                dao.insert(ChatMessageEntity(sessionId = sid, isUser = false, text = partial, metaNote = "تم إيقاف التوليد"))
            }
        }
        _streamingText.value = null
        _isGenerating.value = false
    }

    fun startNewChat() {
        stopGeneration()
        _lastVerification.value = null
        _currentSessionId.value = newSessionKey()
    }

    fun selectSession(sessionId: String) {
        stopGeneration()
        _currentSessionId.value = sessionId
    }

    fun clearAllHistory() {
        stopGeneration()
        viewModelScope.launch {
            dao.clearAll()
            _lastVerification.value = null
            _currentSessionId.value = newSessionKey()
            _statusMessage.value = "تم مسح جميع المحادثات المحلية."
        }
    }

    private fun newSessionKey(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return "محادثة ${fmt.format(Date())}"
    }
}

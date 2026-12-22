package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ZeroAiApplication
import com.example.data.local.ChatEntity
import com.example.data.local.MessageEntity
import com.example.data.model.ApiTestState
import com.example.data.model.AppLanguage
import com.example.data.model.AppScreen
import com.example.data.model.CuratedModels
import com.example.data.model.OpenRouterModel
import com.example.data.model.PendingFile
import com.example.data.model.PendingImage
import com.example.data.model.SubscriptionPlan
import com.example.data.model.ThemeMode
import com.example.data.model.UserAccount
import com.example.data.model.UserSettings
import com.example.data.remote.AccountRepository
import com.example.data.remote.StreamEvent
import com.example.data.repository.ChatRepository
import com.example.i18n.stringsFor
import com.example.util.MediaHelper
import com.example.util.SpeechHelper
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ZeroAiViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: ChatRepository,
    private val authenticatedUid: String = ""
) : AndroidViewModel(application) {

    private val app = application as ZeroAiApplication
    val firebaseAuth = app.firebaseAuth
    private val accountRepo: AccountRepository? =
        if (authenticatedUid.isNotBlank()) app.accountRepository else null
    private val prefs = repository.preferences
    private val speechHelper = SpeechHelper(application)

    val settings: StateFlow<UserSettings> = repository.settingsFlow

    private val _userAccount = MutableStateFlow<UserAccount?>(null)
    val userAccount: StateFlow<UserAccount?> = _userAccount.asStateFlow()

    val isAdminUser: Boolean
        get() = accountRepo?.isCurrentUserAdmin(_userAccount.value) == true

    val isAdminState: StateFlow<Boolean> = _userAccount
        .map { account -> accountRepo?.isCurrentUserAdmin(account) == true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = accountRepo?.isCurrentUserAdmin(null) == true
        )

    private val _adminUsers = MutableStateFlow<List<UserAccount>>(emptyList())
    val adminUsers: StateFlow<List<UserAccount>> = _adminUsers.asStateFlow()

    private val _adminLoading = MutableStateFlow(false)
    val adminLoading: StateFlow<Boolean> = _adminLoading.asStateFlow()

    private val _adminError = MutableStateFlow<String?>(null)
    val adminError: StateFlow<String?> = _adminError.asStateFlow()

    private var accountObserverJob: Job? = null
    private var adminObserverJob: Job? = null

    val chats: StateFlow<List<ChatEntity>> = repository.chatsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _currentScreen = MutableStateFlow(AppScreen.CHAT)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _activeChatId = MutableStateFlow<String?>(null)
    val activeChatId: StateFlow<String?> = _activeChatId.asStateFlow()

    val messages: StateFlow<List<MessageEntity>> = _activeChatId
        .flatMapLatest { chatId ->
            if (chatId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeMessages(chatId)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _pendingImage = MutableStateFlow<PendingImage?>(null)
    val pendingImage: StateFlow<PendingImage?> = _pendingImage.asStateFlow()

    private val _pendingFile = MutableStateFlow<PendingFile?>(null)
    val pendingFile: StateFlow<PendingFile?> = _pendingFile.asStateFlow()

    private val _streamingMessageId = MutableStateFlow<String?>(null)
    val streamingMessageId: StateFlow<String?> = _streamingMessageId.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _availableModels = MutableStateFlow(CuratedModels.defaults)
    val availableModels: StateFlow<List<OpenRouterModel>> = _availableModels.asStateFlow()

    private val _isLoadingModels = MutableStateFlow(false)
    val isLoadingModels: StateFlow<Boolean> = _isLoadingModels.asStateFlow()

    private val _apiTestState = MutableStateFlow<ApiTestState>(ApiTestState.Idle)
    val apiTestState: StateFlow<ApiTestState> = _apiTestState.asStateFlow()

    val isListening: StateFlow<Boolean> = speechHelper.isListening
    val speakingMessageId: StateFlow<String?> = speechHelper.speakingMessageId
    val rmsLevel: StateFlow<Float> = speechHelper.rmsLevel

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private var generationJob: Job? = null

    init {
        if (authenticatedUid.isNotBlank()) {
            initializeAccountSession()
        }
    }

    private fun initializeAccountSession() {
        val accountRepository = accountRepo ?: return
        accountObserverJob?.cancel()
        accountObserverJob = viewModelScope.launch {
            accountRepository.ensureUserAccount()
                .onSuccess { initial ->
                    _userAccount.value = initial
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.localizedMessage ?: "Account sync failed")
                }

            accountRepository.observeCurrentAccount()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                }
                .collect { account ->
                    if (account != null) {
                        _userAccount.value = account
                    }
                }
        }
    }

    fun prepareForSignOut() {
        stopGeneration()
        speechHelper.stopSpeaking()
        accountObserverJob?.cancel()
        adminObserverJob?.cancel()
        accountObserverJob = null
        adminObserverJob = null
    }

    fun showNotice(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    fun navigateTo(screen: AppScreen) {
        if (screen == AppScreen.ADMIN_PANEL && !isAdminUser) return
        _currentScreen.value = screen
        if (screen != AppScreen.API_CONFIG) {
            _apiTestState.value = ApiTestState.Idle
        }
    }

    fun updateInput(value: String) {
        _inputText.value = value
    }

    fun startNewChat() {
        stopGeneration()
        speechHelper.stopSpeaking()
        _activeChatId.value = null
        _inputText.value = ""
        clearAttachments()
        _currentScreen.value = AppScreen.CHAT
    }

    fun selectChat(chat: ChatEntity) {
        stopGeneration()
        speechHelper.stopSpeaking()
        _activeChatId.value = chat.id
        clearAttachments()
        _currentScreen.value = AppScreen.CHAT
    }

    fun renameChat(chatId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameChat(chatId, newTitle)
        }
    }

    fun deleteChat(chatId: String) {
        viewModelScope.launch {
            if (_activeChatId.value == chatId) {
                stopGeneration()
                _activeChatId.value = null
            }
            repository.deleteChat(chatId)
        }
    }

    fun clearAllChats() {
        viewModelScope.launch {
            stopGeneration()
            speechHelper.stopSpeaking()
            _activeChatId.value = null
            repository.deleteAllChats()
        }
    }

    fun selectModel(modelId: String) {
        val cleaned = modelId.trim()
        if (cleaned.isEmpty()) return
        prefs.setSelectedModelId(cleaned)
        _activeChatId.value?.let { chatId ->
            viewModelScope.launch {
                repository.updateChatModel(chatId, cleaned)
            }
        }
    }

    fun fetchLiveModels() {
        if (_isLoadingModels.value) return
        _isLoadingModels.value = true
        viewModelScope.launch {
            val result = repository.fetchLiveModels()
            _isLoadingModels.value = false
            val strings = stringsFor(settings.value.language)
            result.onSuccess { liveModels ->
                if (liveModels.isNotEmpty()) {
                    val liveIds = liveModels.map { it.id }.toSet()
                    val combined = CuratedModels.defaults.filterNot { it.id in liveIds } + liveModels
                    _availableModels.value = combined
                    _snackbarEvents.tryEmit(strings.modelsUpdated)
                }
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: strings.testFailed)
            }
        }
    }

    fun attachImage(uri: Uri) {
        val account = _userAccount.value
        val lang = settings.value.language
        if (account != null && !account.canSendPhoto(isAdminUser)) {
            _snackbarEvents.tryEmit(
                when (lang) {
                    AppLanguage.KAZAKH -> "Фото лимиті аяқталды (${account.effectivePlan().photosLimit} фото). Тарифті жаңартыңыз!"
                    AppLanguage.RUSSIAN -> "Лимит фото исчерпан (${account.effectivePlan().photosLimit} фото). Обновите тариф!"
                    AppLanguage.ENGLISH -> "Photo limit reached (${account.effectivePlan().photosLimit} photos). Upgrade your plan!"
                }
            )
            navigateTo(AppScreen.SUBSCRIPTION)
            return
        }

        viewModelScope.launch {
            val strings = stringsFor(lang)
            MediaHelper.importAndCompressImage(app, uri)
                .onSuccess { img ->
                    _pendingImage.value?.let { MediaHelper.deleteLocalImage(it.localPath) }
                    _pendingImage.value = img
                    val currentModel = _availableModels.value.firstOrNull { it.id == settings.value.selectedModelId }
                    if (currentModel != null && !currentModel.supportsVision) {
                        _snackbarEvents.tryEmit(strings.visionTip)
                    }
                }
                .onFailure {
                    _snackbarEvents.tryEmit(strings.imageReadError)
                }
        }
    }

    fun removePendingImage() {
        _pendingImage.value?.let { MediaHelper.deleteLocalImage(it.localPath) }
        _pendingImage.value = null
    }

    fun attachFile(uri: Uri) {
        viewModelScope.launch {
            val strings = stringsFor(settings.value.language)
            MediaHelper.readFileAttachment(app, uri)
                .onSuccess { file -> _pendingFile.value = file }
                .onFailure { _snackbarEvents.tryEmit(strings.fileReadError) }
        }
    }

    fun removePendingFile() {
        _pendingFile.value = null
    }

    private fun clearAttachments() {
        _pendingImage.value = null
        _pendingFile.value = null
    }

    fun sendMessage(overrideText: String? = null) {
        if (_isGenerating.value) return
        val text = (overrideText ?: _inputText.value).trim()
        val img = _pendingImage.value
        val file = _pendingFile.value
        if (text.isEmpty() && img == null && file == null) return

        val currentSettings = settings.value
        val lang = currentSettings.language
        val account = _userAccount.value

        // Enforce subscription limits (25 messages / 5 photos on Free)
        if (account != null) {
            if (!account.canSendMessage(isAdminUser)) {
                _snackbarEvents.tryEmit(
                    when (lang) {
                        AppLanguage.KAZAKH -> "Лимит аяқталды (${account.effectivePlan().messagesLimit} сөз/хабарлама). Подписка алыңыз!"
                        AppLanguage.RUSSIAN -> "Лимит сообщений исчерпан (${account.effectivePlan().messagesLimit}). Оформите подписку!"
                        AppLanguage.ENGLISH -> "Message limit reached (${account.effectivePlan().messagesLimit}). Upgrade your plan!"
                    }
                )
                navigateTo(AppScreen.SUBSCRIPTION)
                return
            }
            if (img != null && !account.canSendPhoto(isAdminUser)) {
                _snackbarEvents.tryEmit(
                    when (lang) {
                        AppLanguage.KAZAKH -> "Фото лимиті аяқталды (${account.effectivePlan().photosLimit} фото). Подписка алыңыз!"
                        AppLanguage.RUSSIAN -> "Лимит фото исчерпан (${account.effectivePlan().photosLimit} фото). Оформите подписку!"
                        AppLanguage.ENGLISH -> "Photo limit reached (${account.effectivePlan().photosLimit} photos). Upgrade your plan!"
                    }
                )
                navigateTo(AppScreen.SUBSCRIPTION)
                return
            }
        }

        speechHelper.stopListening()
        speechHelper.stopSpeaking()

        _inputText.value = ""
        _pendingImage.value = null
        _pendingFile.value = null

        val modelId = currentSettings.selectedModelId
        val strings = stringsFor(lang)

        viewModelScope.launch {
            val titleSeed = when {
                text.isNotBlank() -> text
                img != null -> img.displayName
                else -> file?.displayName ?: strings.newChat
            }
            val chat = repository.ensureChat(_activeChatId.value, titleSeed, modelId)
            _activeChatId.value = chat.id

            repository.insertUserMessage(
                chatId = chat.id,
                text = text,
                image = img,
                file = file,
                modelId = modelId
            )

            val assistantPlaceholder = repository.insertAssistantPlaceholder(chat.id, modelId)

            if (!currentSettings.hasApiKey) {
                repository.updateMessageContent(
                    messageId = assistantPlaceholder.id,
                    content = strings.apiKeyMissingError,
                    isError = true
                )
                return@launch
            }

            // Record usage in Firestore (server-enforced +1 increment)
            if (authenticatedUid.isNotBlank()) {
                accountRepo?.recordUsage(hasPhoto = img != null)
            }

            runGeneration(
                chatId = chat.id,
                assistantMessageId = assistantPlaceholder.id,
                modelId = modelId,
                currentSettings = currentSettings
            )
        }
    }

    fun regenerateLastResponse() {
        val chatId = _activeChatId.value ?: return
        if (_isGenerating.value) return
        val currentSettings = settings.value
        val strings = stringsFor(currentSettings.language)

        val account = _userAccount.value
        if (account != null && !account.canSendMessage(isAdminUser)) {
            navigateTo(AppScreen.SUBSCRIPTION)
            return
        }

        viewModelScope.launch {
            val list = repository.getMessagesForChat(chatId)
            val lastAssistant = list.lastOrNull { it.role == "assistant" }
            if (lastAssistant != null) {
                repository.deleteMessage(lastAssistant.id)
            }
            val modelId = currentSettings.selectedModelId
            val placeholder = repository.insertAssistantPlaceholder(chatId, modelId)
            if (!currentSettings.hasApiKey) {
                repository.updateMessageContent(
                    messageId = placeholder.id,
                    content = strings.apiKeyMissingError,
                    isError = true
                )
                return@launch
            }
            if (authenticatedUid.isNotBlank()) {
                accountRepo?.recordUsage(hasPhoto = false)
            }
            runGeneration(
                chatId = chatId,
                assistantMessageId = placeholder.id,
                modelId = modelId,
                currentSettings = currentSettings
            )
        }
    }

    private fun runGeneration(
        chatId: String,
        assistantMessageId: String,
        modelId: String,
        currentSettings: UserSettings
    ) {
        _isGenerating.value = true
        _streamingMessageId.value = assistantMessageId

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            try {
                val outbound = repository.buildOutboundMessages(chatId, currentSettings)
                if (currentSettings.streamingEnabled) {
                    val buffer = StringBuilder()
                    var lastPersistMs = 0L
                    var finalAnswer = ""
                    var hadError = false

                    repository.streamCompletion(modelId, outbound, currentSettings)
                        .collect { event ->
                            when (event) {
                                is StreamEvent.Token -> {
                                    buffer.append(event.text)
                                    val now = System.currentTimeMillis()
                                    if (now - lastPersistMs >= 65L) {
                                        lastPersistMs = now
                                        repository.updateMessageContent(
                                            assistantMessageId,
                                            buffer.toString(),
                                            isError = false
                                        )
                                    }
                                }
                                is StreamEvent.Completed -> {
                                    finalAnswer = event.fullText
                                    repository.updateMessageContent(
                                        assistantMessageId,
                                        event.fullText,
                                        isError = false
                                    )
                                }
                                is StreamEvent.Failed -> {
                                    hadError = true
                                    val displayErr = if (buffer.isNotEmpty()) {
                                        buffer.toString()
                                    } else {
                                        event.message
                                    }
                                    repository.updateMessageContent(
                                        assistantMessageId,
                                        displayErr,
                                        isError = buffer.isEmpty()
                                    )
                                }
                            }
                        }

                    if (!hadError && finalAnswer.isNotBlank() && currentSettings.autoSpeakResponses) {
                        speakText(assistantMessageId, finalAnswer)
                    }
                } else {
                    val result = repository.nonStreamCompletion(modelId, outbound, currentSettings)
                    result.onSuccess { reply ->
                        repository.updateMessageContent(assistantMessageId, reply, isError = false)
                        if (currentSettings.autoSpeakResponses) {
                            speakText(assistantMessageId, reply)
                        }
                    }.onFailure { err ->
                        repository.updateMessageContent(
                            assistantMessageId,
                            err.localizedMessage ?: "Request failed.",
                            isError = true
                        )
                    }
                }
            } finally {
                _isGenerating.value = false
                _streamingMessageId.value = null
            }
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        _isGenerating.value = false
        _streamingMessageId.value = null
    }

    // --- Admin Panel Operations ---
    fun startObservingAdminUsers() {
        if (!isAdminUser) return
        val accountRepository = accountRepo ?: return
        adminObserverJob?.cancel()
        _adminLoading.value = true
        _adminError.value = null
        adminObserverJob = viewModelScope.launch {
            accountRepository.observeAllUsers()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    _adminLoading.value = false
                    _adminError.value = (firestoreError ?: error).localizedMessage ?: "Admin access failed"
                }
                .collect { list ->
                    _adminLoading.value = false
                    _adminUsers.value = list
                }
        }
    }

    fun lookupUserByCustomId(rawId: String, onFound: (UserAccount?) -> Unit) {
        if (!isAdminUser) return
        val accountRepository = accountRepo ?: return
        _adminError.value = null
        viewModelScope.launch {
            val lang = settings.value.language
            accountRepository.findUserByCustomId(rawId)
                .onSuccess { found ->
                    if (found == null) {
                        _snackbarEvents.tryEmit(
                            when (lang) {
                                AppLanguage.KAZAKH -> "Бұл ID табылмады"
                                AppLanguage.RUSSIAN -> "Пользователь с этим ID не найден"
                                AppLanguage.ENGLISH -> "No user found with that ID"
                            }
                        )
                    }
                    onFound(found)
                }
                .onFailure { err ->
                    _adminError.value = err.localizedMessage
                    onFound(null)
                }
        }
    }

    fun adminAssignPlan(targetUid: String, plan: SubscriptionPlan, durationDays: Int, resetUsage: Boolean) {
        if (!isAdminUser) return
        val accountRepository = accountRepo ?: return
        viewModelScope.launch {
            val lang = settings.value.language
            accountRepository.adminUpdateSubscription(targetUid, plan, durationDays, resetUsage)
                .onSuccess {
                    _snackbarEvents.tryEmit(
                        when (lang) {
                            AppLanguage.KAZAKH -> "Подписка жаңартылды: ${plan.displayName(lang)} (${plan.priceKzt}₸)"
                            AppLanguage.RUSSIAN -> "Подписка обновлена: ${plan.displayName(lang)} (${plan.priceKzt}₸)"
                            AppLanguage.ENGLISH -> "Subscription updated: ${plan.displayName(lang)}"
                        }
                    )
                }
                .onFailure { err ->
                    _adminError.value = err.localizedMessage
                }
        }
    }

    fun adminResetUserUsage(targetUid: String) {
        if (!isAdminUser) return
        val accountRepository = accountRepo ?: return
        viewModelScope.launch {
            val lang = settings.value.language
            accountRepository.adminResetUsage(targetUid)
                .onSuccess {
                    _snackbarEvents.tryEmit(
                        when (lang) {
                            AppLanguage.KAZAKH -> "Лимиттер нөлденді"
                            AppLanguage.RUSSIAN -> "Лимиты сброшены"
                            AppLanguage.ENGLISH -> "Usage limits reset"
                        }
                    )
                }
                .onFailure { err ->
                    _adminError.value = err.localizedMessage
                }
        }
    }

    // Voice Input & Output
    fun toggleVoiceInput() {
        val strings = stringsFor(settings.value.language)
        if (isListening.value) {
            speechHelper.stopListening()
            return
        }
        val basePrefix = _inputText.value.trim()
        speechHelper.startListening(
            language = settings.value.language,
            onPartialResult = { partial ->
                _inputText.value = if (basePrefix.isEmpty()) partial else "$basePrefix $partial"
            },
            onFinalResult = { finalText ->
                _inputText.value = if (basePrefix.isEmpty()) finalText else "$basePrefix $finalText"
            },
            onError = { code ->
                if (code == "UNAVAILABLE") {
                    _snackbarEvents.tryEmit(strings.speechNotAvailable)
                }
            }
        )
    }

    fun notifyMicPermissionDenied() {
        _snackbarEvents.tryEmit(stringsFor(settings.value.language).micPermissionDenied)
    }

    fun speakMessage(message: MessageEntity) {
        speakText(message.id, message.content)
    }

    private fun speakText(messageId: String, text: String) {
        val strings = stringsFor(settings.value.language)
        val (started, usedFallback) = speechHelper.speak(messageId, text, settings.value.language)
        if (!started) {
            _snackbarEvents.tryEmit(strings.ttsNotAvailable)
        } else if (usedFallback) {
            _snackbarEvents.tryEmit(strings.ttsKazakhFallback)
        }
    }

    // Settings updates
    fun setLanguage(language: AppLanguage) { prefs.setLanguage(language) }
    fun setThemeMode(mode: ThemeMode) { prefs.setThemeMode(mode) }
    fun setDisplayName(name: String) { prefs.setDisplayName(name) }
    fun setCustomSystemPrompt(prompt: String) { prefs.setCustomSystemPrompt(prompt) }
    fun setTemperature(temp: Float) { prefs.setTemperature(temp) }
    fun setMaxTokens(tokens: Int) { prefs.setMaxTokens(tokens) }
    fun setStreamingEnabled(enabled: Boolean) { prefs.setStreamingEnabled(enabled) }
    fun setAutoSpeakResponses(enabled: Boolean) {
        prefs.setAutoSpeakResponses(enabled)
        if (!enabled) speechHelper.stopSpeaking()
    }

    // API Key Configuration
    fun saveApiKey(rawKey: String) {
        prefs.saveApiKey(rawKey)
        _apiTestState.value = ApiTestState.Idle
        _snackbarEvents.tryEmit(stringsFor(settings.value.language).keySaved)
    }

    fun clearUserApiKey() {
        prefs.clearUserApiKey()
        _apiTestState.value = ApiTestState.Idle
        _snackbarEvents.tryEmit(stringsFor(settings.value.language).keyCleared)
    }

    fun testApiKey(candidateKey: String? = null) {
        _apiTestState.value = ApiTestState.Testing
        viewModelScope.launch {
            _apiTestState.value = repository.verifyApiKey(candidateKey)
        }
    }

    override fun onCleared() {
        super.onCleared()
        prepareForSignOut()
        speechHelper.release()
    }

    class Factory(
        private val application: Application,
        private val uid: String,
        private val repository: ChatRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ZeroAiViewModel(application, repository, uid) as T
        }
    }
}

package com.mikael.autonomousai

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.database.Cursor
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
import android.os.Environment
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.animation.AlphaAnimation
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

private data class ChatMessage(
    val role: String,
    var text: String,
    val attachmentName: String? = null
)

private data class ChatConversation(
    val id: String,
    var title: String,
    var updatedAt: Long,
    val messages: MutableList<ChatMessage> = mutableListOf()
)

class MainActivity : Activity() {
    private val backgroundColor = Color.rgb(13, 16, 25)
    private val surface = Color.rgb(22, 27, 40)
    private val surfaceRaised = Color.rgb(29, 35, 51)
    private val surfaceSoft = Color.rgb(36, 43, 61)
    private val border = Color.rgb(48, 57, 78)
    private val accent = Color.rgb(139, 125, 255)
    private val accentSoft = Color.rgb(44, 43, 78)
    private val textPrimary = Color.rgb(242, 244, 250)
    private val textSecondary = Color.rgb(160, 169, 190)
    private val success = Color.rgb(100, 210, 170)

    private lateinit var screenHost: FrameLayout
    private lateinit var navigationButtons: List<TextView>
    private lateinit var messageInput: EditText
    private val tabLabels = listOf("Conversar", "Modelos", "Tarefas", "GitHub", "Ajustes")
    private val tabIcons = listOf("✧", "▣", "◷", "⌘", "⚙")
    private val conversations = mutableListOf<ChatConversation>()
    private var selectedTab = 0
    private var currentConversationId = ""
    private var selectedAttachmentName: String? = null
    private var selectedAttachmentUri: Uri? = null
    private var modelLabel = "Qwen 3 0.6B"
    private var selectedEngineModelId = EngineModelCatalog.defaultModel.id
    private val downloadManager by lazy { getSystemService(DOWNLOAD_SERVICE) as DownloadManager }
    private val modelPreferences by lazy { getSharedPreferences("mikael_local_models", MODE_PRIVATE) }
    private val preferences by lazy { getSharedPreferences("mikael_chat_store", MODE_PRIVATE) }
    private val settingsPreferences by lazy { getSharedPreferences("mikael_settings", MODE_PRIVATE) }
    private val githubTokenStore by lazy { GitHubTokenStore(this) }
    private val exaApiKeyStore by lazy { ExaApiKeyStore(this) }
    private val agentToolClient by lazy { AgentToolClient(githubTokenStore, exaApiKeyStore) }
    private val localEngine by lazy { LocalInferenceRuntime.get(applicationContext) }
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var engineLoading = false
    private var engineLoadingModelId: String? = null
    private var engineDownloadProgressView: ProgressBar? = null
    private var engineDownloadStatusView: TextView? = null
    private var aiRequestRunning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTab = TabSelection.normalize(
            savedInstanceState?.getInt(STATE_SELECTED_TAB) ?: 0,
            tabLabels.size
        )
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        window.decorView.systemUiVisibility = 0
        selectedEngineModelId = settingsPreferences.getString(KEY_ENGINE_MODEL_ID, EngineModelCatalog.defaultModel.id)
            ?: EngineModelCatalog.defaultModel.id
        modelLabel = EngineModelCatalog.find(selectedEngineModelId)?.name ?: EngineModelCatalog.defaultModel.name
        loadConversations()
        currentConversationId = savedInstanceState?.getString(STATE_CONVERSATION_ID)
            ?: preferences.getString(KEY_CURRENT_CONVERSATION, null).orEmpty()
        if (findConversation(currentConversationId) == null) {
            currentConversationId = createConversation(save = false).id
        }
        buildRoot()
        renderScreen()
    }

    override fun onDestroy() {
        activityScope.cancel()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_SELECTED_TAB, selectedTab)
        outState.putString(STATE_CONVERSATION_ID, currentConversationId)
        super.onSaveInstanceState(outState)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ATTACHMENT && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            selectedAttachmentUri = uri
            selectedAttachmentName = resolveDisplayName(uri)
            renderScreen()
        }
    }

    private fun buildRoot() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
        }
        screenHost = FrameLayout(this)
        root.addView(screenHost, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(surface)
            setPadding(dp(7), dp(5), dp(7), dp(5))
        }
        navigationButtons = tabLabels.mapIndexed { index, label ->
            TextView(this).apply {
                text = "${tabIcons[index]}\n$label"
                textSize = 10f
                gravity = Gravity.CENTER
                setLineSpacing(dp(2).toFloat(), 1f)
                setPadding(dp(2), dp(7), dp(2), dp(7))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedTab = index
                    renderScreen()
                }
                nav.addView(this, LinearLayout.LayoutParams(0, dp(54), 1f))
            }
        }
        root.addView(nav, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(64)
        ))
        setContentView(root)
    }

    private fun renderScreen() {
        screenHost.removeAllViews()
        val screen = when (selectedTab) {
            0 -> buildChatScreen()
            1 -> buildModelsScreen()
            2 -> buildPlaceholderScreen(
                "Tarefas",
                "Acompanhe o que o agente estiver executando.",
                "Sua central de tarefas",
                "Quando a execução autônoma for implementada, as tarefas, etapas e resultados aparecerão aqui.",
                "◷"
            )
            3 -> buildGitHubScreen()
            else -> buildSettingsScreen()
        }
        screenHost.addView(screen, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        navigationButtons.forEachIndexed { index, button ->
            val active = index == selectedTab
            button.setTextColor(if (active) accent else textSecondary)
            button.typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            button.background = if (active) rounded(accentSoft, 18f) else rounded(Color.TRANSPARENT, 18f)
            button.isSelected = active
            button.contentDescription = "${tabLabels[index]} ${if (active) "selecionada" else ""}"
        }
        screen.startAnimation(AlphaAnimation(0.97f, 1f).apply { duration = 150 })
    }

    private fun buildChatScreen(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
        }
        root.addView(buildChatHeader(), matchWidth())
        root.addView(buildModelBar(), matchWidth())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(dp(14), dp(8), dp(14), dp(12))
            overScrollMode = ScrollView.OVER_SCROLL_NEVER
        }
        val messageList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(messageList, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ))

        val conversation = currentConversation()
        if (conversation.messages.isEmpty()) {
            buildWelcome(messageList)
        } else {
            conversation.messages.forEach { message ->
                messageList.addView(buildMessage(message), matchWidth())
            }
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(buildComposer(), matchWidth())
        if (conversation.messages.isNotEmpty()) {
            scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
        }
        return root
    }

    private fun buildChatHeader(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(9), dp(14), dp(5))
        }
        row.addView(actionButton("☰", "Abrir histórico") { showConversationHistory() },
            LinearLayout.LayoutParams(dp(42), dp(42)))
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        brand.addView(label("Mikael AI", 18f, textPrimary, true), matchWidth())
        brand.addView(label("Seu espaço de conversa", 11f, textSecondary), matchWidth())
        row.addView(brand, LinearLayout.LayoutParams(0, dp(44), 1f))
        row.addView(actionButton("＋", "Nova conversa") { startNewConversation() },
            LinearLayout.LayoutParams(dp(42), dp(42)))
        return row
    }

    private fun buildModelBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(17), dp(3), dp(14), dp(9))
        }
        val chip = TextView(this).apply {
            text = "✦  $modelLabel  ▾"
            textSize = 11f
            setTextColor(Color.rgb(205, 199, 255))
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = rounded(accentSoft, 16f, border)
            isClickable = true
            isFocusable = true
            setOnClickListener { showModelPicker() }
        }
        bar.addView(chip, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(32)
        ))
        val selectedEngineModel = EngineModelCatalog.find(selectedEngineModelId) ?: EngineModelCatalog.defaultModel
        val selectedCached = localEngine.isModelCached(selectedEngineModel)
        val statusText = when {
            localEngine.isLoaded() && localEngine.loadedModelId() == selectedEngineModel.id -> "  •  Modelo ativo"
            selectedCached -> "  •  Modelo baixado"
            else -> "  •  Modelo não instalado"
        }
        val status = label(statusText, 10f, textSecondary)
        bar.addView(status, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))
        return bar
    }

    private fun buildWelcome(parent: LinearLayout) {
        val welcome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(30), dp(8), dp(16))
        }
        val mark = TextView(this).apply {
            text = "✧"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(accentSoft, 24f, border)
        }
        welcome.addView(mark, LinearLayout.LayoutParams(dp(68), dp(68)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(20)
        })
        welcome.addView(label("Olá! O que vamos criar?", 24f, textPrimary, true).apply {
            gravity = Gravity.CENTER
        }, matchWidth())
        welcome.addView(label(
            "Converse, planeje projetos ou peça ajuda com programação.",
            13f, textSecondary
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(9), dp(12), dp(23))
        }, matchWidth())

        val promptRows = listOf(
            listOf("💻  Programar", "⌕  Pesquisar"),
            listOf("▤  Analisar arquivo", "✦  Explicar um assunto")
        )
        promptRows.forEach { prompts ->
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            prompts.forEach { prompt ->
                val title = prompt.substringAfter("  ")
                val chip = TextView(this).apply {
                    text = prompt
                    textSize = 11f
                    setTextColor(textPrimary)
                    gravity = Gravity.CENTER
                    setPadding(dp(10), dp(11), dp(10), dp(11))
                    background = rounded(surfaceRaised, 15f, border)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        messageInput.setText(when (title) {
                            "Programar" -> "Me ajude a desenvolver um projeto Android."
                            "Pesquisar" -> "Pesquise e organize informações sobre: "
                            "Analisar arquivo" -> "Quero analisar um arquivo."
                            else -> "Explique este assunto de forma simples: "
                        })
                        messageInput.setSelection(messageInput.text.length)
                        messageInput.requestFocus()
                    }
                }
                line.addView(chip, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                    bottomMargin = dp(8)
                })
            }
            welcome.addView(line, matchWidth())
        }
        parent.addView(welcome, matchWidth())
    }

    private fun buildMessage(message: ChatMessage): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (message.role == ROLE_USER) Gravity.END else Gravity.START
            setPadding(0, dp(7), 0, dp(7))
        }
        if (message.role == ROLE_ASSISTANT) {
            row.addView(label("✧  Mikael", 12f, Color.rgb(190, 181, 255), true),
                matchWrap())
        }
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(11), dp(14), dp(11))
            background = rounded(
                if (message.role == ROLE_USER) accentSoft else surfaceRaised,
                18f,
                if (message.role == ROLE_USER) null else border
            )
        }
        if (message.text.isNotBlank()) {
            bubble.addView(label(
                message.text, 14f, textPrimary
            ).apply { setTextIsSelectable(true) }, matchWrap())
        }
        message.attachmentName?.let { name ->
            bubble.addView(label("📎  $name", 12f, Color.rgb(203, 197, 255)),
                matchWrap())
            if (message.role == ROLE_USER) {
                bubble.addView(label("Anexo selecionado; o envio do arquivo para uma IA ainda não está conectado.", 10f, textSecondary),
                    matchWrap())
            }
        }
        row.addView(bubble, LinearLayout.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.82f).toInt().coerceAtLeast(dp(180)),
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        if (message.role == ROLE_ASSISTANT) {
            row.addView(label("Modelo local • resposta gerada no dispositivo", 10f, textSecondary)
                .apply { setPadding(dp(2), dp(5), 0, 0) }, matchWrap())
        }
        return row
    }

    private fun buildComposer(): LinearLayout {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(9))
            setBackgroundColor(backgroundColor)
        }
        if (selectedAttachmentName != null) {
            val attachment = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(7), dp(6), dp(7))
                background = rounded(surfaceRaised, 12f, border)
            }
            attachment.addView(label("📎  $selectedAttachmentName", 11f, textPrimary),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            attachment.addView(actionButton("×", "Remover anexo") {
                selectedAttachmentName = null
                selectedAttachmentUri = null
                renderScreen()
            }, LinearLayout.LayoutParams(dp(32), dp(32)))
            outer.addView(attachment, matchWidth())
            (attachment.layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(7)
        }

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = rounded(surfaceRaised, 22f, border)
        }
        composer.addView(actionButton("＋", "Anexar arquivo") {
            openAttachmentPicker()
        }, LinearLayout.LayoutParams(dp(40), dp(42)))

        messageInput = EditText(this).apply {
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            hint = "Pergunte qualquer coisa..."
            textSize = 14f
            minLines = 1
            maxLines = 4
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), dp(8), dp(5), dp(8))
            background = rounded(Color.TRANSPARENT, 0f)
            imeOptions = EditorInfo.IME_ACTION_SEND
            setSingleLine(false)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendMessage()
                    true
                } else false
            }
        }
        composer.addView(messageInput, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ).apply {
            bottomMargin = dp(1)
        })
        composer.addView(actionButton("↑", "Enviar mensagem", true) {
            sendMessage()
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        outer.addView(composer, matchWidth())
        outer.addView(label(
            "Ferramentas integradas: pesquisa web (Exa) e GitHub. Configure as chaves em Ajustes; escritas pedem aprovação.",
            10f, textSecondary
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }, matchWidth())
        return outer
    }

    private fun sendMessage() {
        val content = messageInput.text.toString().trim()
        val attachment = selectedAttachmentName
        if (content.isEmpty() && attachment == null) return
        if (aiRequestRunning || engineLoading) {
            Toast.makeText(this, "Aguarde a operação atual terminar.", Toast.LENGTH_SHORT).show()
            return
        }

        val selectedModel = EngineModelCatalog.find(selectedEngineModelId) ?: EngineModelCatalog.defaultModel
        val cached = localEngine.isModelCached(selectedModel)
        val modelAlreadyLoaded = localEngine.isLoaded() && localEngine.loadedModelId() == selectedModel.id
        val needsLoad = !modelAlreadyLoaded

        if (content.isNotBlank() && needsLoad && !cached) {
            if (!settingsPreferences.getBoolean(KEY_INTERNET_ENABLED, true)) {
                Toast.makeText(this, "Ative a Internet em Configurações para baixar este modelo.", Toast.LENGTH_LONG).show()
                return
            }
            val requiredFree = (selectedModel.minimumFreeBytes -
                localEngine.downloadedModelBytes(selectedModel)).coerceAtLeast(200_000_000L)
            val available = StatFs(filesDir.absolutePath).availableBytes
            if (available < requiredFree) {
                Toast.makeText(
                    this,
                    "Libere pelo menos ${formatBytes(requiredFree)} para baixar/retomar este modelo.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
        }

        val conversation = currentConversation()
        conversation.messages.add(ChatMessage(ROLE_USER, content, attachment))
        if (conversation.title == "Nova conversa") {
            conversation.title = content.take(38).ifBlank { attachment ?: "Arquivo" }
        }
        conversation.updatedAt = System.currentTimeMillis()

        val assistantMessage = ChatMessage(
            ROLE_ASSISTANT,
            when {
                content.isBlank() && attachment != null -> "Ainda não consigo ler o conteúdo dos anexos. Envie o texto diretamente na mensagem."
                modelAlreadyLoaded -> "Pensando com ${selectedModel.name}..."
                cached -> "Carregando ${selectedModel.name} da memória local..."
                else -> "Baixando ${selectedModel.name} • ${selectedModel.displaySize}..."
            }
        )
        conversation.messages.add(assistantMessage)
        selectedAttachmentName = null
        selectedAttachmentUri = null
        saveConversations()
        aiRequestRunning = content.isNotBlank()
        if (content.isNotBlank() && needsLoad) {
            engineLoading = true
            engineLoadingModelId = selectedModel.id
        }
        renderScreen()

        if (content.isBlank()) return

        // Promote the process before long model loading/inference so Android
        // is less likely to kill the request when the user switches apps.
        startForegroundService(Intent(this, AiInferenceService::class.java))
        activityScope.launch {
            val progressMonitor = if (needsLoad && !cached) launch {
                while (isActive && engineLoadingModelId == selectedModel.id) {
                    val bytes = withContext(Dispatchers.IO) {
                        localEngine.downloadedModelBytes(selectedModel)
                            .coerceAtMost(selectedModel.downloadBytes)
                    }
                    val percent = ((bytes * 100L) / selectedModel.downloadBytes.coerceAtLeast(1L))
                        .toInt().coerceIn(0, 99)
                    engineDownloadProgressView?.let { it.progress = percent; it.isIndeterminate = false }
                    val tokenizerCached = withContext(Dispatchers.IO) {
                        localEngine.isTokenizerCached(selectedModel)
                    }
                    engineDownloadStatusView?.text = when {
                        localEngine.isModelCached(selectedModel) ->
                            "Pesos e tokenizer baixados • carregando na RAM..."
                        bytes >= (selectedModel.downloadBytes * 0.90).toLong() && !tokenizerCached ->
                            "Pesos baixados • buscando tokenizer e arquivos auxiliares..."
                        bytes > 0L -> "Baixando pesos: ${formatBytes(bytes)} / ${selectedModel.displaySize} • $percent%"
                        else -> "Conectando ao Hugging Face e iniciando download..."
                    }
                    delay(900)
                }
            } else null

            try {
                if (needsLoad) {
                    withContext(Dispatchers.IO) { localEngine.prepare(selectedModel.id) }
                    engineLoading = false
                    engineLoadingModelId = null
                    if (!isFinishing && !isDestroyed) renderScreen()
                }
                modelLabel = selectedModel.name
                settingsPreferences.edit().putString(KEY_ENGINE_MODEL_ID, selectedModel.id).apply()
                val answer = runAgentTurn(
                    conversation = conversation,
                    assistantMessage = assistantMessage,
                    prompt = content,
                    modelId = selectedModel.id
                )
                assistantMessage.text = if (attachment != null) {
                    "$answer\n\nObservação: o arquivo '$attachment' foi anexado, mas ainda não foi lido pelo motor."
                } else answer
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                assistantMessage.text = "Não consegui gerar uma resposta local. ${error.message ?: "Verifique o espaço livre e tente novamente."}"
            } finally {
                progressMonitor?.cancel()
                stopService(Intent(this@MainActivity, AiInferenceService::class.java))
                aiRequestRunning = false
                engineLoading = false
                engineLoadingModelId = null
                conversation.updatedAt = System.currentTimeMillis()
                if (!isFinishing && !isDestroyed) {
                    saveConversations()
                    renderScreen()
                }
            }
        }
    }

    private suspend fun runAgentTurn(
        conversation: ChatConversation,
        assistantMessage: ChatMessage,
        prompt: String,
        modelId: String
    ): String {
        // Handle simple greetings deterministically; tiny local models often echo
        // their tool manual instead of producing a conversational greeting.
        AgentToolProtocol.greetingResponse(prompt)?.let { return it }

        // Compact local models can copy an earlier assistant answer.
        // Keep the visible transcript in storage, but start each inference
        // with an empty native history so an old answer cannot dominate.
        if (AgentToolProtocol.isRepositoryCountRequest(prompt)) {
            if (!settingsPreferences.getBoolean(KEY_INTERNET_ENABLED, true)) {
                return "Ative a Internet em Configurações para consultar a quantidade de repositórios."
            }
            return withContext(Dispatchers.IO) {
                agentToolClient.executeRead(
                    AgentToolCall("github_count_repositories", JSONObject())
                )
            }
        }

        val toolsEnabled = AgentToolProtocol.requiresTools(prompt)
        var response = withContext(Dispatchers.IO) {
            localEngine.chat(
                conversation.id,
                AgentToolProtocol.promptForModel(prompt),
                emptyList(),
                modelId,
                resetHistory = true
            )
        }

        if (!toolsEnabled) {
            return if (AgentToolProtocol.containsInternalToolLeak(response)) {
                "Não consegui formular uma resposta adequada. Tente perguntar de outra maneira."
            } else {
                AgentToolProtocol.cleanAssistantResponse(response)
            }
        }

        var executedTools = 0
        while (executedTools < MAX_AGENT_TOOL_CALLS) {
            val call = AgentToolProtocol.parse(response) ?: return if (
                response.contains("<tool_call", ignoreCase = true) ||
                AgentToolProtocol.containsInternalToolLeak(response)
            ) {
                "Não consegui interpretar a solicitação para usar uma ferramenta. Diga qual repositório ou pesquisa deseja realizar."
            } else {
                AgentToolProtocol.cleanAssistantResponse(response)
            }
            if (!settingsPreferences.getBoolean(KEY_INTERNET_ENABLED, true)) {
                return "Não executei a ferramenta ${call.name}: o acesso à Internet está desativado em Configurações. Ative a Internet para usar a pesquisa e o GitHub."
            }

            assistantMessage.text = when {
                call.name == "search_web" -> "Aguardando aprovação da pesquisa web..."
                call.name.startsWith("github_") -> "Consultando o GitHub..."
                else -> "Preparando ferramenta..."
            }
            saveConversations()
            if (!isFinishing && !isDestroyed) renderScreen()

            val toolResult = try {
                if (AgentToolProtocol.requiresApproval(call)) {
                    val reviewedWebSearchQuery = if (call.name == "search_web") {
                        AgentToolProtocol.normalizedWebSearchQuery(call.arguments.optString("query"))
                    } else null
                    val preview = withContext(Dispatchers.IO) { agentToolClient.writePreview(call) }
                    val reviewFiles = if (call.name == "github_write_file" || call.name == "github_write_files") {
                        withContext(Dispatchers.IO) { AgentToolProtocol.reviewFiles(call) }
                    } else null
                    if (confirmAgentToolCall(call.name, preview, reviewFiles)) {
                        withContext(Dispatchers.IO) {
                            if (call.name == "search_web") {
                                agentToolClient.executeRead(call, reviewedWebSearchQuery)
                            } else agentToolClient.executeApprovedWrite(call)
                        }
                    } else {
                        "O usuário recusou ou cancelou a ação. Nenhum dado foi enviado e nenhuma alteração foi realizada."
                    }
                } else {
                    withContext(Dispatchers.IO) { agentToolClient.executeRead(call) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                "A ferramenta falhou: ${error.message ?: "erro desconhecido"}. Não afirme que a ação foi concluída."
            }

            withContext(Dispatchers.IO) {
                localEngine.pushToolResult(call.name, toolResult)
            }
            executedTools++
            assistantMessage.text = "Resultado da ferramenta recebido. Preparando a resposta..."
            if (!isFinishing && !isDestroyed) renderScreen()

            response = withContext(Dispatchers.IO) {
                localEngine.chat(
                    conversation.id,
                    "Use o resultado da ferramenta para continuar a tarefa original. Se precisar de outra ferramenta, faça uma chamada válida no formato solicitado. Não invente resultados.",
                    emptyList(),
                    modelId
                )
            }
        }

        return if (AgentToolProtocol.parse(response) != null) {
            "Atingi o limite de $MAX_AGENT_TOOL_CALLS chamadas de ferramenta nesta mensagem. Peça para continuar a tarefa em outra mensagem."
        } else if (AgentToolProtocol.containsInternalToolLeak(response)) {
            "A tarefa não foi concluída porque o modelo não conseguiu formular a próxima ação corretamente."
        } else {
            AgentToolProtocol.cleanAssistantResponse(response)
        }
    }

    private suspend fun confirmAgentToolCall(
        toolName: String,
        preview: String,
        reviewFiles: List<AgentToolReviewFile>? = null
    ): Boolean {
        if (reviewFiles != null) return confirmFileReview(toolName, preview, reviewFiles)
        return suspendCancellableCoroutine { continuation ->
            if (isFinishing || isDestroyed) {
                continuation.resume(false)
                return@suspendCancellableCoroutine
            }
            val actionLabel = when (toolName) {
                "search_web" -> "pesquisar na web usando a Exa"
                "github_write_file" -> "gravar/atualizar arquivo"
                "github_write_files" -> "criar commit com vários arquivos"
                "github_create_issue" -> "criar issue"
                "github_create_repository" -> "criar repositório"
                "github_create_branch" -> "criar branch"
                "github_create_pull_request" -> "abrir pull request"
                "github_merge_pull_request" -> "mesclar pull request"
                "github_comment_issue" -> "publicar comentário"
                "github_dispatch_workflow" -> "disparar workflow"
                "github_rerun_workflow" -> "reexecutar workflow"
                "github_cancel_workflow" -> "cancelar workflow"
                "github_delete_file" -> "EXCLUIR arquivo"
                "github_delete_branch" -> "EXCLUIR branch"
                else -> "executar ação no GitHub"
            }
            val dialog = AlertDialog.Builder(this)
                .setTitle("A IA quer $actionLabel")
                .setMessage(
                    preview + System.lineSeparator() + System.lineSeparator() +
                        if (toolName == "search_web") {
                            "A consulta será enviada à Exa somente após sua aprovação. Sem aprovação, nada será enviado."
                        } else {
                            "Esta operação será enviada ao GitHub somente depois da sua aprovação. Confira os detalhes antes de continuar."
                        }
                )
                .setCancelable(false)
                .setNegativeButton("Cancelar") { _, _ ->
                    if (continuation.isActive) continuation.resume(false)
                }
                .setPositiveButton("Confirmar ação") { _, _ ->
                    if (continuation.isActive) continuation.resume(true)
                }
                .create()
            continuation.invokeOnCancellation { dialog.dismiss() }
            dialog.show()
        }
    }

    private suspend fun confirmFileReview(
        toolName: String,
        summary: String,
        files: List<AgentToolReviewFile>
    ): Boolean = suspendCancellableCoroutine { continuation ->
        if (isFinishing || isDestroyed || files.isEmpty()) {
            continuation.resume(false)
            return@suspendCancellableCoroutine
        }
        val pageVisited = BooleanArray(files.size)
        var current = 0
        var laidOutPage = -1
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
        }
        val summaryView = TextView(this).apply {
            text = AgentToolProtocol.renderReviewText(summary) +
                "\n\nControles e caracteres invisíveis são marcados como ⟦TIPO U+XXXX⟧ apenas nesta visualização; o valor original, sem alterações, é o que seria enviado. " +
                "Espaços comuns e quebras de linha são preservados. Revise cada arquivo por inteiro rolando até o final; um arquivo é exibido por vez."
            textSize = 14f
            setTextColor(textPrimary)
            contentDescription = text.toString()
        }
        root.addView(summaryView, LinearLayout.LayoutParams(-1, -2))
        val pageLabel = TextView(this).apply {
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
            setPadding(0, dp(10), 0, dp(6))
        }
        root.addView(pageLabel, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isFocusable = true
            isFocusableInTouchMode = true
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
            setBackgroundColor(surface)
        }
        val fileContent = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(textPrimary)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setTextIsSelectable(true)
            setTextDirection(android.view.View.TEXT_DIRECTION_FIRST_STRONG_LTR)
        }
        scroll.addView(fileContent, android.widget.FrameLayout.LayoutParams(-1, -2))
        val availableHeightDp = (resources.displayMetrics.heightPixels / resources.displayMetrics.density).toInt()
        // Leave room for the summary, filename, progress, navigation, dialog title, and actions.
        // A short phone viewport must not hide the file-navigation or approval controls.
        val scrollHeight = dp(minOf(400, maxOf(160, availableHeightDp * 40 / 100)))
        root.addView(scroll, LinearLayout.LayoutParams(-1, scrollHeight))
        val reviewStatus = TextView(this).apply {
            textSize = 12f
            setTextColor(textSecondary)
            setPadding(0, dp(6), 0, dp(2))
            accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        root.addView(reviewStatus, LinearLayout.LayoutParams(-1, -2))

        lateinit var dialog: AlertDialog
        fun updateStatus() {
            val reviewed = pageVisited.count { it }
            reviewStatus.text = "Arquivos integralmente percorridos: $reviewed/${files.size}. Role cada página até o final para habilitar aprovação."
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = reviewed == files.size
        }
        fun displayPage(index: Int) {
            current = index
            val file = files[index]
            pageLabel.text = "Arquivo ${index + 1}/${files.size}: ${AgentToolProtocol.renderReviewText(file.path)}"
            laidOutPage = -1
            val visibleContent = AgentToolProtocol.renderReviewText(file.content)
            fileContent.text = visibleContent
            scroll.scrollTo(0, 0)
            fileContent.post {
                // Wait for a real layout pass before using canScrollVertically; otherwise the
                // previous page's height can make a long new page appear fully reviewed.
                val observer = fileContent.viewTreeObserver
                if (observer.isAlive) {
                    observer.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                        override fun onPreDraw(): Boolean {
                            if (observer.isAlive) observer.removeOnPreDrawListener(this)
                            if (current == index && fileContent.text.length == visibleContent.length && fileContent.height > 0) {
                                laidOutPage = index
                                if (!scroll.canScrollVertically(1)) pageVisited[index] = true
                            }
                            updateStatus()
                            return true
                        }
                    })
                    scroll.requestLayout()
                }
            }
            updateStatus()
        }
        scroll.setOnScrollChangeListener { _, _, _, _, _ ->
            if (laidOutPage == current && !scroll.canScrollVertically(1)) pageVisited[current] = true
            updateStatus()
        }
        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val previous = TextView(this).apply {
            text = "‹ Anterior"
            textSize = 14f
            setTextColor(accent)
            gravity = Gravity.CENTER
            contentDescription = "Arquivo anterior"
            setPadding(dp(8), dp(12), dp(8), dp(12))
            setOnClickListener { if (current > 0) displayPage(current - 1) }
        }
        val next = TextView(this).apply {
            text = "Próximo ›"
            textSize = 14f
            setTextColor(accent)
            gravity = Gravity.CENTER
            contentDescription = "Próximo arquivo"
            setPadding(dp(8), dp(12), dp(8), dp(12))
            setOnClickListener { if (current < files.lastIndex) displayPage(current + 1) }
        }
        navigation.addView(previous, LinearLayout.LayoutParams(0, -2, 1f))
        navigation.addView(next, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(navigation, LinearLayout.LayoutParams(-1, -2))
        val actionLabel = if (toolName == "github_write_files") "Aprovar commit" else "Aprovar gravação"
        dialog = AlertDialog.Builder(this)
            .setTitle("Revisão integral antes de aprovar")
            .setView(root)
            .setCancelable(false)
            .setNegativeButton("Cancelar") { _, _ -> if (continuation.isActive) continuation.resume(false) }
            .setPositiveButton(actionLabel, null)
            .create()
        continuation.invokeOnCancellation { dialog.dismiss() }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (pageVisited.all { it } && continuation.isActive) {
                    continuation.resume(true)
                    dialog.dismiss()
                }
            }
            updateStatus()
        }
        displayPage(0)
        dialog.show()
        // AlertDialog enables buttons on show; apply the fail-closed state again after it is visible.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
        root.post { updateStatus() }
    }

    private fun showConversationHistory() {
        val entries = conversations.sortedByDescending { it.updatedAt }
        val names = entries.map { it.title.ifBlank { "Nova conversa" } }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Conversas recentes")
            .setItems(names) { _, which ->
                currentConversationId = entries[which].id
                preferences.edit().putString(KEY_CURRENT_CONVERSATION, currentConversationId).apply()
                selectedTab = 0
                renderScreen()
            }
            .setPositiveButton("＋ Nova conversa") { _, _ -> startNewConversation() }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun showModelPicker() {
        AlertDialog.Builder(this)
            .setTitle("Modelo de IA")
            .setItems(arrayOf("Escolher / baixar modelo", "Configurações")) { _, which ->
                when (which) {
                    0 -> { selectedTab = 1; renderScreen() }
                    else -> { selectedTab = 4; renderScreen() }
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun startNewConversation() {
        val conversation = createConversation(save = true)
        currentConversationId = conversation.id
        selectedAttachmentName = null
        selectedAttachmentUri = null
        selectedTab = 0
        preferences.edit().putString(KEY_CURRENT_CONVERSATION, currentConversationId).apply()
        renderScreen()
    }


    private fun buildModelsScreen(): ScrollView {
        engineDownloadProgressView = null
        engineDownloadStatusView = null
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(24))
        }
        val deviceRam = deviceRamGb()
        content.addView(pageHeader("Modelos de IA", "Escolha, baixe e carregue modelos que o motor local suporta."), matchWidth())
        content.addView(infoCard(
            "CPU",
            "Seu aparelho",
            "RAM total detectada: cerca de $deviceRam GB",
            "A RAM recomendada é uma estimativa do aparelho inteiro, não a memória livre do aplicativo. O Android e outros apps também consomem RAM. No Galaxy A12, comece pelo Qwen 3 0.6B."
        ), matchWidth())
        EngineModelCatalog.models.forEach { model ->
            content.addView(buildInferenceEngineCard(model), matchWidth())
        }
        content.addView(label(
            "TAMANHOS E RAM SÃO ESTIMATIVAS. O download inclui arquivos auxiliares de tokenizer e configuração, por isso pode variar. Apenas um modelo fica carregado na RAM por vez; os modelos já baixados ficam no cache do aplicativo.",
            10f, textSecondary
        ).apply { setPadding(dp(3), dp(8), dp(3), dp(12)) }, matchWidth())

        content.addView(label(
            "DOWNLOADS GGUF ANTIGOS (AINDA NÃO CARREGÁVEIS PELO MOTOR)",
            11f, Color.rgb(190, 181, 255), true
        ).apply { setPadding(dp(2), dp(13), 0, dp(8)) }, matchWidth())
        LocalModelCatalog.models.forEach { model ->
            content.addView(buildLocalModelCard(model), matchWidth())
        }
        content.addView(label(
            "Os modelos do motor Onde e os downloads antigos ficam no armazenamento privado. Desinstalar o app remove os arquivos e o cache.",
            10f, textSecondary
        ).apply { setPadding(dp(3), dp(5), dp(3), dp(8)) }, matchWidth())
        return ScrollView(this).apply {
            setBackgroundColor(backgroundColor)
            isFillViewport = true
            addView(content, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun buildInferenceEngineCard(model: EngineModel): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(15), dp(15), dp(15))
            background = rounded(surface, 18f, border)
        }
        val cached = localEngine.isModelCached(model)
        val downloaded = localEngine.downloadedModelBytes(model).coerceAtMost(model.downloadBytes)
        val percent = if (cached) 100 else
            ((downloaded * 100L) / model.downloadBytes.coerceAtLeast(1L)).toInt().coerceIn(0, 99)
        val loaded = localEngine.isLoaded() && localEngine.loadedModelId() == model.id

        card.addView(label(
            if (model.recommendedForGalaxyA12) "✦  ${model.name}  •  Recomendado para A12" else model.name,
            16f, textPrimary, true
        ), matchWidth())
        card.addView(label(model.description, 12f, textSecondary).apply {
            setPadding(0, dp(6), 0, dp(9))
        }, matchWidth())
        card.addView(label("Download: ${model.displaySize}   •   RAM recomendada: ${model.recommendedRamGb} GB+", 12f, Color.rgb(190, 181, 255), true), matchWidth())
        card.addView(label(
            "Arquivo: ${formatBytes(downloaded)} / ${model.displaySize}  •  ${percent}%",
            10f, textSecondary
        ).apply { setPadding(0, dp(8), 0, dp(4)) }, matchWidth())

        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            this.progress = percent
            isIndeterminate = engineLoadingModelId == model.id && downloaded == 0L
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(surfaceSoft)
        }
        card.addView(progress, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(7)
        ))
        if (engineLoadingModelId == model.id) {
            engineDownloadProgressView = progress
            val statusView = label(
                if (cached) "Modelo baixado • carregando na RAM..." else "Preparando download...",
                10f, textSecondary
            ).apply { setPadding(0, dp(5), 0, dp(3)) }
            engineDownloadStatusView = statusView
            card.addView(statusView, matchWidth())
        } else {
            val status = when {
                loaded -> "Ativo na memória"
                cached -> "Baixado e guardado no aparelho"
                downloaded > 0L -> "Download parcial guardado • pode retomar"
                else -> model.deviceNote
            }
            card.addView(label(status, 10f, if (loaded || cached) success else textSecondary)
                .apply { setPadding(0, dp(5), 0, dp(3)) }, matchWidth())
        }

        val action = when {
            engineLoading -> modelAction(
                if (engineLoadingModelId == model.id) "Baixando / carregando..." else "Aguarde o outro modelo",
                false
            ) { }
            loaded -> modelAction("Descarregar da memória", false) { stopLocalEngine() }
            else -> modelAction(
                when {
                    cached -> "Carregar modelo"
                    downloaded > 0L -> "Continuar download e carregar"
                    localEngine.isLoaded() -> "Baixar e trocar modelo"
                    else -> "Baixar e carregar"
                },
                true
            ) { startLocalEngine(model) }
        }
        action.isEnabled = !engineLoading
        card.addView(action, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
        ).apply { topMargin = dp(10) })

        return card.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(11) }
        }
    }

    private fun deviceRamGb(): Int {
        return try {
            val manager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(info)
            ((info.totalMem / (1024.0 * 1024.0 * 1024.0)) + 0.5).toInt().coerceAtLeast(1)
        } catch (_: Exception) {
            4
        }
    }

    private fun formatBytes(bytes: Long): String {
        return if (bytes >= 1_000_000_000L) {
            String.format(java.util.Locale.US, "%.2f GB", bytes / 1_000_000_000.0)
        } else {
            String.format(java.util.Locale.US, "%.0f MB", bytes / 1_000_000.0)
        }
    }

    private fun startLocalEngine(model: EngineModel) {
        if (engineLoading || aiRequestRunning) return
        val cached = localEngine.isModelCached(model)
        val internetAllowed = settingsPreferences.getBoolean(KEY_INTERNET_ENABLED, true)
        if (!cached && !internetAllowed) {
            Toast.makeText(this, "Ative a Internet em Configurações para baixar este modelo.", Toast.LENGTH_LONG).show()
            return
        }
        val available = StatFs(filesDir.absolutePath).availableBytes
        if (!cached && available < model.minimumFreeBytes) {
            Toast.makeText(
                this,
                "Este modelo precisa de pelo menos ${formatBytes(model.minimumFreeBytes)} livres. Espaço atual: ${formatBytes(available)}.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val deviceRam = deviceRamGb()
        if (deviceRam < model.recommendedRamGb) {
            AlertDialog.Builder(this)
                .setTitle("Modelo pesado para este aparelho")
                .setMessage(
                    "Este modelo recomenda pelo menos ${model.recommendedRamGb} GB de RAM. O aparelho tem aproximadamente $deviceRam GB no total, e o Android também precisa de memória. Pode ficar muito lento ou fechar por falta de RAM. Deseja tentar mesmo assim?"
                )
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Tentar mesmo assim") { _, _ -> beginLocalModelLoad(model) }
                .show()
        } else {
            beginLocalModelLoad(model)
        }
    }

    private fun beginLocalModelLoad(model: EngineModel) {
        if (engineLoading || aiRequestRunning) return
        selectedEngineModelId = model.id
        modelLabel = model.name
        settingsPreferences.edit()
            .putString(KEY_ENGINE_MODEL_ID, model.id)
            .apply()
        engineLoading = true
        engineLoadingModelId = model.id
        renderScreen()

        activityScope.launch {
            val progressMonitor = launch {
                while (isActive) {
                    val bytes = withContext(Dispatchers.IO) {
                        localEngine.downloadedModelBytes(model).coerceAtMost(model.downloadBytes)
                    }
                    val isCached = withContext(Dispatchers.IO) { localEngine.isModelCached(model) }
                    val progress = if (isCached) 100 else
                        ((bytes * 100L) / model.downloadBytes.coerceAtLeast(1L)).toInt().coerceIn(0, 99)
                    engineDownloadProgressView?.let { view ->
                        view.progress = progress
                        view.isIndeterminate = false
                    }
                    val tokenizerCached = withContext(Dispatchers.IO) {
                        localEngine.isTokenizerCached(model)
                    }
                    engineDownloadStatusView?.text = when {
                        isCached -> "Pesos e tokenizer baixados • carregando na RAM..."
                        bytes >= (model.downloadBytes * 0.90).toLong() && !tokenizerCached ->
                            "Pesos baixados • buscando tokenizer e arquivos auxiliares..."
                        bytes > 0L -> "Baixando pesos: ${formatBytes(bytes)} / ${model.displaySize} • $progress%"
                        else -> "Conectando ao Hugging Face e iniciando download..."
                    }
                    delay(900)
                }
            }

            try {
                withContext(Dispatchers.IO) { localEngine.prepare(model.id) }
                Toast.makeText(this@MainActivity, "${model.name} carregado e pronto para conversar.", Toast.LENGTH_LONG).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Toast.makeText(this@MainActivity, "Falha ao baixar/carregar ${model.name}: ${error.message ?: "erro desconhecido"}", Toast.LENGTH_LONG).show()
            } finally {
                progressMonitor.cancel()
                engineLoading = false
                engineLoadingModelId = null
                if (!isFinishing && !isDestroyed) renderScreen()
            }
        }
    }

    private fun stopLocalEngine() {
        if (engineLoading || aiRequestRunning) {
            Toast.makeText(this, "Aguarde a operação atual terminar.", Toast.LENGTH_SHORT).show()
            return
        }
        engineLoading = true
        renderScreen()
        activityScope.launch {
            try {
                withContext(Dispatchers.IO) { localEngine.unload() }
                Toast.makeText(this@MainActivity, "Motor descarregado da memória.", Toast.LENGTH_SHORT).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Toast.makeText(this@MainActivity, "Não foi possível descarregar: ${error.message ?: "erro"}", Toast.LENGTH_LONG).show()
            } finally {
                engineLoading = false
                if (!isFinishing && !isDestroyed) renderScreen()
            }
        }
    }

    private fun buildLocalModelCard(model: LocalModel): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(15), dp(15), dp(15))
            background = rounded(surface, 18f, border)
        }
        card.addView(label(model.name, 16f, textPrimary, true), matchWidth())
        card.addView(label(model.description, 12f, textSecondary).apply {
            setPadding(0, dp(7), 0, dp(5))
        }, matchWidth())
        card.addView(label("${model.displaySize}  •  GGUF Q4_K_M", 11f, Color.rgb(190, 181, 255)),
            matchWidth())
        card.addView(label(model.recommendedFor, 10f, textSecondary).apply {
            setPadding(0, dp(5), 0, dp(8))
        }, matchWidth())

        val status = modelStatus(model)
        card.addView(label(status.first, 11f, if (status.second == DownloadManager.STATUS_SUCCESSFUL || isModelInstalled(model)) success else textSecondary),
            matchWidth())

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, 0)
        }
        if (isModelInstalled(model)) {
            actions.addView(modelAction(
                "Não usado pelo motor",
                false
            ) { selectLocalModel(model) }, LinearLayout.LayoutParams(0, dp(42), 1f))
            actions.addView(modelAction("Remover", false) {
                confirmRemoveModel(model)
            }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(8) })
        } else if (status.second == DownloadManager.STATUS_RUNNING ||
            status.second == DownloadManager.STATUS_PENDING ||
            status.second == DownloadManager.STATUS_PAUSED) {
            actions.addView(modelAction("Cancelar download", false) {
                cancelModelDownload(model)
            }, LinearLayout.LayoutParams(0, dp(42), 1f))
        } else {
            actions.addView(modelAction("Baixar modelo", true) {
                startModelDownload(model)
            }, LinearLayout.LayoutParams(0, dp(42), 1f))
        }
        card.addView(actions, matchWidth())
        return card.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
    }

    private fun modelAction(title: String, primary: Boolean, action: () -> Unit): TextView =
        TextView(this).apply {
            text = title
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(if (primary) Color.WHITE else textPrimary)
            background = rounded(if (primary) accent else surfaceSoft, 13f, if (primary) null else border)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    private fun modelDirectory(): File {
        // DownloadManager's setDestinationInExternalFilesDir writes to this same
        // app-specific external directory. Do not silently fall back to filesDir,
        // or the UI would inspect a different location from the download target.
        val directory = getExternalFilesDir("models")
            ?: throw IllegalStateException("O armazenamento externo privado do aplicativo não está disponível.")
        if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
            throw IllegalStateException("Não foi possível criar a pasta de modelos.")
        }
        if (!directory.isDirectory || !directory.canWrite()) {
            throw IllegalStateException("A pasta privada de modelos não permite gravação.")
        }
        return directory
    }

    private fun modelFile(model: LocalModel): File = File(modelDirectory(), model.fileName)

    private fun isModelInstalled(model: LocalModel): Boolean {
        val file = try { modelFile(model) } catch (_: Exception) { return false }
        return file.isFile && file.length() >= model.minimumBytes
    }

    private fun downloadId(model: LocalModel): Long =
        modelPreferences.getLong("download_${model.id}", -1L)

    private fun queryDownload(model: LocalModel): Pair<String, Int> {
        val id = downloadId(model)
        if (id < 0L) return Pair("Não instalado", -1)
        var cursor: Cursor? = null
        try {
            cursor = downloadManager.query(DownloadManager.Query().setFilterById(id))
            if (cursor == null || !cursor.moveToFirst()) return Pair("Download não encontrado", -1)
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val percent = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
            val text = when (status) {
                DownloadManager.STATUS_PENDING -> "Na fila para baixar"
                DownloadManager.STATUS_RUNNING -> "Baixando • $percent%"
                DownloadManager.STATUS_PAUSED -> "Download pausado • $percent%"
                DownloadManager.STATUS_SUCCESSFUL -> "Download concluído"
                DownloadManager.STATUS_FAILED -> "Falha no download"
                else -> "Verificando download"
            }
            return Pair(text, status)
        } catch (_: Exception) {
            return Pair("Não foi possível consultar o download", -1)
        } finally {
            cursor?.close()
        }
    }

    private fun modelStatus(model: LocalModel): Pair<String, Int> {
        if (isModelInstalled(model)) return Pair("Instalado no aparelho", DownloadManager.STATUS_SUCCESSFUL)
        val state = queryDownload(model)
        if (state.second == DownloadManager.STATUS_SUCCESSFUL) {
            modelPreferences.edit().remove("download_${model.id}").apply()
            return Pair("Arquivo incompleto; baixe novamente", DownloadManager.STATUS_FAILED)
        }
        return state
    }

    private fun startModelDownload(model: LocalModel) {
        if (!settingsPreferences.getBoolean(KEY_INTERNET_ENABLED, true)) {
            Toast.makeText(this, "Ative a Internet em Configurações para baixar modelos.", Toast.LENGTH_LONG).show()
            return
        }
        if (isModelInstalled(model)) {
            Toast.makeText(this, "Este modelo já está instalado.", Toast.LENGTH_SHORT).show()
            renderScreen()
            return
        }
        val current = queryDownload(model)
        if (current.second == DownloadManager.STATUS_RUNNING ||
            current.second == DownloadManager.STATUS_PENDING ||
            current.second == DownloadManager.STATUS_PAUSED) {
            Toast.makeText(this, "Este modelo já está sendo baixado.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val directory = modelDirectory()
            val destination = File(directory, model.fileName)
            if (destination.exists() && !destination.delete()) {
                throw IllegalStateException("Não foi possível limpar o download incompleto anterior.")
            }
            val available = StatFs(directory.absolutePath).availableBytes
            if (available < model.minimumBytes + 40_000_000L) {
                Toast.makeText(this, "Espaço insuficiente. Libere armazenamento antes de baixar.", Toast.LENGTH_LONG).show()
                return
            }
            val request = DownloadManager.Request(Uri.parse(model.downloadUrl))
                .setTitle("Baixando ${model.name}")
                .setDescription("${model.displaySize} • Mikael AI")
                .setMimeType("application/octet-stream")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(this, "models", model.fileName)
            val id = downloadManager.enqueue(request)
            modelPreferences.edit().putLong("download_${model.id}", id).apply()
            Toast.makeText(this, "Download iniciado. Você pode acompanhar pela notificação.", Toast.LENGTH_LONG).show()
            renderScreen()
        } catch (error: Exception) {
            Toast.makeText(this, "Não foi possível iniciar: ${error.message ?: "erro desconhecido"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun cancelModelDownload(model: LocalModel) {
        val id = downloadId(model)
        if (id >= 0L) downloadManager.remove(id)
        modelPreferences.edit().remove("download_${model.id}").apply()
        Toast.makeText(this, "Download cancelado.", Toast.LENGTH_SHORT).show()
        renderScreen()
    }

    private fun selectLocalModel(model: LocalModel) {
        if (!isModelInstalled(model)) {
            Toast.makeText(this, "Baixe o arquivo antes de selecioná-lo.", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(
            this,
            "Este arquivo está guardado, mas ainda não pode ser carregado pelo motor Onde. O chat continua usando Qwen 3 0.6B.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun confirmRemoveModel(model: LocalModel) {
        AlertDialog.Builder(this)
            .setTitle("Remover modelo?")
            .setMessage("O arquivo ${model.name} será removido do armazenamento deste aplicativo.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Remover") { _, _ -> removeLocalModel(model) }
            .show()
    }

    private fun removeLocalModel(model: LocalModel) {
        val id = downloadId(model)
        if (id >= 0L) downloadManager.remove(id)
        val deleted = try { !modelFile(model).exists() || modelFile(model).delete() } catch (_: Exception) { false }
        if (!deleted) {
            Toast.makeText(this, "Não foi possível remover o arquivo.", Toast.LENGTH_LONG).show()
            return
        }
        modelPreferences.edit().remove("download_${model.id}").apply()
        Toast.makeText(this, "Modelo removido.", Toast.LENGTH_SHORT).show()
        renderScreen()
    }

    private fun buildSettingsScreen(): ScrollView {
        val content = pageRoot()
        content.addView(pageHeader("Configurações", "Contas, conexão com a Internet e segurança."), matchWidth())

        content.addView(label("GITHUB", 11f, Color.rgb(190, 181, 255), true).apply {
            setPadding(dp(2), dp(5), 0, dp(9))
        }, matchWidth())
        content.addView(infoCard(
            "⌘",
            "Token de acesso pessoal",
            if (githubTokenStore.hasToken()) "Token salvo com criptografia" else "GitHub ainda não conectado",
            "Cole seu Personal Access Token (PAT). Ele será criptografado com uma chave do Android Keystore. Use Metadata: read; Contents: read para leitura e Contents: read and write para commits; Issues: write para criar issues; Actions: read para consultar execuções. Alterar .github/workflows também exige Workflows: write."
        ), matchWidth())

        val tokenInput = EditText(this).apply {
            hint = "ghp_... ou github_pat_..."
            setHintTextColor(textSecondary)
            setTextColor(textPrimary)
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(surfaceRaised, 13f, border)
        }
        content.addView(tokenInput, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { bottomMargin = dp(8) })

        val saveToken = settingsAction("Salvar token com segurança", true) {
            val token = tokenInput.text.toString().trim()
            if (token.isBlank()) {
                Toast.makeText(this, "Cole o token antes de salvar.", Toast.LENGTH_SHORT).show()
            } else {
                try {
                    githubTokenStore.save(token)
                    tokenInput.text?.clear()
                    Toast.makeText(this, "Token criptografado e salvo neste aparelho.", Toast.LENGTH_LONG).show()
                    renderScreen()
                } catch (_: Exception) {
                    Toast.makeText(this, "Não foi possível proteger o token neste aparelho.", Toast.LENGTH_LONG).show()
                }
            }
        }
        content.addView(saveToken, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { bottomMargin = dp(8) })

        lateinit var testToken: TextView
        testToken = settingsAction("Testar conexão com GitHub", false) {
            if (!settingsPreferences.getBoolean(KEY_INTERNET_ENABLED, true)) {
                Toast.makeText(this, "Ative o acesso à Internet nas configurações primeiro.", Toast.LENGTH_SHORT).show()
                return@settingsAction
            }
            val token = try { githubTokenStore.read() } catch (_: Exception) { null }
            if (token.isNullOrBlank()) {
                Toast.makeText(this, "Salve um token primeiro.", Toast.LENGTH_SHORT).show()
            } else {
                testToken.isEnabled = false
                testToken.text = "Testando conexão..."
                activityScope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            val account = GitHubApiClient.validateToken(token)
                            "Conectado como @${account.login}"
                        }
                        if (!isFinishing && !isDestroyed) {
                            Toast.makeText(this@MainActivity, result, Toast.LENGTH_LONG).show()
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (!isFinishing && !isDestroyed) {
                            Toast.makeText(
                                this@MainActivity,
                                error.message ?: "Falha ao conectar ao GitHub.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    } finally {
                        if (!isFinishing && !isDestroyed) {
                            testToken.isEnabled = true
                            testToken.text = "Testar conexão com GitHub"
                        }
                    }
                }
            }
        }
        content.addView(testToken, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { bottomMargin = dp(8) })

        if (githubTokenStore.hasToken()) {
            content.addView(settingsAction("Remover token salvo", false) {
                AlertDialog.Builder(this)
                    .setTitle("Remover token do aparelho?")
                    .setMessage("O token criptografado será apagado. Isso não revoga o token no GitHub.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Remover") { _, _ ->
                        githubTokenStore.clear()
                        Toast.makeText(this, "Token removido deste aplicativo.", Toast.LENGTH_SHORT).show()
                        renderScreen()
                    }
                    .show()
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
            ).apply { bottomMargin = dp(15) })
        }

        content.addView(label("PESQUISA NA WEB", 11f, Color.rgb(190, 181, 255), true).apply {
            setPadding(dp(2), dp(12), 0, dp(9))
        }, matchWidth())
        content.addView(infoCard(
            "⌕",
            "Chave da Exa Search",
            if (exaApiKeyStore.hasKey()) "Chave salva com criptografia" else "Pesquisa web ainda não configurada",
            "A pesquisa usa a API da Exa para encontrar páginas e trechos relevantes. Crie uma chave no painel da Exa e cole abaixo. O serviço pode consumir créditos ou ter custos após os créditos gratuitos."
        ), matchWidth())
        val exaInput = EditText(this).apply {
            hint = "Cole sua chave da Exa"
            setHintTextColor(textSecondary)
            setTextColor(textPrimary)
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(surfaceRaised, 13f, border)
        }
        content.addView(exaInput, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { bottomMargin = dp(8) })
        content.addView(settingsAction("Salvar chave da Exa com segurança", true) {
            val key = exaInput.text.toString().trim()
            if (key.isBlank()) {
                Toast.makeText(this, "Cole a chave da Exa antes de salvar.", Toast.LENGTH_SHORT).show()
            } else {
                try {
                    exaApiKeyStore.save(key)
                    exaInput.text?.clear()
                    Toast.makeText(this, "Chave da Exa criptografada e salva neste aparelho.", Toast.LENGTH_LONG).show()
                    renderScreen()
                } catch (_: Exception) {
                    Toast.makeText(this, "Não foi possível proteger a chave da Exa neste aparelho.", Toast.LENGTH_LONG).show()
                }
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { bottomMargin = dp(8) })
        if (exaApiKeyStore.hasKey()) {
            content.addView(settingsAction("Remover chave da Exa", false) {
                AlertDialog.Builder(this)
                    .setTitle("Remover chave da Exa?")
                    .setMessage("A chave criptografada será apagada deste aparelho.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Remover") { _, _ ->
                        exaApiKeyStore.clear()
                        Toast.makeText(this, "Chave da Exa removida.", Toast.LENGTH_SHORT).show()
                        renderScreen()
                    }
                    .show()
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
            ).apply { bottomMargin = dp(8) })
        }
        content.addView(settingsAction("Abrir painel de chaves da Exa", false) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://dashboard.exa.ai/api-keys")))
            } catch (_: Exception) {
                Toast.makeText(this, "Não foi possível abrir o painel da Exa.", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
        ).apply { bottomMargin = dp(14) })

        content.addView(label("INTERNET E PESQUISA", 11f, Color.rgb(190, 181, 255), true).apply {
            setPadding(dp(2), dp(12), 0, dp(9))
        }, matchWidth())
        val internetEnabled = settingsPreferences.getBoolean(KEY_INTERNET_ENABLED, true)
        val internetCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(15), dp(15), dp(15))
            background = rounded(surface, 18f, border)
        }
        internetCard.addView(label("Permitir acesso à Internet", 15f, textPrimary, true), matchWidth())
        internetCard.addView(label(
            "Quando ativado, os recursos de IA poderão usar a conexão Wi-Fi ou dados móveis deste celular para consultar serviços e pesquisar na web. O consumo de dados da operadora pode ocorrer.",
            12f, textSecondary
        ).apply { setPadding(0, dp(7), 0, dp(10)) }, matchWidth())
        val internetToggle = settingsAction(
            if (internetEnabled) "●  Internet permitida" else "○  Internet bloqueada",
            internetEnabled
        ) {
            val next = !settingsPreferences.getBoolean(KEY_INTERNET_ENABLED, true)
            settingsPreferences.edit().putBoolean(KEY_INTERNET_ENABLED, next).apply()
            renderScreen()
        }
        internetCard.addView(internetToggle, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
        ))
        content.addView(internetCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(13) })

        content.addView(infoCard(
            "ⓘ",
            "Estado da integração",
            "Motor local e ferramentas integradas",
            "O chat usa Onde Inference localmente. Com Internet ativada e chaves configuradas, o agente pode pesquisar na web, ler repositórios/arquivos/código, consultar Actions, criar branches e PRs, publicar issues/comentários, mesclar PRs e enviar commits com vários arquivos. Toda mutação exige confirmação."
        ), matchWidth())

        val modelsCard = infoCard(
            "▣", "Modelos locais", "Gerenciar modelos GGUF",
            "Instale e remova modelos compactos para uso offline."
        )
        modelsCard.isClickable = true
        modelsCard.setOnClickListener { selectedTab = 1; renderScreen() }
        content.addView(modelsCard, matchWidth())

        return ScrollView(this).apply {
            setBackgroundColor(backgroundColor)
            isFillViewport = true
            addView(content, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun settingsAction(title: String, primary: Boolean, action: () -> Unit): TextView =
        TextView(this).apply {
            text = title
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(if (primary) Color.WHITE else textPrimary)
            background = rounded(if (primary) accent else surfaceRaised, 13f, if (primary) null else border)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    private fun buildGitHubScreen(): ScrollView {
        val content = pageRoot()
        content.addView(pageHeader("GitHub e ferramentas", "Dê tarefas ao agente pela conversa. Escritas sempre pedem confirmação."), matchWidth())
        content.addView(infoCard(
            "⌘",
            "Conexão GitHub",
            if (githubTokenStore.hasToken()) "Token salvo e criptografado" else "GitHub ainda não conectado",
            "O agente pode pesquisar na web e no código do GitHub, listar repositórios, branches, arquivos, issues e pull requests, ler código e consultar execuções e jobs do Actions. Também pode criar ou atualizar arquivos e abrir issues após sua aprovação."
        ), matchWidth())
        content.addView(infoCard(
            "⌕",
            "Pesquisa na Internet",
            if (exaApiKeyStore.hasKey()) "Chave Exa salva" else "Chave Exa necessária",
            "A pesquisa usa a API da Exa e pode consumir créditos. Configure a chave e mantenha o acesso à Internet ativado."
        ), matchWidth())
        content.addView(label("FERRAMENTAS DISPONÍVEIS", 11f, Color.rgb(190, 181, 255), true).apply {
            setPadding(dp(2), dp(8), 0, dp(9))
        }, matchWidth())
        content.addView(infoCard("⌕", "Pesquisa web", "search_web", "Busca páginas, trechos relevantes e URLs para a IA resumir com fontes."), matchWidth())
        content.addView(infoCard("▤", "Arquivos e repositórios", "GitHub leitura", "Pesquisa código, lista repositórios, branches, diretórios, issues e pull requests; lê arquivos e consulta execuções e jobs do Actions."), matchWidth())
        content.addView(infoCard("✎", "Programação no GitHub", "GitHub escrita com aprovação", "A IA pode pesquisar arquivos e propor novos arquivos ou atualizações. O aplicativo mostra o destino e uma prévia; cada commit ou issue só acontece depois que você confirmar."), matchWidth())
        content.addView(settingsAction("Configurar tokens e Internet", true) {
            selectedTab = 4
            renderScreen()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply { bottomMargin = dp(8) })
        content.addView(settingsAction("Abrir conversa com o agente", false) {
            selectedTab = 0
            renderScreen()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)))
        return ScrollView(this).apply {
            setBackgroundColor(backgroundColor)
            isFillViewport = true
            addView(content, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }
    private fun buildPlaceholderScreen(
        title: String,
        subtitle: String,
        cardTitle: String,
        description: String,
        icon: String
    ): LinearLayout {
        val root = pageRoot()
        root.addView(pageHeader(title, subtitle), matchWidth())
        root.addView(infoCard(icon, cardTitle, "Em desenvolvimento", description), matchWidth())
        return root
    }

    private fun pageRoot() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(backgroundColor)
        setPadding(dp(18), dp(22), dp(18), dp(12))
    }

    private fun pageHeader(title: String, subtitle: String): LinearLayout {
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(18))
        }
        block.addView(label(title, 26f, textPrimary, true), matchWidth())
        block.addView(label(subtitle, 13f, textSecondary).apply {
            setPadding(0, dp(6), 0, 0)
        }, matchWidth())
        return block
    }

    private fun infoCard(icon: String, title: String, subtitle: String, description: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(surface, 19f, border)
        }
        val iconLabel = TextView(this).apply {
            text = icon
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(206, 199, 255))
            background = rounded(accentSoft, 14f)
        }
        card.addView(iconLabel, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            bottomMargin = dp(14)
        })
        card.addView(label(title, 16f, textPrimary, true), matchWidth())
        card.addView(label(subtitle, 12f, Color.rgb(190, 181, 255)).apply {
            setPadding(0, dp(7), 0, 0)
        }, matchWidth())
        card.addView(label(description, 12f, textSecondary).apply {
            setPadding(0, dp(9), 0, 0)
        }, matchWidth())
        return card.apply {
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.bottomMargin = dp(12)
            layoutParams = params
        }
    }

    private fun actionButton(
        symbol: String,
        description: String,
        prominent: Boolean = false,
        action: () -> Unit
    ): TextView = TextView(this).apply {
        text = symbol
        textSize = if (prominent) 22f else 20f
        gravity = Gravity.CENTER
        setTextColor(if (prominent) Color.WHITE else textSecondary)
        contentDescription = description
        isClickable = true
        isFocusable = true
        background = rounded(if (prominent) accent else surfaceRaised, 15f)
        setOnClickListener { action() }
    }

    private fun label(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(
        color: Int,
        radiusDp: Float,
        strokeColor: Int? = null
    ): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp.toInt()).toFloat()
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }

    private fun openAttachmentPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivityForResult(intent, REQUEST_ATTACHMENT)
        } catch (_: Exception) {
            Toast.makeText(this, "Não foi possível abrir o seletor de arquivos.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        var name = "Arquivo selecionado"
        var cursor: Cursor? = null
        try {
            cursor = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) name = cursor.getString(index) ?: name
            }
        } catch (_: Exception) {
            // Keep a safe generic filename when the provider does not expose metadata.
        } finally {
            cursor?.close()
        }
        return name
    }

    private fun createConversation(save: Boolean): ChatConversation {
        val conversation = ChatConversation(
            id = UUID.randomUUID().toString(),
            title = "Nova conversa",
            updatedAt = System.currentTimeMillis()
        )
        conversations.add(conversation)
        currentConversationId = conversation.id
        if (save) saveConversations()
        return conversation
    }

    private fun currentConversation(): ChatConversation =
        findConversation(currentConversationId) ?: createConversation(save = false)

    private fun findConversation(id: String): ChatConversation? =
        conversations.firstOrNull { it.id == id }

    private fun loadConversations() {
        conversations.clear()
        val raw = preferences.getString(KEY_CONVERSATIONS, null) ?: return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val conversation = ChatConversation(
                    id = item.optString("id", UUID.randomUUID().toString()),
                    title = item.optString("title", "Nova conversa"),
                    updatedAt = item.optLong("updatedAt", 0L)
                )
                val messages = item.optJSONArray("messages") ?: JSONArray()
                for (j in 0 until messages.length()) {
                    val message = messages.optJSONObject(j) ?: continue
                    conversation.messages.add(ChatMessage(
                        role = message.optString("role", ROLE_ASSISTANT),
                        text = message.optString("text", ""),
                        attachmentName = message.optString("attachmentName").takeIf { it.isNotBlank() && it != "null" }
                    ))
                }
                val lastMessage = conversation.messages.lastOrNull()
                if (lastMessage?.role == ROLE_ASSISTANT) {
                    ConversationState.interruptedMessage(lastMessage.text)?.let { recoveryText ->
                        lastMessage.text = recoveryText
                    }
                }
                conversations.add(conversation)
            }
        } catch (_: Exception) {
            conversations.clear()
        }
    }

    private fun saveConversations() {
        try {
            val array = JSONArray()
            conversations.sortedByDescending { it.updatedAt }
                .take(MAX_CONVERSATIONS)
                .asReversed()
                .forEach { conversation ->
                val item = JSONObject()
                    .put("id", conversation.id)
                    .put("title", conversation.title)
                    .put("updatedAt", conversation.updatedAt)
                val messages = JSONArray()
                conversation.messages.forEach { message ->
                    messages.put(JSONObject()
                        .put("role", message.role)
                        .put("text", message.text)
                        .put("attachmentName", message.attachmentName ?: JSONObject.NULL))
                }
                item.put("messages", messages)
                array.put(item)
            }
            preferences.edit()
                .putString(KEY_CONVERSATIONS, array.toString())
                .putString(KEY_CURRENT_CONVERSATION, currentConversationId)
                .apply()
        } catch (_: Exception) {
            Toast.makeText(this, "Não foi possível salvar o histórico local.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun matchWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private companion object {
        const val STATE_SELECTED_TAB = "state_selected_tab"
        const val STATE_CONVERSATION_ID = "state_conversation_id"
        const val KEY_CONVERSATIONS = "conversations_json"
        const val KEY_CURRENT_CONVERSATION = "current_conversation"
        const val KEY_SELECTED_MODEL_LABEL = "selected_local_model_label"
        const val KEY_INTERNET_ENABLED = "internet_access_enabled"
        const val KEY_ENGINE_MODEL_ID = "selected_engine_model_id"
        const val REQUEST_ATTACHMENT = 4102
        const val MAX_CONVERSATIONS = 30
        const val MAX_AGENT_TOOL_CALLS = 4
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"
    }
}

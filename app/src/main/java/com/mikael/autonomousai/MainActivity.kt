package com.mikael.autonomousai

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.database.Cursor
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.animation.AlphaAnimation
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private data class ChatMessage(
    val role: String,
    val text: String,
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
    private val tabLabels = listOf("Conversar", "Tarefas", "GitHub", "Ajustes")
    private val tabIcons = listOf("✧", "◷", "⌘", "⚙")
    private val conversations = mutableListOf<ChatConversation>()
    private var selectedTab = 0
    private var currentConversationId = ""
    private var selectedAttachmentName: String? = null
    private var selectedAttachmentUri: Uri? = null
    private var modelLabel = "Automático"
    private val preferences by lazy { getSharedPreferences("mikael_chat_store", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTab = TabSelection.normalize(
            savedInstanceState?.getInt(STATE_SELECTED_TAB) ?: 0,
            tabLabels.size
        )
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        window.decorView.systemUiVisibility = 0
        loadConversations()
        currentConversationId = savedInstanceState?.getString(STATE_CONVERSATION_ID)
            ?: preferences.getString(KEY_CURRENT_CONVERSATION, null).orEmpty()
        if (findConversation(currentConversationId) == null) {
            currentConversationId = createConversation(save = false).id
        }
        buildRoot()
        renderScreen()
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
            1 -> buildPlaceholderScreen(
                "Tarefas",
                "Acompanhe o que o agente estiver executando.",
                "Sua central de tarefas",
                "Quando a execução autônoma for implementada, as tarefas, etapas e resultados aparecerão aqui.",
                "◷"
            )
            2 -> buildPlaceholderScreen(
                "GitHub",
                "Seus repositórios em um só lugar.",
                "Conecte seu GitHub",
                "A integração com repositórios ainda não está ativa. Nenhum acesso será feito até você configurar a conexão.",
                "⌘"
            )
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
        val status = label("  •  Ainda sem provedor conectado", 10f, textSecondary)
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
            row.addView(label("Interface local • resposta automática desativada", 10f, textSecondary)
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
            "O envio para modelos de IA será ativado ao conectar um provedor.",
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

        val conversation = currentConversation()
        conversation.messages.add(ChatMessage(ROLE_USER, content, attachment))
        if (conversation.title == "Nova conversa") {
            conversation.title = content.take(38).ifBlank { attachment ?: "Arquivo" }
        }
        conversation.updatedAt = System.currentTimeMillis()
        conversation.messages.add(ChatMessage(
            ROLE_ASSISTANT,
            "Sua mensagem ficou salva nesta conversa. Para receber uma resposta real, conecte um provedor de IA em Ajustes. A integração com modelos ainda não está ativa."
        ))
        selectedAttachmentName = null
        selectedAttachmentUri = null
        saveConversations()
        renderScreen()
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
            .setItems(arrayOf("Automático (padrão)", "Configurar provedor")) { _, which ->
                if (which == 0) {
                    modelLabel = "Automático"
                    renderScreen()
                } else {
                    selectedTab = 3
                    renderScreen()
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

    private fun buildSettingsScreen(): LinearLayout {
        val root = pageRoot()
        root.addView(pageHeader("Ajustes", "Configure como o Mikael AI deverá funcionar."),
            matchWidth())
        root.addView(infoCard(
            "✦",
            "Provedores de IA",
            "Nenhum provedor conectado",
            "A conexão com APIs ainda não foi implementada. Quando estiver disponível, você poderá inserir sua própria chave."
        ), matchWidth())
        root.addView(infoCard(
            "▣",
            "Modelos locais",
            "Execução no dispositivo",
            "A interface está preparada para receber futuramente as opções de modelos locais."
        ), matchWidth())
        root.addView(infoCard(
            "⌘",
            "Conta e GitHub",
            "Conexões não configuradas",
            "Nenhum token ou conta externa está conectado neste momento."
        ), matchWidth())
        return root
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
        const val REQUEST_ATTACHMENT = 4102
        const val MAX_CONVERSATIONS = 30
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"
    }
}

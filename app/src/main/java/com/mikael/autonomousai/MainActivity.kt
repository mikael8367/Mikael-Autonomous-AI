package com.mikael.autonomousai

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.animation.AlphaAnimation
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private val backgroundColor = Color.rgb(16, 17, 26)
    private val panelColor = Color.rgb(27, 29, 43)
    private val accentColor = Color.rgb(124, 108, 255)
    private val mutedColor = Color.rgb(160, 164, 184)
    private lateinit var content: LinearLayout
    private lateinit var tabButtons: List<TextView>
    private val tabs = listOf("Início", "Tarefas", "GitHub", "Configurações")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        buildInterface()
        showTab(0)
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
            setPadding(dp(20), dp(18), dp(20), dp(10))
        }
        root.addView(TextView(this).apply {
            text = "MIKAEL  /  AUTONOMOUS AI"
            textSize = 13f
            setTextColor(accentColor)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        }, matchWrap())

        root.addView(TextView(this).apply {
            text = "Seu agente,\nsuas tarefas."
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(22), 0, dp(18))
        }, matchWrap())

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setBackgroundColor(panelColor)
        }
        root.addView(content, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
        }
        tabButtons = tabs.mapIndexed { index, label ->
            TextView(this).apply {
                text = label
                textSize = 10f
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(12), dp(3), dp(12))
                setOnClickListener { showTab(index) }
                navigation.addView(this, LinearLayout.LayoutParams(0, dp(52), 1f))
            }
        }
        root.addView(navigation, matchWrap())
        setContentView(root)
    }

    private fun showTab(index: Int) {
        tabButtons.forEachIndexed { i, button ->
            button.setTextColor(if (i == index) accentColor else mutedColor)
            button.typeface = if (i == index) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        content.removeAllViews()
        content.addView(TextView(this).apply {
            text = tabs[index]
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }, matchWrap())

        val description = when (index) {
            0 -> "Base do aplicativo criada. O painel do agente será desenvolvido aqui."
            1 -> "As tarefas autônomas e o acompanhamento de execução serão adicionados nesta área."
            2 -> "A conexão segura com o GitHub e a seleção de repositórios serão implementadas aqui."
            else -> "Preferências, modelos locais e provedores de IA ficarão aqui."
        }
        content.addView(TextView(this).apply {
            text = description
            textSize = 14f
            setTextColor(mutedColor)
            setPadding(0, dp(12), 0, 0)
        }, matchWrap())
        content.startAnimation(AlphaAnimation(0f, 1f).apply { duration = 180 })
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
}

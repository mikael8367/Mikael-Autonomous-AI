package com.mikael.autonomousai

internal object TabSelection {
    fun normalize(index: Int, tabCount: Int): Int {
        require(tabCount > 0) { "tabCount precisa ser maior que zero" }
        return index.coerceIn(0, tabCount - 1)
    }
}

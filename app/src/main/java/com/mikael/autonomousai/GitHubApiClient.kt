package com.mikael.autonomousai

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal data class GitHubAccount(
    val login: String,
    val name: String?,
    val scopes: String?
)

internal object GitHubApiClient {
    /**
     * Small authenticated GitHub REST API probe. Call from a worker thread.
     * Token is never included in logs or exception messages.
     */
    fun validateToken(token: String): GitHubAccount {
        val connection = (URL("https://api.github.com/user").openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("User-Agent", "Mikael-Autonomous-AI")
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.setRequestProperty("Authorization", "Bearer $token")
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IllegalStateException(
                    when (status) {
                        401 -> "Token inválido ou expirado."
                        403 -> "Acesso bloqueado ou limite da API atingido."
                        429 -> "Limite de requisições atingido."
                        else -> "GitHub respondeu com HTTP $status."
                    }
                )
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            return GitHubAccount(
                login = json.optString("login", ""),
                name = json.optString("name").takeIf { it.isNotBlank() && it != "null" },
                scopes = connection.getHeaderField("X-OAuth-Scopes")
            )
        } finally {
            connection.disconnect()
        }
    }
}

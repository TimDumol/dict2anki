package com.tim.d2a.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tim.d2a.data.OpenRouterService
import kotlinx.coroutines.CancellationException

internal class AiConnectionState(private val router: OpenRouterService, savedKey: String) {
    var checking by mutableStateOf(savedKey.isNotBlank())
        private set
    var validatedKey by mutableStateOf<String?>(null)

    fun isConnected(key: String, model: String): Boolean =
        key.isNotBlank() && key == validatedKey && model.isNotBlank()

    fun clear() {
        checking = false
        validatedKey = null
    }

    suspend fun checkSavedKey(key: String, currentKey: () -> String, onError: (String) -> Unit) {
        checking = key.isNotBlank()
        try {
            if (key.isNotBlank()) {
                com.tim.d2a.data.OpenRouterNetwork.read { router.validateApiKey(key) }
                if (key == currentKey()) validatedKey = key
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (key == currentKey()) {
                validatedKey = null
                onError(error.message ?: "Could not connect to OpenRouter.")
            }
        } finally {
            checking = false
        }
    }
}

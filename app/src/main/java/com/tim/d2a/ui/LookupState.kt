package com.tim.d2a.ui

import androidx.compose.runtime.mutableStateOf
import com.tim.d2a.data.LookupDirection
import com.tim.d2a.data.LookupResult
import com.tim.d2a.data.MdxDictionary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LookupInput(val query: String, val context: String, val direction: LookupDirection)

internal class LookupState(
    private val dictionary: MdxDictionary,
    private val scope: CoroutineScope,
    source: String,
) {
    val result = mutableStateOf(LookupResult("", emptyList(), "", source))
    private var searchJob: Job? = null
    private var searchSignal: android.os.CancellationSignal? = null

    fun cancel() {
        searchSignal?.cancel()
        searchJob?.cancel()
    }

    fun search(input: LookupInput, currentInput: () -> LookupInput, onError: (String) -> Unit) {
        cancel()
        val signal = android.os.CancellationSignal()
        searchSignal = signal
        searchJob = scope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    dictionary.lookup(input.query, input.context, input.direction, signal)
                }
                if (input == currentInput()) result.value = found
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (input == currentInput()) onError(error.message ?: "Lookup failed. Try again.")
            }
        }
    }
}

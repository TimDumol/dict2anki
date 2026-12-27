package com.tim.d2a.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tim.d2a.data.GenerationStage
import com.tim.d2a.data.SavedGenerationRequest

@Composable
internal fun GenerationRecoveryControls(
    requests: List<SavedGenerationRequest>,
    enabled: Boolean,
    onResumeWaiting: () -> Unit,
    onResume: (SavedGenerationRequest) -> Unit,
    onDiscard: (SavedGenerationRequest) -> Unit,
    onEdit: (SavedGenerationRequest) -> Unit,
) {
    var showRequests by rememberSaveable { mutableStateOf(false) }
    val waiting = requests.count { it.stage == GenerationStage.WAITING }
    val unfinished = requests.size - waiting
    Card(Modifier.padding(horizontal = 20.dp).fillMaxWidth().testTag("saved-generation-queue")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Saved phrases · ${requests.size}", style = MaterialTheme.typography.titleMedium)
            Text(if (unfinished > 0) "$unfinished interrupted or failed. Check drafts before retrying."
                else if (requests.any { it.autoResume }) "Your phrases are saved. Waiting work resumes automatically when connected."
                else "Your waiting phrases are saved and have not been sent to AI.", style = MaterialTheme.typography.bodySmall)
            if (waiting > 0) TextButton(onClick = onResumeWaiting, enabled = enabled,
                modifier = Modifier.testTag("resume-saved-queue")) { Text("Resume $waiting waiting ${if (waiting == 1) "phrase" else "phrases"}") }
            val failed = requests.filter { it.stage == GenerationStage.FAILED }
            if (failed.isNotEmpty()) TextButton(
                onClick = { failed.forEach(onResume) }, enabled = enabled,
                modifier = Modifier.testTag("retry-all-failed"),
            ) { Text("Retry all failed (${failed.size})") }
            TextButton(onClick = { showRequests = true }, enabled = enabled) { Text("Manage saved phrases") }
        }
    }
    if (showRequests) AlertDialog(
        onDismissRequest = { showRequests = false },
        title = { Text("Saved phrases") },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(requests, key = { it.id }) { request ->
                    Column(Modifier.fillMaxWidth().testTag("saved-request:${request.id}")) {
                        Text(request.query, style = MaterialTheme.typography.titleSmall)
                        Text(if (request.imageOnly) "Image · ${request.imageModel}" else "${request.direction.label} · ${request.model}", style = MaterialTheme.typography.bodySmall)
                        Text(when (request.stage) {
                            GenerationStage.WAITING -> if (request.autoResume) "Waiting · resumes automatically" else "Waiting · not sent"
                            GenerationStage.INTERRUPTED -> "Interrupted · result uncertain"
                            GenerationStage.FAILED -> "Could not finish"
                            GenerationStage.TEXT_READY -> "Text draft saved"
                            GenerationStage.ACTIVE -> "In progress"
                            GenerationStage.ADDING -> "Adding to Anki"
                        }, style = MaterialTheme.typography.bodyMedium)
                        if (request.error.isNotBlank()) Text(request.error, style = MaterialTheme.typography.bodySmall)
                        if (request.stage != GenerationStage.WAITING) Text(
                            "Retry starts a new AI request and may incur another charge.", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { showRequests = false; onResume(request) }, enabled = enabled) {
                            Text(if (request.stage == GenerationStage.WAITING) "Resume" else "Retry")
                        }
                        Row {
                            TextButton(onClick = { showRequests = false; onEdit(request) }, enabled = enabled) { Text("Edit") }
                            TextButton(onClick = { onDiscard(request) }, enabled = enabled) { Text("Discard") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showRequests = false }) { Text("Done") } },
    )
}

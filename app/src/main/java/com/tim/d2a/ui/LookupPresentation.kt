package com.tim.d2a.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

@Composable
internal fun LookupPanel(
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if (prominent) colors.surfaceContainerHigh else colors.surface),
        border = BorderStroke(1.dp, if (prominent) colors.primary.copy(alpha = .65f) else colors.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun LookupSectionLabel(text: String, icon: ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun WordStatusBadge(text: String, added: Boolean = false, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = when { error -> colors.errorContainer; added -> colors.secondaryContainer; else -> colors.primaryContainer },
        contentColor = when { error -> colors.onErrorContainer; added -> colors.onSecondaryContainer; else -> colors.onPrimaryContainer },
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (added) Icon(Icons.Default.Check, null, Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun WordQueueCard(word: String, status: String, selected: Boolean, added: Boolean = false,
    error: Boolean = false, detail: String? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag("word-item:$word:$status"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) colors.primaryContainer else colors.surface),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(word, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (selected) Text("Selected", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                else Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                WordStatusBadge(status, added, error)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun ReadingContext(context: String, translation: String) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerLow, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("In your context", style = MaterialTheme.typography.labelMedium, color = colors.primary)
            Text(buildAnnotatedString {
                var cursor = 0
                val target = Regex("\\[\\[(.*?)]]")
                target.findAll(context).forEach { match ->
                    append(context.substring(cursor, match.range.first))
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = colors.primary)) { append(match.groupValues[1]) }
                    cursor = match.range.last + 1
                }
                append(context.substring(cursor))
            }, style = MaterialTheme.typography.bodyLarge)
            if (translation.isNotBlank()) {
                HorizontalDivider(color = colors.outlineVariant)
                Text(translation, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

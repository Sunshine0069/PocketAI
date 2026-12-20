package com.example.pocketai.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.R
import com.example.pocketai.model.MemoryField
import com.example.pocketai.model.PersonalMemory
import com.example.pocketai.ui.theme.PocketaiTheme
import com.example.pocketai.viewmodel.MemoryAction
import com.example.pocketai.viewmodel.MemoryState
import com.example.pocketai.viewmodel.MemoryViewModel

@Composable
internal fun MemoryOptionsRoute(viewModel: MemoryViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MemoryOptions(state, onAction = viewModel::handle)
}

private fun MemoryField.label() = when (this) {
    MemoryField.NAME -> R.string.memory_name
    MemoryField.NICKNAME -> R.string.memory_nickname
    MemoryField.INTERESTS -> R.string.memory_interests
    MemoryField.PREFERENCES -> R.string.memory_preferences
    MemoryField.TOPIC -> R.string.memory_topic
}

@Composable
internal fun MemoryOptions(
    state: MemoryState,
    initiallyExpanded: Boolean = false,
    onAction: (MemoryAction) -> Unit,
) {
    val memory = state.memory
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    var confirmation by remember { mutableStateOf<MemoryAction?>(null) }
    val colors = MaterialTheme.colorScheme
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (state.failed && state.editing == null) {
        Text(stringResource(R.string.memory_failed), color = colors.error)
        TextButton(onClick = { onAction(MemoryAction.Retry) }) { Text(stringResource(R.string.chat_history_retry)) }
    }
    if (memory == null) return
    MemorySwitch(R.string.memory_enabled, memory.enabled, !state.busy) {
        onAction(MemoryAction.Enable(it))
    }
    Text(
        stringResource(if (memory.enabled) R.string.memory_on_hint else R.string.memory_off_hint),
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
    )
    if (memory.enabled) {
        MemorySwitch(R.string.memory_cloud, memory.allowCloud, !state.busy) {
            if (it) confirmation = MemoryAction.Cloud(true) else onAction(MemoryAction.Cloud(false))
        }
    }
    OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Text(if (expanded) stringResource(R.string.memory_collapse)
            else stringResource(R.string.memory_manage, memory.entries.size))
    }
    if (expanded) {
        for (field in MemoryField.entries) {
            val value = memory.entries[field]
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainer,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !state.busy, role = Role.Button) {
                    onAction(MemoryAction.Edit(field))
                },
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(field.label()), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    Text(value ?: stringResource(R.string.memory_add), style = MaterialTheme.typography.bodyMedium,
                        color = if (value == null) colors.onSurfaceVariant else colors.onSurface)
                }
            }
        }
        if (memory.entries.isNotEmpty()) {
            TextButton(onClick = { confirmation = MemoryAction.Clear }, enabled = !state.busy) {
                Text(stringResource(R.string.memory_clear), color = colors.error)
            }
        }
    }

    val pending = confirmation
    when {
        pending != null -> {
            val cloud = pending is MemoryAction.Cloud
            val title = when {
                cloud -> R.string.memory_cloud_title
                pending == MemoryAction.Clear -> R.string.memory_clear_title
                else -> R.string.memory_delete_title
            }
            AlertDialog(
                onDismissRequest = { confirmation = null },
                title = { Text(stringResource(title)) },
                text = { Text(stringResource(if (cloud) R.string.memory_cloud_note else R.string.memory_delete_note)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmation = null
                        onAction(pending)
                    }) {
                        Text(stringResource(if (cloud) R.string.memory_allow else R.string.chat_history_delete),
                            color = if (cloud) colors.primary else colors.error)
                    }
                },
                dismissButton = { CancelMemory { confirmation = null } },
            )
        }
        state.history != null -> HistoryPicker(state, onAction)
        state.editing != null -> MemoryEditor(state, state.editing, onAction) {
            confirmation = MemoryAction.Delete
        }
    }
}

@Composable
private fun MemorySwitch(label: Int, checked: Boolean, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(
            value = checked, enabled = enabled, role = Role.Switch, onValueChange = onToggle,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun CancelMemory(onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(stringResource(R.string.chat_history_delete_cancel)) }
}

@Composable
private fun MemoryEditor(
    state: MemoryState,
    field: MemoryField,
    onAction: (MemoryAction) -> Unit,
    onDelete: () -> Unit,
) {
    val tooLong = state.draft.length > field.limit
    val close = { onAction(MemoryAction.Close) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(field.label())) },
        text = { MemoryEditorFields(state, field, onAction, onDelete) },
        confirmButton = {
            TextButton(onClick = { onAction(MemoryAction.Save) },
                enabled = !state.busy && state.draft.isNotBlank() && !tooLong) {
                Text(stringResource(R.string.memory_save))
            }
        },
        dismissButton = { CancelMemory(close) },
    )
}

@Composable
private fun MemoryEditorFields(
    state: MemoryState,
    field: MemoryField,
    onAction: (MemoryAction) -> Unit,
    onDelete: () -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        OutlinedTextField(
            value = state.draft, onValueChange = { onAction(MemoryAction.Draft(it)) },
            modifier = Modifier.fillMaxWidth(), enabled = !state.busy,
            singleLine = field == MemoryField.NAME || field == MemoryField.NICKNAME,
            maxLines = 5, isError = state.draft.length > field.limit,
            supportingText = { Text(stringResource(R.string.memory_count, state.draft.length, field.limit)) },
        )
        if (field == MemoryField.TOPIC) {
            TextButton(onClick = { onAction(MemoryAction.History) }, enabled = !state.busy) {
                Text(stringResource(R.string.memory_pick))
            }
            Text(stringResource(R.string.memory_pick_hint), style = MaterialTheme.typography.bodySmall)
        }
        if (state.memory?.entries?.containsKey(field) == true) {
            TextButton(onClick = onDelete, enabled = !state.busy) {
                Text(stringResource(R.string.chat_history_delete), color = MaterialTheme.colorScheme.error)
            }
        }
        if (state.failed) Text(stringResource(R.string.memory_failed), color = MaterialTheme.colorScheme.error)
        if (state.busy) LinearProgressIndicator()
    }
}

@Composable
private fun HistoryPicker(state: MemoryState, onAction: (MemoryAction) -> Unit) {
    val close = { onAction(MemoryAction.Close) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.memory_pick)) },
        text = {
            Column {
                if (state.history.isNullOrEmpty()) Text(stringResource(R.string.memory_empty))
                if (state.failed) Text(stringResource(R.string.memory_failed), color = MaterialTheme.colorScheme.error)
                if (state.busy) LinearProgressIndicator()
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(state.history.orEmpty(), key = { it.id }) { chat ->
                        Text(
                            chat.title,
                            Modifier.fillMaxWidth().clickable(enabled = !state.busy, role = Role.Button) {
                                onAction(MemoryAction.Pick(chat.id))
                            }.padding(vertical = 14.dp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = { CancelMemory(close) },
    )
}

@Preview(name = "小悦的记忆", device = "spec:width=320dp,height=800dp,dpi=160")
@Composable
private fun MemoryPreview() {
    PocketaiTheme {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val memory = PersonalMemory(enabled = true, entries = mapOf(
                    MemoryField.NICKNAME to "小林", MemoryField.INTERESTS to "徒步、摄影",
                    MemoryField.TOPIC to "下次一起规划周末的骑行路线。",
                ))
                MemoryOptions(MemoryState(memory), initiallyExpanded = true) {}
            }
        }
    }
}

@Preview(name = "从历史对话提取话题", device = "spec:width=320dp,height=600dp,dpi=160")
@Composable
private fun MemoryTopicPreview() {
    PocketaiTheme {
        val state = MemoryState(
            memory = PersonalMemory(enabled = true),
            editing = MemoryField.TOPIC,
            draft = "问：周末去哪里骑行？ 答：可以从湖边的绿道开始。",
        )
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.memory_topic), style = MaterialTheme.typography.headlineSmall)
                MemoryEditorFields(state, MemoryField.TOPIC, {}, {})
            }
        }
    }
}

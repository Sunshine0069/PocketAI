package com.example.pocketai.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.data.repository.ScoreFile
import com.example.pocketai.domain.chat.SongRequest
import com.example.pocketai.viewmodel.SongBookViewModel

@Composable
internal fun SongBookOptions(model: SongBookViewModel = viewModel()) {
    var open by remember { mutableStateOf(false) }
    val library by model.library.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val draft by model.draft.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) model.read(it)
    }
    val small = MaterialTheme.typography.bodySmall
    Text("可点唱片段 · " + SongRequest.builtIns.joinToString("、") { it.title }, style = small)
    Text("说“唱小星星”或“清唱小星星”。试唱使用近似旋律，云端音色会发送歌词并可能计费。", style = small)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("轻音乐伴奏", Modifier.weight(1f))
        Switch(library.accompaniment, model::toggle, enabled = !busy)
    }
    TextButton(onClick = { open = !open }) {
        Text(if (open) "收起曲库管理" else "导入和管理曲谱（${library.tracks.size}/20）")
    }
    if (open) {
        library.tracks.forEach { track ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(track.title, Modifier.weight(1f))
                TextButton({ model.delete(track.title) }, enabled = !busy) { Text("删除") }
            }
        }
        Text("三行 UTF-8 文本，分别为歌名、中文歌词、MIDI 音高。每字一个音符，限 10–32 字。60 是中央 C，60:2 表示延长到两拍。保存会替换同名自定义歌曲。", style = small)
        Row {
            TextButton({ picker.launch(arrayOf("text/plain")) }, enabled = !busy) { Text("选择文件") }
            TextButton({ model.draft.value = ScoreFile.example }, enabled = !busy && draft.isBlank()) { Text("填入示例") }
        }
        OutlinedTextField(draft, { model.draft.value = it.take(2048) }, Modifier.fillMaxWidth(),
            label = { Text("歌名、歌词、音符") }, enabled = !busy, minLines = 3, maxLines = 7)
        Button(model::save, enabled = !busy && draft.isNotBlank()) { Text("保存到曲库") }
        TextButton(model::clear, enabled = !busy) { Text("清空试唱缓存") }
    }
    if (notice.isNotBlank()) Text(notice, style = small, color = MaterialTheme.colorScheme.primary)
}

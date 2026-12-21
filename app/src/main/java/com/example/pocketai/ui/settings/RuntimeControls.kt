package com.example.pocketai.ui.settings

import android.app.ActivityManager
import android.speech.SpeechRecognizer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import com.example.pocketai.data.model.RuntimeOptions
import com.example.pocketai.model.LocalModelSpec

@Composable
internal fun RuntimeControls(options: RuntimeOptions, enabled: Boolean, change: (RuntimeOptions) -> Unit) {
    val context = LocalContext.current
    val recommendation = remember(context) {
        val manager = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        manager?.getMemoryInfo(info)
        LocalModelSpec.recommended(info.totalMem, manager?.isLowRamDevice != false)
    }
    val recognition = remember(context) { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }
    Text("根据设备内存推荐 ${recommendation.displayName}。以下选项即时保存，切换不会删除已下载文件。",
        style = MaterialTheme.typography.bodySmall)
    LocalModelSpec.choices.forEach { model ->
        val selected = model == options.model
        Row(Modifier.fillMaxWidth().selectable(selected, enabled = enabled, role = Role.RadioButton,
            onClick = { if (!selected) change(options.copy(model = model)) }),
            verticalAlignment = Alignment.CenterVertically) {
            Text(model.displayName, Modifier.weight(1f))
            RadioButton(selected, null, enabled = enabled)
        }
    }
    @Composable
    fun option(label: String, checked: Boolean, update: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch,
            onValueChange = update), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked, null, enabled = enabled)
        }
    }
    if (options.model == LocalModelSpec.QWEN25_1_5B) {
        Text("Qwen2.5 使用 CPU 兼容模式，其他模型的 GPU 偏好保持不变。", style = MaterialTheme.typography.bodySmall)
    } else {
        option("优先使用 GPU（实验）", options.gpu) { change(options.copy(gpu = it)) }
    }
    option("云端连接失败时尝试本地模型", options.fallback) { change(options.copy(fallback = it)) }
    option("仅使用设备语音识别和播报", options.offlineVoice) { change(options.copy(offlineVoice = it)) }
    Text(if (recognition) "设备有端侧识别服务，需安装中文识别和朗读语音包。"
        else "未检测到端侧识别服务。开启后语音输入可能不可用。",
        style = MaterialTheme.typography.bodySmall)
    Text("离线语音会覆盖云端音色。完全离线还需选择本地模型并关闭联网工具。",
        style = MaterialTheme.typography.bodySmall)
}

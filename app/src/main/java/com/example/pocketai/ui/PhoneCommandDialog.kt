package com.example.pocketai.ui

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketai.R
import com.example.pocketai.domain.tools.PhoneCommand
import com.example.pocketai.viewmodel.ChatViewModel

// Explicit targets for Redmi. No package enumeration or arbitrary intent strings.
private val apps = mapOf(
    "微信" to "com.tencent.mm", "支付宝" to "com.eg.android.AlipayGphone",
    "QQ" to "com.tencent.mobileqq", "抖音" to "com.ss.android.ugc.aweme",
    "淘宝" to "com.taobao.taobao", "京东" to "com.jingdong.app.mall",
    "哔哩哔哩" to "tv.danmaku.bili", "B站" to "tv.danmaku.bili",
    "高德地图" to "com.autonavi.minimap", "地图" to "com.autonavi.minimap",
    "百度地图" to "com.baidu.BaiduMap", "相机" to "com.android.camera",
    "相册" to "com.miui.gallery", "时钟" to "com.android.deskclock",
    "闹钟" to "com.android.deskclock", "计算器" to "com.miui.calculator",
    "浏览器" to "com.android.browser", "CHROME" to "com.android.chrome",
)

@Composable
internal fun PhoneCommandDialog(chat: ChatViewModel, voice: Boolean) {
    val pending by chat.phoneCommand.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { chat.dismissPhoneCommand() }
    val request = pending ?: return
    val action = request.action
    val context = LocalContext.current
    val name = (action as? PhoneCommand.Open)?.name?.uppercase()
    val target = if (name == "设置" || name == "系统设置") null else name?.let(apps::get)
    val unsupported = action is PhoneCommand.Open && target == null && name != "设置" && name != "系统设置"
    val help = action is PhoneCommand.Help || unsupported
    val message = when (action) {
        is PhoneCommand.Open -> if (unsupported) stringResource(R.string.phone_app_help)
            else stringResource(R.string.phone_open, if (name == "地图") "高德地图" else action.name)
        is PhoneCommand.Dial -> stringResource(R.string.phone_dial, action.number)
        is PhoneCommand.Alarm -> stringResource(R.string.phone_alarm, action.time)
        PhoneCommand.Help.NUMBER -> stringResource(R.string.phone_number_help)
        PhoneCommand.Help.TIME -> stringResource(R.string.phone_alarm_help)
    }
    fun cancel() {
        chat.dismissPhoneCommand()
        if (voice) chat.startVoiceChat()
    }
    AlertDialog(
        onDismissRequest = ::cancel,
        title = { Text(stringResource(R.string.phone_confirm)) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = {
                if (help) cancel()
                else if (chat.takePhoneCommand(request)) {
                    if (voice) chat.endVoiceChat(muted = true)
                    if (!launchPhoneAction(context, action, target)) {
                        Toast.makeText(context, R.string.phone_unavailable, Toast.LENGTH_LONG).show()
                        if (voice) chat.startVoiceChat()
                    }
                }
            }) { Text(stringResource(if (help) R.string.phone_close else R.string.phone_continue)) }
        },
        dismissButton = {
            if (!help) TextButton(onClick = ::cancel) { Text(stringResource(R.string.chat_history_delete_cancel)) }
        },
    )
}

private fun launchPhoneAction(context: Context, action: PhoneCommand, target: String?): Boolean {
    return try {
        when (action) {
            is PhoneCommand.Open -> if (target != null) {
                context.packageManager.getLaunchIntentSenderForPackage(target)
                    .sendIntent(context, 0, null, null, null)
            } else if (action.name in listOf("设置", "系统设置")) {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            } else return false
            is PhoneCommand.Dial -> context.startActivity(
                Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", action.number, null))
            )
            is PhoneCommand.Alarm -> context.startActivity(
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, action.hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, action.minute)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            )
            is PhoneCommand.Help -> return false
        }
        true
    } catch (_: IntentSender.SendIntentException) {
        false
    } catch (_: android.content.ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

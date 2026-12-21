package com.example.pocketai.desktop

import android.app.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.Toast
import com.example.pocketai.R

internal object DesktopEntry {
    // The platform restricts this alias to our UID and our immutable PendingIntents.
    private const val ALIAS = "com.example.pocketai.desktop.VoiceEntry"

    fun isVoice(intent: Intent): Boolean = intent.component?.className == ALIAS &&
        intent.action == Intent.ACTION_VOICE_COMMAND &&
        intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

    private fun intent(context: Context) = Intent(Intent.ACTION_VOICE_COMMAND)
        .setClassName(context, ALIAS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun pending(context: Context): PendingIntent =
        PendingIntent.getActivity(context, 3020, intent(context), PendingIntent.FLAG_IMMUTABLE)

    fun open(context: Context) {
        if (context.getSystemService(KeyguardManager::class.java).isDeviceLocked) return
        try {
            context.startActivity(intent(context))
        } catch (_: RuntimeException) {
            Toast.makeText(context, R.string.desktop_launch_error, Toast.LENGTH_LONG).show()
        }
    }
}

class VoiceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.voice_widget)
        views.setImageViewBitmap(R.id.widget_portrait, portrait(context))
        views.setOnClickPendingIntent(R.id.widget_voice, DesktopEntry.pending(context))
        manager.updateAppWidget(ids, views)
    }
}

/** Public shortcut/assistant entry. Never act on caller extras or start the microphone automatically. */
class AssistEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action != Intent.ACTION_ASSIST || getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.desktop_shortcut)
            .setMessage(R.string.desktop_confirm)
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            .setPositiveButton(R.string.desktop_start) { _, _ ->
                DesktopEntry.open(this)
                finish()
            }
            .setOnCancelListener { finish() }
            .show()
    }
}

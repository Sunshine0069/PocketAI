package com.example.pocketai.desktop

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.os.IBinder
import android.provider.Settings
import android.view.*
import android.widget.ImageView
import android.widget.Toast
import androidx.datastore.preferences.core.*
import com.example.pocketai.R
import com.example.pocketai.data.local.settingsDataStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.hypot
import kotlin.math.roundToInt

internal class FloatingAssistantService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val right = booleanPreferencesKey("orb_right")
    private val height = floatPreferencesKey("orb_height")
    private var placement = OrbPlacement()
    private var orb: ImageView? = null
    private lateinit var params: WindowManager.LayoutParams
    private var style = OrbStyle()
    private var idle: Job? = null
    private var tap: Job? = null
    private var hold: Job? = null
    private var target: android.widget.TextView? = null
    private val size get() = (style.diameter * resources.displayMetrics.density).roundToInt()
    private val range get(): Point {
        val metrics = windows.currentWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return Point((metrics.bounds.width() - bars.left - bars.right - size).coerceAtLeast(0),
            (metrics.bounds.height() - bars.top - bars.bottom - size).coerceAtLeast(0))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running.value) return START_NOT_STICKY
        try {
            startForeground(3020, notification())
            running.value = true
        } catch (_: RuntimeException) {
            fail()
            return START_NOT_STICKY
        }
        scope.launch {
            try {
                val prefs = settingsDataStore.data.first()
                placement = OrbPlacement(prefs[right] ?: true, prefs[height] ?: .58f)
                val icon = withContext(Dispatchers.IO) { portrait(this@FloatingAssistantService) }
                val view = ImageView(this@FloatingAssistantService).apply {
                    setImageBitmap(icon)
                    contentDescription = getString(R.string.orb_action)
                    scaleType = ImageView.ScaleType.MATRIX
                    setOnClickListener { openPanel(false) }
                    setOnLongClickListener { stopSelf(); true }
                    enableDrag(this)
                }
                params = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT).apply {
                    gravity = Gravity.TOP or Gravity.LEFT
                    title = getString(R.string.desktop_title)
                }
                snap()
                view.visibility = if (appVisible.value) View.GONE else View.VISIBLE
                windows.addView(view, params)
                orb = view
                launch {
                    orbStyle().collect {
                        style = it
                        snap()
                        scheduleIdle()
                    }
                }
                combine(appVisible, panelVisible) { app, panel -> app || panel }.collect { visible ->
                    cancelGesture()
                    snap()
                    if (!visible) scheduleIdle()
                    if (!Settings.canDrawOverlays(this@FloatingAssistantService)) stopSelf()
                    view.visibility = if (visible) View.GONE else View.VISIBLE
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { fail() }
        }
        return START_NOT_STICKY
    }

    private fun openPanel(textMode: Boolean) {
        if (appVisible.value || panelVisible.value || !running.value ||
            getSystemService(KeyguardManager::class.java).isDeviceLocked) return
        try {
            startActivity(Intent(this, FloatingChatActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(FloatingChatActivity.TEXT_MODE, textMode))
        } catch (_: RuntimeException) {
            Toast.makeText(this, R.string.desktop_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun cancelGesture() {
        idle?.cancel()
        hold?.cancel()
        tap?.cancel()
        target?.let { runCatching { windows.removeViewImmediate(it) } }
        target = null
    }

    private fun scheduleIdle() {
        idle?.cancel()
        idle = scope.launch {
            delay(5000)
            if (orb?.visibility == View.VISIBLE) snap(folded = true)
        }
    }

    private fun showTarget(inside: Boolean) {
        val label = target ?: android.widget.TextView(this).apply {
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            val layout = WindowManager.LayoutParams(size * 2, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
            try {
                windows.addView(this, layout)
                target = this
            } catch (_: RuntimeException) { fail(); return }
        }
        label.setText(if (inside) R.string.orb_release else R.string.orb_remove)
        label.setBackgroundColor(if (inside) Color.rgb(173, 28, 62) else Color.argb(210, 47, 35, 47))
    }

    private fun enableDrag(view: ImageView) {
        val threshold = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var originX = 0
        var originY = 0
        var dragging = false
        var held = false
        var second = false
        fun inTarget(limits: Point) = OrbPlacement.inCloseZone(params.x, params.y, limits.x, limits.y, size)
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    second = tap?.isActive == true
                    cancelGesture()
                    snap()
                    dragging = false
                    held = false
                    downX = event.rawX
                    downY = event.rawY
                    originX = params.x
                    originY = params.y
                    hold = scope.launch {
                        delay(750)
                        held = true
                        view.performLongClick()
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!held && (dragging || hypot(dx, dy) > threshold)) {
                        hold?.cancel()
                        dragging = true
                        val limits = range
                        params.x = (originX + dx.roundToInt()).coerceIn(0, limits.x)
                        params.y = (originY + dy.roundToInt()).coerceIn(0, limits.y)
                        showTarget(inTarget(limits))
                        update()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val close = dragging && inTarget(range)
                    cancelGesture()
                    if (close) {
                        stopSelf()
                        return@setOnTouchListener true
                    }
                    scheduleIdle()
                    if (dragging) {
                        val limits = range
                        placement = OrbPlacement.from(params.x, params.y, limits.x, limits.y)
                        snap()
                        val saved = placement
                        scope.launch {
                            try {
                                settingsDataStore.edit { it[right] = saved.right; it[height] = saved.height }
                            } catch (_: java.io.IOException) { /* Keep the in-session position. */ }
                        }
                    } else if (!held) {
                        if (second) openPanel(true)
                        else tap = scope.launch {
                            delay(ViewConfiguration.getDoubleTapTimeout().toLong())
                            view.performClick()
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL -> { cancelGesture(); snap(); scheduleIdle() }
            }
            true
        }
    }

    private fun snap(folded: Boolean = false) {
        val limits = range
        val hidden = if (folded) size / 2 else 0
        params.width = size - hidden
        params.height = size
        orb?.let { view ->
            view.alpha = style.opacity / 100f
            val scale = size.toFloat() / view.drawable.intrinsicWidth
            view.imageMatrix = Matrix().apply {
                setScale(scale, scale)
                if (!placement.right) postTranslate(-hidden.toFloat(), 0f)
            }
        }
        params.x = placement.x(limits.x + hidden)
        params.y = placement.y(limits.y)
        update()
    }

    private fun update() {
        val view = orb ?: return
        try { windows.updateViewLayout(view, params) } catch (_: RuntimeException) { fail() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (orb != null) {
            cancelGesture()
            snap()
            scheduleIdle()
        }
    }

    private fun notification(): Notification {
        val channel = "desktop_assistant"
        val label = getString(R.string.desktop_title)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, label, NotificationManager.IMPORTANCE_LOW))
        val close = PendingIntent.getService(this, 3021,
            Intent(this, FloatingAssistantService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(label).setContentText(getString(R.string.orb_action))
            .setOngoing(true).setContentIntent(DesktopEntry.pending(this))
            .addAction(Notification.Action.Builder(null, getString(R.string.orb_stop), close).build())
            .build()
    }

    private fun fail() {
        Toast.makeText(this, R.string.orb_failure, Toast.LENGTH_LONG).show()
        stopSelf()
    }

    override fun onDestroy() {
        cancelGesture()
        scope.cancel()
        orb?.let { runCatching { windows.removeViewImmediate(it) } }
        orb = null
        running.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val STOP = "com.example.pocketai.STOP_ORB"
        val running = MutableStateFlow(false)
        val appVisible = MutableStateFlow(false)
        val changedConversation = MutableStateFlow<String?>(null)
        val panelVisible = MutableStateFlow(false)
    }
}

internal fun portrait(context: Context): Bitmap {
    val source = BitmapFactory.decodeResource(context.resources, R.drawable.sn,
        BitmapFactory.Options().apply { inSampleSize = 4; inScaled = false })
    val result = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.color = Color.rgb(150, 33, 69)
    canvas.drawCircle(96f, 96f, 96f, paint)
    canvas.clipPath(Path().apply { addCircle(96f, 96f, 90f, Path.Direction.CW) })
    canvas.drawColor(Color.WHITE)
    val edge = minOf(source.width, source.height)
    canvas.drawBitmap(source, Rect(0, 0, edge, edge), Rect(6, 6, 186, 186), paint)
    source.recycle()
    return result
}

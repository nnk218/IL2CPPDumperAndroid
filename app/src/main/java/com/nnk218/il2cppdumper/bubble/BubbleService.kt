package com.nnk218.il2cppdumper.bubble

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.nnk218.il2cppdumper.AppRoot
import com.nnk218.il2cppdumper.MainActivity
import com.nnk218.il2cppdumper.R
import kotlin.math.abs

class BubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubble: View? = null
    private var panel: View? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var panelMaximized = false
    private val notifId = 0xB0BB1E
    private var windowOwners: WindowOwners? = null
    private var panelW = 0
    private var panelH = 0
    private var panelX = 0
    private var panelY = 0

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate() {
        super.onCreate()
        WindowPrefs.init(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundWithNotification()
        addBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        removeBubble()
        removePanel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundWithNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "floating_bubble"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, getString(R.string.win_channel), NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif: Notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(getString(R.string.win_title))
            .setContentText(getString(R.string.win_notification))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(notifId, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(notifId, notif)
        }
    }

    // ------------------------------------------------------------------
    // floating icon (bubble)
    // ------------------------------------------------------------------

    private fun addBubble() {
        if (bubble != null) return
        val size = dp(44)
        val view = BubbleView(this).apply { setBackgroundColor(0) }
        val displayMetrics = resources.displayMetrics
        val defaultX = displayMetrics.widthPixels - size - dp(12)
        val defaultY = (displayMetrics.heightPixels / 2) - (size / 2)
        val startX = if (WindowPrefs.bubbleX >= 0) WindowPrefs.bubbleX else defaultX
        val startY = if (WindowPrefs.bubbleY >= 0) WindowPrefs.bubbleY else defaultY
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }
        view.attachDragAndClick(lp) { showPanel() }
        windowManager.addView(view, lp)
        bubble = view
    }

    private fun removeBubble() {
        bubble?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        bubble = null
    }

    // ------------------------------------------------------------------
    // floating window (panel)
    // ------------------------------------------------------------------

    private fun showPanel() {
        if (panel != null) {
            panel?.visibility = View.VISIBLE
            removeBubble()
            return
        }
        val activity = MainActivity.instance
        if (activity == null) {
            exitToActivity()
            return
        }
        val owners = windowOwners ?: WindowOwners(activity).also { windowOwners = it }
        val barH = dp(40)
        val dm = resources.displayMetrics
        val defaultW = (dm.widthPixels * 0.85f).toInt()
        val defaultH = (dm.heightPixels * 0.8f).toInt()

        val lp = WindowManager.LayoutParams(
            if (panelW > 0) panelW else defaultW,
            if (panelH > 0) panelH else defaultH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (panelX > 0) panelX else dp(24)
            y = if (panelY > 0) panelY else dp(80)
        }

        val frame = FrameLayout(this).apply {
            setViewTreeLifecycleOwner(owners)
            setViewTreeViewModelStoreOwner(owners)
            setViewTreeSavedStateRegistryOwner(owners)
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF333333.toInt())
            setPadding(dp(3), 0, dp(3), 0)
        }
        val title = TextView(this).apply {
            text = getString(R.string.win_title)
            setTextColor(Color.WHITE)
            textSize = 15f
        }
        bar.addView(title, LinearLayout.LayoutParams(0, barH, 1f))
        bar.addView(barButton("\u25BE") { minimizePanel() }, LinearLayout.LayoutParams(dp(44), barH))
        bar.addView(barButton("\u26F6") { toggleMaximize() }, LinearLayout.LayoutParams(dp(44), barH))
        bar.addView(barButton("\u2715") { confirmClose() }, LinearLayout.LayoutParams(dp(44), barH))

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, barH))
        val compose = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owners)
            setViewTreeViewModelStoreOwner(owners)
            setViewTreeSavedStateRegistryOwner(owners)
            setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides activity) {
                    MaterialTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            AppRoot(showWindowBar = false)
                        }
                    }
                }
            }
        }
        body.addView(compose, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        frame.addView(body, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        addCornerHandle(frame, lp, ResizeCorner.NW)
        addCornerHandle(frame, lp, ResizeCorner.NE)
        addCornerHandle(frame, lp, ResizeCorner.SW)
        addCornerHandle(frame, lp, ResizeCorner.SE)

        bar.setOnTouchListener(dragListener(lp))
        windowManager.addView(frame, lp)
        panel = frame
        panelLp = lp
        applyPanelSize()
        removeBubble()
    }

    private fun removePanel() {
        panelLp?.let { lp ->
            panelW = lp.width
            panelH = lp.height
            panelX = lp.x
            panelY = lp.y
        }
        panel?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        panel = null
        panelLp = null
    }

    private fun minimizePanel() {
        panel?.visibility = View.GONE
        addBubble()
    }

    private fun toggleMaximize() {
        panelMaximized = !panelMaximized
        applyPanelSize()
    }

    private fun applyPanelSize() {
        val view = panel ?: return
        val lp = panelLp ?: return
        lp.gravity = Gravity.TOP or Gravity.START
        if (panelMaximized) {
            lp.width = WindowManager.LayoutParams.MATCH_PARENT
            lp.height = WindowManager.LayoutParams.MATCH_PARENT
            lp.x = 0
            lp.y = 0
        } else {
            val dm = resources.displayMetrics
            lp.width = if (panelW > 0) panelW else (dm.widthPixels * 0.85f).toInt()
            lp.height = if (panelH > 0) panelH else (dm.heightPixels * 0.8f).toInt()
            lp.x = if (panelX > 0) panelX else dp(24)
            lp.y = if (panelY > 0) panelY else dp(80)
        }
        try { windowManager.updateViewLayout(view, lp) } catch (_: Exception) {}
    }

    private enum class ResizeCorner { NW, NE, SW, SE }

    private fun addCornerHandle(frame: FrameLayout, lp: WindowManager.LayoutParams, corner: ResizeCorner) {
        val gravity = when (corner) {
            ResizeCorner.NW -> Gravity.TOP or Gravity.START
            ResizeCorner.NE -> Gravity.TOP or Gravity.END
            ResizeCorner.SW -> Gravity.BOTTOM or Gravity.START
            ResizeCorner.SE -> Gravity.BOTTOM or Gravity.END
        }
        val handle = View(this).apply {
            setOnTouchListener(resizeListener(lp, corner))
        }
        frame.addView(handle, FrameLayout.LayoutParams(dp(24), dp(24), gravity))
    }

    private fun resizeListener(lp: WindowManager.LayoutParams, corner: ResizeCorner): View.OnTouchListener {
        var downRawX = 0f
        var downRawY = 0f
        var downX = 0
        var downY = 0
        var downW = 0
        var downH = 0
        return View.OnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (panelMaximized) {
                        panelMaximized = false
                        applyPanelSize()
                    }
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    downX = lp.x
                    downY = lp.y
                    downW = lp.width
                    downH = lp.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    panelMaximized = false
                    val dx = (ev.rawX - downRawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    val dm = resources.displayMetrics
                    val minW = dp(240)
                    val minH = dp(160)
                    when (corner) {
                        ResizeCorner.SE -> {
                            lp.width = (downW + dx).coerceIn(minW, dm.widthPixels)
                            lp.height = (downH + dy).coerceIn(minH, dm.heightPixels)
                        }
                        ResizeCorner.SW -> {
                            lp.width = (downW - dx).coerceIn(minW, dm.widthPixels)
                            lp.height = (downH + dy).coerceIn(minH, dm.heightPixels)
                            lp.x = downX + (downW - lp.width)
                        }
                        ResizeCorner.NE -> {
                            lp.width = (downW + dx).coerceIn(minW, dm.widthPixels)
                            lp.height = (downH - dy).coerceIn(minH, dm.heightPixels)
                            lp.y = downY + (downH - lp.height)
                        }
                        ResizeCorner.NW -> {
                            lp.width = (downW - dx).coerceIn(minW, dm.widthPixels)
                            lp.height = (downH - dy).coerceIn(minH, dm.heightPixels)
                            lp.x = downX + (downW - lp.width)
                            lp.y = downY + (downH - lp.height)
                        }
                    }
                    panelW = lp.width
                    panelH = lp.height
                    panelX = lp.x
                    panelY = lp.y
                    try { windowManager.updateViewLayout(panel!!, lp) } catch (_: Exception) {}
                    true
                }
                else -> false
            }
        }
    }

    // ------------------------------------------------------------------
    // actions
    // ------------------------------------------------------------------

    private fun exitToActivity() {
        removePanel()
        removeBubble()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        startActivity(intent)
    }

    private fun confirmClose() {
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.close_confirm_title))
            .setMessage(getString(R.string.close_confirm_text))
            .setPositiveButton(getString(R.string.close_confirm_yes)) { _, _ -> shutdown() }
            .setNegativeButton(getString(R.string.close_confirm_no), null)
            .create()
        try {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        } catch (_: Exception) {}
        dialog.show()
    }

    private fun shutdown() {
        removePanel()
        removeBubble()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        MainActivity.instance?.let {
            it.finishAndRemoveTask()
            MainActivity.instance = null
        }
        Process.killProcess(Process.myPid())
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private fun barButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    onClick()
                    true
                } else false
            }
        }

    private fun dragListener(lp: WindowManager.LayoutParams): View.OnTouchListener {
        var downRawX = 0f
        var downRawY = 0f
        var downWinX = 0
        var downWinY = 0
        var moved = false
        return View.OnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    downWinX = lp.x
                    downWinY = lp.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downRawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (!moved && (abs(dx) > 4 || abs(dy) > 4)) moved = true
                    if (moved) {
                        lp.x = downWinX + dx
                        lp.y = downWinY + dy
                        panelX = lp.x
                        panelY = lp.y
                        try { windowManager.updateViewLayout(panel!!, lp) } catch (_: Exception) {}
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun View.attachDragAndClick(lp: WindowManager.LayoutParams, onClick: () -> Unit) {
        var downRawX = 0f
        var downRawY = 0f
        var downWinX = 0
        var downWinY = 0
        var moved = false
        setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    downWinX = lp.x
                    downWinY = lp.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downRawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (!moved && (abs(dx) > 4 || abs(dy) > 4)) moved = true
                    if (moved) {
                        lp.x = downWinX + dx
                        lp.y = downWinY + dy
                        try { windowManager.updateViewLayout(v, lp) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) onClick()
                    else {
                        WindowPrefs.bubbleX = lp.x
                        WindowPrefs.bubbleY = lp.y
                    }
                    true
                }
                else -> false
            }
        }
    }

    private class BubbleView(ctx: Context) : View(ctx) {
        private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6750A4.toInt()
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0x33000000
        }
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val r = minOf(w, h) / 2f
            val cx = w / 2f
            val cy = h / 2f
            canvas.drawCircle(cx, cy, r, circlePaint)
            canvas.drawCircle(cx, cy, r, strokePaint)
            val size = r * 0.9f
            textPaint.textSize = size
            val base = (size / 2f) - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText("ID", cx, cy + base, textPaint)
        }
    }

    // A window created by a Service has no automatic LifecycleOwner/ViewModel
    // store/SavedStateRegistry; ComposeView.setContent needs them, so provide a
    // dedicated owner kept in the RESUMED state for the floating panel.
    // The saved-state registry is delegated from the (still-alive) MainActivity.
    private class WindowOwners(
        activity: MainActivity,
    ) : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val vmStore = ViewModelStore()
        private val ssr: SavedStateRegistry = activity.savedStateRegistry

        init {
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val viewModelStore: ViewModelStore get() = vmStore
        override val savedStateRegistry: SavedStateRegistry get() = ssr
    }

    companion object {
        fun start(ctx: Context) {
            val i = Intent(ctx, BubbleService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(i)
            } else {
                ctx.startService(i)
            }
        }

        @SuppressLint("Unused")
        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, BubbleService::class.java))
        }
    }
}

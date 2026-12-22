package com.example.overlay

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.accessibility.AccessibilityBridge
import com.example.data.BubbleVisualState
import com.example.data.OperatorPreferences
import com.example.data.OperatorStateBus
import com.example.input.TextInjector
import com.example.stt.VoiceCaptureController
import com.example.stt.VoicePromptActivity
import com.example.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingAssistantService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: OperatorPreferences
    private lateinit var controller: VoiceCaptureController

    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var pulseAnimator: ObjectAnimator? = null

    private var transcriptCardView: View? = null
    private var transcriptParams: WindowManager.LayoutParams? = null

    private var isCardVisible = false
    private val resetDoneRunnable = Runnable {
        if (!controller.isRecording && OperatorStateBus.bubbleState.value == BubbleVisualState.DONE) {
            OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = OperatorPreferences(this)
        controller = VoiceCaptureController(this)
        OperatorStateBus.ensureInitialized(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Enable Display over other apps permission first.",
                Toast.LENGTH_LONG
            ).show()
            OperatorStateBus.setStatusMessage("Overlay permission missing.")
            stopSelf()
            return START_NOT_STICKY
        }

        if (!PermissionHelper.hasMicPermission(this)) {
            Toast.makeText(
                this,
                "Grant Microphone permission before starting the floating operator.",
                Toast.LENGTH_LONG
            ).show()
            OperatorStateBus.setStatusMessage("Microphone permission missing.")
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildForegroundNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            OperatorStateBus.setStatusMessage("Cannot start mic foreground service: ${t.message}")
            stopSelf()
            return START_NOT_STICKY
        }

        OperatorStateBus.setOverlayRunning(true)
        if (bubbleView == null) {
            attachFloatingBubble()
            observeState()
        }

        if (intent?.action == ACTION_TOGGLE_CARD) {
            if (isCardVisible) hideTranscriptCard() else showTranscriptCard()
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacks(resetDoneRunnable)
        pulseAnimator?.cancel()
        controller.release()
        hideTranscriptCard()
        bubbleView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        bubbleView = null
        OperatorStateBus.setOverlayRunning(false)
        OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeState() {
        serviceScope.launch {
            OperatorStateBus.bubbleState.collectLatest { state ->
                applyBubbleVisualState(state)
            }
        }
        serviceScope.launch {
            OperatorStateBus.lastTranscript.collectLatest { text ->
                val edit = transcriptCardView?.findViewById<EditText>(R.id.transcript_edit_text)
                if (edit != null && !edit.hasFocus() && edit.text.toString() != text) {
                    edit.setText(text)
                    edit.setSelection(text.length)
                }
            }
        }
        serviceScope.launch {
            OperatorStateBus.lastStatusMessage.collectLatest { status ->
                transcriptCardView?.findViewById<TextView>(R.id.transcript_status_note)?.text = status
            }
        }
        serviceScope.launch {
            OperatorStateBus.liveAmplitude.collectLatest { level ->
                val icon = bubbleView?.findViewById<View>(R.id.bubble_robot_icon)
                val targetScale = if (OperatorStateBus.bubbleState.value == BubbleVisualState.LISTENING) {
                    1f + (level * 0.22f)
                } else {
                    1f
                }
                icon?.scaleX = targetScale
                icon?.scaleY = targetScale
            }
        }
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun attachFloatingBubble() {
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.overlay_floating_bubble, null)

        val metrics = resources.displayMetrics
        val defaultX = metrics.widthPixels - dpToPx(84)
        val defaultY = metrics.heightPixels / 3
        val savedX = prefs.getBubbleX(defaultX).coerceIn(0, (metrics.widthPixels - dpToPx(72)).coerceAtLeast(0))
        val savedY = prefs.getBubbleY(defaultY).coerceIn(0, (metrics.heightPixels - dpToPx(96)).coerceAtLeast(0))

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
        var initialX = 0
        var initialY = 0
        var downRawX = 0f
        var downRawY = 0f
        var dragging = false
        var longPressTriggered = false

        val longPressRunnable = Runnable {
            if (!dragging) {
                longPressTriggered = true
                if (isCardVisible) hideTranscriptCard() else showTranscriptCard()
            }
        }

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragging = false
                    longPressTriggered = false
                    mainHandler.postDelayed(longPressRunnable, longPressTimeout)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (dragging) {
                        val maxX = (resources.displayMetrics.widthPixels - view.width).coerceAtLeast(0)
                        val maxY = (resources.displayMetrics.heightPixels - view.height).coerceAtLeast(0)
                        params.x = (initialX + dx).coerceIn(0, maxX)
                        params.y = (initialY + dy).coerceIn(0, maxY)
                        runCatching { windowManager.updateViewLayout(view, params) }
                        if (isCardVisible) repositionTranscriptCard()
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (dragging) {
                        prefs.saveBubblePosition(params.x, params.y)
                    } else if (!longPressTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        onBubbleSingleTap()
                    }
                    true
                }

                else -> false
            }
        }

        bubbleView = view
        bubbleParams = params
        runCatching { windowManager.addView(view, params) }
        applyBubbleVisualState(OperatorStateBus.bubbleState.value)
    }

    private fun onBubbleSingleTap() {
        bubbleView?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if (controller.isRecording) {
            controller.stopRecording()
            Toast.makeText(this, "প্রসেস করছি…", Toast.LENGTH_SHORT).show()
            return
        }
        transcriptCardView?.findViewById<EditText>(R.id.transcript_edit_text)?.clearFocus()
        Toast.makeText(this, getString(R.string.overlay_listening_toast), Toast.LENGTH_SHORT).show()
        serviceScope.launch {
            val outcome = controller.captureAndProcess(
                source = "BUBBLE_VOICE",
                onPartialResult = { partial ->
                    transcriptCardView?.findViewById<EditText>(R.id.transcript_edit_text)?.apply {
                        if (!hasFocus()) {
                            setText(partial)
                            setSelection(partial.length)
                        }
                    }
                }
            )
            if (outcome.shouldLaunchPopupFallback &&
                prefs.getEngineMode() == com.example.data.SttEngineMode.SYSTEM_BN
            ) {
                hideTranscriptCard()
                VoicePromptActivity.launch(this@FloatingAssistantService, prefs.getSpeechLocale())
                return@launch
            }
            if (outcome.shouldOpenTranscriptCard) {
                showTranscriptCard(
                    initialText = outcome.rawText,
                    statusNote = outcome.message
                )
            } else {
                Toast.makeText(this@FloatingAssistantService, outcome.message, Toast.LENGTH_SHORT).show()
            }
            if (outcome.success) {
                mainHandler.removeCallbacks(resetDoneRunnable)
                mainHandler.postDelayed(resetDoneRunnable, 2200L)
            }
        }
    }

    @SuppressLint("InflateParams")
    private fun showTranscriptCard(initialText: String? = null, statusNote: String? = null) {
        if (transcriptCardView == null) {
            val inflater = LayoutInflater.from(this)
            val card = inflater.inflate(R.layout.overlay_transcript_card, null)

            val editText = card.findViewById<EditText>(R.id.transcript_edit_text)
            val btnMic = card.findViewById<Button>(R.id.btn_overlay_mic)
            val btnCopy = card.findViewById<Button>(R.id.btn_overlay_copy)
            val btnRun = card.findViewById<Button>(R.id.btn_overlay_run)
            val btnPaste = card.findViewById<Button>(R.id.btn_overlay_paste)
            val btnDismiss = card.findViewById<Button>(R.id.btn_overlay_dismiss)

            btnMic.setOnClickListener {
                onBubbleSingleTap()
            }

            btnCopy.setOnClickListener {
                val text = editText.text?.toString().orEmpty().trim()
                if (TextInjector.copyToClipboard(this, text)) {
                    Toast.makeText(this, getString(R.string.toast_copied_bengali), Toast.LENGTH_SHORT).show()
                    OperatorStateBus.setStatusMessage(getString(R.string.toast_copied_bengali))
                } else {
                    Toast.makeText(this, "No text to copy.", Toast.LENGTH_SHORT).show()
                }
            }

            btnRun.setOnClickListener {
                val text = editText.text?.toString().orEmpty().trim()
                val outcome = controller.executeTextCommand(text, source = "CARD")
                card.findViewById<TextView>(R.id.transcript_status_note)?.text = outcome.message
                Toast.makeText(this, outcome.message, Toast.LENGTH_SHORT).show()
                if (outcome.success && !outcome.shouldOpenTranscriptCard) {
                    hideTranscriptCard()
                }
            }

            btnPaste.setOnClickListener {
                val text = editText.text?.toString().orEmpty().trim()
                if (text.isEmpty()) {
                    Toast.makeText(this, "No text to paste.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                hideTranscriptCard()
                mainHandler.postDelayed({
                    val (injected, msg) = AccessibilityBridge.injectText(text)
                    if (!injected) {
                        TextInjector.copyToClipboard(this, text)
                    }
                    OperatorStateBus.setStatusMessage(msg)
                    OperatorStateBus.appendLog("CARD_PASTE", text, "PASTE", msg, injected)
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }, 140L)
            }

            btnDismiss.setOnClickListener {
                hideTranscriptCard()
            }

            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }

            transcriptCardView = card
            transcriptParams = params
            positionCardParamsNearBubble(params)
            runCatching { windowManager.addView(card, params) }
            isCardVisible = true
        } else {
            repositionTranscriptCard()
        }

        val card = transcriptCardView ?: return
        val edit = card.findViewById<EditText>(R.id.transcript_edit_text)
        val badge = card.findViewById<TextView>(R.id.transcript_state_badge)
        val note = card.findViewById<TextView>(R.id.transcript_status_note)

        val displayText = initialText ?: OperatorStateBus.lastTranscript.value
        if (edit.text.toString() != displayText) {
            edit.setText(displayText)
            edit.setSelection(displayText.length)
        }
        badge.text = OperatorStateBus.bubbleState.value.name
        note.text = statusNote ?: OperatorStateBus.lastStatusMessage.value
    }

    private fun hideTranscriptCard() {
        transcriptCardView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        transcriptCardView = null
        transcriptParams = null
        isCardVisible = false
    }

    private fun repositionTranscriptCard() {
        val card = transcriptCardView ?: return
        val params = transcriptParams ?: return
        positionCardParamsNearBubble(params)
        runCatching { windowManager.updateViewLayout(card, params) }
    }

    private fun positionCardParamsNearBubble(cardParams: WindowManager.LayoutParams) {
        val bParams = bubbleParams ?: return
        val metrics = resources.displayMetrics
        val cardWidthPx = dpToPx(296)
        val cardHeightPx = dpToPx(250)
        val marginPx = dpToPx(12)

        val bubbleOnRight = bParams.x > metrics.widthPixels / 2
        val targetX = if (bubbleOnRight) {
            bParams.x - cardWidthPx - dpToPx(6)
        } else {
            bParams.x + dpToPx(72)
        }
        cardParams.x = targetX.coerceIn(marginPx, (metrics.widthPixels - cardWidthPx - marginPx).coerceAtLeast(marginPx))
        cardParams.y = (bParams.y - dpToPx(10)).coerceIn(dpToPx(36), (metrics.heightPixels - cardHeightPx - marginPx).coerceAtLeast(dpToPx(36)))
    }

    private fun applyBubbleVisualState(state: BubbleVisualState) {
        val view = bubbleView ?: return
        val circle = view.findViewById<FrameLayout>(R.id.bubble_circle)
        val pulseRing = view.findViewById<View>(R.id.bubble_pulse_ring)
        val dot = view.findViewById<View>(R.id.bubble_status_dot)
        val badge = transcriptCardView?.findViewById<TextView>(R.id.transcript_state_badge)
        badge?.text = state.name

        val ringRes = when (state) {
            BubbleVisualState.IDLE -> R.drawable.bg_bubble_ring_idle
            BubbleVisualState.LISTENING -> R.drawable.bg_bubble_ring_listening
            BubbleVisualState.PROCESSING -> R.drawable.bg_bubble_ring_processing
            BubbleVisualState.DONE -> R.drawable.bg_bubble_ring_done
        }
        circle.setBackgroundResource(ringRes)
        dot.setBackgroundResource(ringRes)

        if (state == BubbleVisualState.LISTENING || state == BubbleVisualState.PROCESSING) {
            pulseRing.setBackgroundResource(
                if (state == BubbleVisualState.LISTENING) {
                    R.drawable.bg_bubble_ring_listening
                } else {
                    R.drawable.bg_bubble_ring_processing
                }
            )
            startPulse(pulseRing)
        } else {
            stopPulse(pulseRing)
        }
    }

    private fun startPulse(ring: View) {
        pulseAnimator?.cancel()
        ring.alpha = 0.85f
        val animator = ObjectAnimator.ofPropertyValuesHolder(
            ring,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.96f, 1.32f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.96f, 1.32f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.85f, 0.0f)
        ).apply {
            duration = 950L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
        }
        pulseAnimator = animator
        animator.start()
    }

    private fun stopPulse(ring: View) {
        pulseAnimator?.cancel()
        pulseAnimator = null
        ring.scaleX = 1f
        ring.scaleY = 1f
        ring.alpha = 0f
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingAssistantService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_robot_buddy)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notification_action_stop),
                stopIntent
            )
            .build()
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    companion object {
        private const val CHANNEL_ID = "ri_voice_overlay_channel"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.action.START_FLOATING"
        const val ACTION_STOP = "com.example.action.STOP_FLOATING"
        const val ACTION_TOGGLE_CARD = "com.example.action.TOGGLE_CARD"

        fun canDrawOverlays(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Settings.canDrawOverlays(context)
            } else {
                true
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, FloatingAssistantService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingAssistantService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun toggleCard(context: Context) {
            val intent = Intent(context, FloatingAssistantService::class.java).setAction(ACTION_TOGGLE_CARD)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}

package com.futonflip.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.futonflip.model.CommandType
import com.futonflip.model.CursorState
import com.futonflip.model.GestureCalculator
import com.futonflip.model.ReadingDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * dispatchGesture() によるスワイプ・タップ実行、オーバーレイカーソル描画、
 * およびシステムナビゲーション（戻る・ホーム）を担うユーザー補助サービス。
 */
class PageTurnAccessibilityService : AccessibilityService() {

    private var cursorOverlay: CursorOverlayController? = null
    private val cursorState = CursorState()

    override fun onServiceConnected() {
        super.onServiceConnected()
        cursorOverlay = CursorOverlayController(this)
        instance = this
        _isEnabled.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 画面内容の読み取りは不要のため何もしない
    }

    override fun onInterrupt() {
        isGestureRunning.set(false)
    }

    override fun onDestroy() {
        cursorOverlay?.destroy()
        cursorOverlay = null
        cursorState.reset()
        if (instance === this) {
            instance = null
        }
        isGestureRunning.set(false)
        _isEnabled.value = false
        super.onDestroy()
    }

    private fun handleCommand(
        command: CommandType,
        readingDirection: ReadingDirection,
        dx: Float,
        dy: Float,
        scrollRatio: Float?,
    ): DispatchResult {
        return when (command) {
            CommandType.CURSOR_MOVE -> performCursorMove(dx, dy)
            CommandType.CURSOR_CLICK -> performCursorClick()
            CommandType.CURSOR_HIDE -> {
                cursorOverlay?.hide()
                DispatchResult.DISPATCHED
            }
            CommandType.NAV_BACK -> {
                if (performGlobalAction(GLOBAL_ACTION_BACK)) {
                    DispatchResult.DISPATCHED
                } else {
                    DispatchResult.FAILED
                }
            }
            CommandType.NAV_HOME -> {
                if (performGlobalAction(GLOBAL_ACTION_HOME)) {
                    DispatchResult.DISPATCHED
                } else {
                    DispatchResult.FAILED
                }
            }
            CommandType.NEXT_PAGE,
            CommandType.PREV_PAGE,
            CommandType.SCROLL_DOWN,
            CommandType.SCROLL_UP,
            -> performSwipe(command, readingDirection, scrollRatio)
            CommandType.PING -> DispatchResult.UNSUPPORTED_COMMAND
        }
    }

    private fun performCursorMove(dx: Float, dy: Float): DispatchResult {
        val (width, height) = currentScreenSize()
        val (x, y) = synchronized(cursorState) {
            cursorState.moveBy(dx, dy, width, height)
        }
        cursorOverlay?.showAndMove(x, y)
        return DispatchResult.DISPATCHED
    }

    private fun performCursorClick(): DispatchResult {
        val (width, height) = currentScreenSize()
        val (x, y) = synchronized(cursorState) {
            cursorState.position(width, height)
        }
        cursorOverlay?.showAndMove(x, y)
        cursorOverlay?.flashClick()

        val path = Path().apply {
            moveTo(x, y)
        }
        return dispatchPathGesture(path, TAP_DURATION_MS, minIntervalMs = MIN_CLICK_INTERVAL_MS)
    }

    private fun performSwipe(
        command: CommandType,
        readingDirection: ReadingDirection,
        scrollRatio: Float?,
    ): DispatchResult {
        val (width, height) = currentScreenSize()
        val spec = GestureCalculator.calculate(
            command = command,
            screenWidth = width,
            screenHeight = height,
            readingDirection = readingDirection,
            scrollRatio = scrollRatio,
        ) ?: return DispatchResult.UNSUPPORTED_COMMAND

        val path = Path().apply {
            moveTo(spec.startX, spec.startY)
            lineTo(spec.endX, spec.endY)
        }
        return dispatchPathGesture(path, spec.durationMs, minIntervalMs = MIN_DISPATCH_INTERVAL_MS)
    }

    private fun dispatchPathGesture(
        path: Path,
        durationMs: Long,
        minIntervalMs: Long,
    ): DispatchResult {
        val now = SystemClock.elapsedRealtime()
        val last = lastDispatchElapsedMs.get()
        if (now - last < minIntervalMs) {
            return DispatchResult.BUSY_OR_COOLDOWN
        }

        if (!isGestureRunning.compareAndSet(false, true)) {
            return DispatchResult.BUSY_OR_COOLDOWN
        }

        lastDispatchElapsedMs.set(now)

        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        val accepted = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    isGestureRunning.set(false)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    isGestureRunning.set(false)
                }
            },
            null,
        )

        if (!accepted) {
            isGestureRunning.set(false)
            return DispatchResult.FAILED
        }
        return DispatchResult.DISPATCHED
    }

    private fun currentScreenSize(): Pair<Int, Int> {
        val windowManager = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    companion object : GestureDispatcher {
        private const val MIN_DISPATCH_INTERVAL_MS = 220L
        private const val MIN_CLICK_INTERVAL_MS = 120L
        private const val TAP_DURATION_MS = 50L

        @Volatile
        private var instance: PageTurnAccessibilityService? = null

        private val _isEnabled = MutableStateFlow(false)
        override val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

        private val isGestureRunning = AtomicBoolean(false)
        private val lastDispatchElapsedMs = AtomicLong(0L)

        override fun dispatch(
            command: CommandType,
            readingDirection: ReadingDirection,
            dx: Float,
            dy: Float,
            scrollRatio: Float?,
        ): DispatchResult {
            val service = instance ?: return DispatchResult.SERVICE_NOT_ENABLED
            return service.handleCommand(command, readingDirection, dx, dy, scrollRatio)
        }
    }
}

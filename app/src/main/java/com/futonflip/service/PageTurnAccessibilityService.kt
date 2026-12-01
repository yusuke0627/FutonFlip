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
import com.futonflip.model.GestureCalculator
import com.futonflip.model.ReadingDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * dispatchGesture() を使って画面上のスワイプジェスチャーを実行するユーザー補助サービス。
 */
class PageTurnAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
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
        if (instance === this) {
            instance = null
        }
        isGestureRunning.set(false)
        _isEnabled.value = false
        super.onDestroy()
    }

    private fun performSwipe(
        command: CommandType,
        readingDirection: ReadingDirection,
    ): DispatchResult {
        val (width, height) = currentScreenSize()
        val spec = GestureCalculator.calculate(
            command = command,
            screenWidth = width,
            screenHeight = height,
            readingDirection = readingDirection,
        ) ?: return DispatchResult.UNSUPPORTED_COMMAND

        val now = SystemClock.elapsedRealtime()
        val last = lastDispatchElapsedMs.get()
        if (now - last < MIN_DISPATCH_INTERVAL_MS) {
            return DispatchResult.BUSY_OR_COOLDOWN
        }

        if (!isGestureRunning.compareAndSet(false, true)) {
            return DispatchResult.BUSY_OR_COOLDOWN
        }

        lastDispatchElapsedMs.set(now)

        val path = Path().apply {
            moveTo(spec.startX, spec.startY)
            lineTo(spec.endX, spec.endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, spec.durationMs)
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

        @Volatile
        private var instance: PageTurnAccessibilityService? = null

        private val _isEnabled = MutableStateFlow(false)
        override val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

        private val isGestureRunning = AtomicBoolean(false)
        private val lastDispatchElapsedMs = AtomicLong(0L)

        override fun dispatch(
            command: CommandType,
            readingDirection: ReadingDirection,
        ): DispatchResult {
            val service = instance ?: return DispatchResult.SERVICE_NOT_ENABLED
            return service.performSwipe(command, readingDirection)
        }
    }
}

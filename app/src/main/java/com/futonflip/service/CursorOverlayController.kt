package com.futonflip.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt

/**
 * AccessibilityServiceの特権（TYPE_ACCESSIBILITY_OVERLAY）を用いて、
 * 追加権限なしで画面上にカーソルを描画・移動・自動非表示するコントローラ。
 */
class CursorOverlayController(
    private val context: Context,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cursorSizePx = (CURSOR_SIZE_DP * context.resources.displayMetrics.density).roundToInt()

    private var cursorView: CursorPointerView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isAttached = false

    private val autoHideRunnable = Runnable {
        hideInternal()
    }

    fun showAndMove(x: Float, y: Float) {
        mainHandler.post {
            ensureAttached()
            val view = cursorView ?: return@post
            val params = layoutParams ?: return@post
            params.x = (x - cursorSizePx / 2f).roundToInt()
            params.y = (y - cursorSizePx / 2f).roundToInt()
            view.visibility = View.VISIBLE
            runCatching {
                windowManager.updateViewLayout(view, params)
            }
            scheduleAutoHide()
        }
    }

    fun flashClick() {
        mainHandler.post {
            val view = cursorView ?: return@post
            view.setClicking(true)
            mainHandler.postDelayed({ view.setClicking(false) }, 140L)
            scheduleAutoHide()
        }
    }

    fun hide() {
        mainHandler.post {
            hideInternal()
        }
    }

    fun destroy() {
        mainHandler.post {
            mainHandler.removeCallbacks(autoHideRunnable)
            if (isAttached) {
                cursorView?.let { view ->
                    runCatching { windowManager.removeView(view) }
                }
            }
            cursorView = null
            layoutParams = null
            isAttached = false
        }
    }

    private fun ensureAttached() {
        if (isAttached) return
        val view = CursorPointerView(context)
        val params = WindowManager.LayoutParams(
            cursorSizePx,
            cursorSizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        runCatching {
            windowManager.addView(view, params)
            cursorView = view
            layoutParams = params
            isAttached = true
        }
    }

    private fun hideInternal() {
        mainHandler.removeCallbacks(autoHideRunnable)
        cursorView?.visibility = View.GONE
    }

    private fun scheduleAutoHide() {
        mainHandler.removeCallbacks(autoHideRunnable)
        mainHandler.postDelayed(autoHideRunnable, AUTO_HIDE_DELAY_MS)
    }

    /**
     * 明背景・暗背景のどちらでも視認しやすい二重リング＋中心ドットのカーソルView。
     */
    private class CursorPointerView(context: Context) : View(context) {
        private var clicking = false

        private val outerDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 0, 0, 0)
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }

        private val outerLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }

        private val fillClickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, 144, 202, 249)
            style = Paint.Style.FILL
        }

        private val centerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(240, 144, 202, 249)
            style = Paint.Style.FILL
        }

        fun setClicking(active: Boolean) {
            if (clicking != active) {
                clicking = active
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = (minOf(width, height) / 2f) - 6f

            if (clicking) {
                canvas.drawCircle(cx, cy, radius, fillClickPaint)
            }
            canvas.drawCircle(cx, cy, radius, outerDarkPaint)
            canvas.drawCircle(cx, cy, radius, outerLightPaint)
            canvas.drawCircle(cx, cy, 4.5f, centerDotPaint)
        }
    }

    companion object {
        private const val CURSOR_SIZE_DP = 32
        private const val AUTO_HIDE_DELAY_MS = 5000L
    }
}

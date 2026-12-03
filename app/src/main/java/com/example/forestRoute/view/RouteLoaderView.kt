package com.example.forestRoute.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

class RouteLoaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density

    private val green = 0xFF3D5C3A.toInt()

    // расходящиеся круги-«радар»
    private val paintRipple = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }

    // метка
    private val paintPin = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = green
    }

    private val paintPinHole = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    // тень под меткой
    private val paintShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x1E3D5C3A
    }

    private val pinPath = Path()

    private var cx = 0f
    private var pinBottomY = 0f // точка острия метки
    private val pinHeadR = 14f * density
    private val maxRippleR = 34f * density

    private var t = 0f // фаза анимации 0..1

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            t = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        pinBottomY = h * 0.72f // острие метки; ниже оставляем место под круги
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // три круга с фазами 0, 1/3, 2/3 — равномерный «радар»
        for (i in 0 until 3) {
            val phase = (t + i / 3f) % 1f
            val radius = pinHeadR * 0.6f + phase * maxRippleR
            paintRipple.color = green
            paintRipple.alpha = ((1f - phase) * 90).toInt()
            canvas.drawCircle(cx, pinBottomY, radius, paintRipple)
        }

        // тень на «земле», сжимается и растёт в такт покачиванию
        val bob = (Math.sin(t * 2 * Math.PI) * 5 * density).toFloat()
        val shadowR = pinHeadR * (0.9f + 0.1f * (-bob / (5f * density)))
        paintShadow.alpha = 60
        canvas.drawOval(cx - shadowR, pinBottomY - shadowR * 0.3f,
            cx + shadowR, pinBottomY + shadowR * 0.3f, paintShadow)

        // метка: круг-голова + острый хвост, покачивается вверх-вниз
        val headY = pinBottomY - pinHeadR * 2.2f + bob
        pinPath.reset()
        pinPath.moveTo(cx - pinHeadR * 0.62f, headY + pinHeadR * 0.55f)
        pinPath.quadTo(cx, headY + pinHeadR * 2.4f, cx, pinBottomY + bob)
        pinPath.quadTo(cx, headY + pinHeadR * 2.4f, cx + pinHeadR * 0.62f, headY + pinHeadR * 0.55f)
        canvas.drawCircle(cx, headY, pinHeadR, paintPin)
        canvas.drawPath(pinPath, paintPin)

        // белый «глазок» внутри метки
        canvas.drawCircle(cx, headY, pinHeadR * 0.38f, paintPinHole)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}

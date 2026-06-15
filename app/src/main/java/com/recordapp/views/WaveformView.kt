package com.recordapp.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class WaveformView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barCount = 32
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val barRects = Array(barCount) { RectF() }
    private val barHeights = FloatArray(barCount) { 0f }
    private val baseHeights = FloatArray(barCount)
    private var animator: ValueAnimator? = null
    private var isAnimating = false
    private var isStatic = false
    private var animTime = 0f
    var progress: Float = 0f

    init {
        val rng = Random(hashCode().toLong())
        for (i in 0 until barCount) {
            baseHeights[i] = 0.15f + rng.nextFloat() * 0.6f
            barHeights[i] = baseHeights[i]
        }
    }

    fun startAnimating() {
        isAnimating = true
        isStatic = false
        animTime = 0f
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            duration = 600
            addUpdateListener {
                animTime += 0.08f
                for (i in 0 until barCount) {
                    val phase = i.toFloat() / barCount * 4f
                    val wave = (sin(animTime + phase).toFloat() + 1f) * 0.3f + 0.2f
                    barHeights[i] = baseHeights[i] * wave
                }
                invalidate()
            }
            start()
        }
    }

    fun stopAnimating() {
        isAnimating = false
        isStatic = false
        animator?.cancel()
        for (i in 0 until barCount) barHeights[i] = baseHeights[i]
        invalidate()
    }

    fun showStatic(progress: Float = 0f) {
        isStatic = true
        isAnimating = false
        animator?.cancel()
        this.progress = progress
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat() - paddingLeft - paddingRight
        val h = height.toFloat() - paddingTop - paddingBottom
        val gap = dp(2.5f)
        val barW = (w - gap * (barCount - 1)) / barCount
        val centerY = paddingTop + h / 2f
        val maxH = h * 0.85f

        for (i in 0 until barCount) {
            val x = paddingLeft + i * (barW + gap)
            val barH: Float = when {
                isAnimating -> barHeights[i] * maxH
                isStatic -> baseHeights[i] * maxH
                else -> 0f
            }
            if (barH < 0.5f) continue

            paint.color = when {
                isStatic -> {
                    val barPos = i.toFloat() / barCount
                    if (barPos <= progress) Color.parseColor("#FF7C4DFF")
                    else Color.parseColor("#307C4DFF")
                }
                isAnimating -> Color.parseColor("#FF7C4DFF")
                else -> Color.parseColor("#307C4DFF")
            }

            val r = barRects[i]
            r.set(x, centerY - barH / 2f, x + barW, centerY + barH / 2f)
            canvas.drawRoundRect(r, barW / 2f, barW / 2f, paint)
        }
    }

    private fun dp(v: Float) = v * context.resources.displayMetrics.density
}

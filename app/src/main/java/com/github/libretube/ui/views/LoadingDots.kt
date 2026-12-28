package com.github.libretube.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
import com.github.libretube.R
import com.github.libretube.util.DotSpinner
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Biểu tượng tải GenTube: 9 chấm xếp vòng, chấm đậm chạy vòng theo chiều kim đồng hồ. */
class LoadingDots @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var dotColor = ContextCompat.getColor(context, R.color.loading_dots)
    private var head = 0
    private val defaultSize = (resources.displayMetrics.density * 40).toInt()

    private val animator = ValueAnimator.ofInt(0, DotSpinner.COUNT).apply {
        duration = STEP_MS * DotSpinner.COUNT
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            val next = (it.animatedValue as Int) % DotSpinner.COUNT
            if (next != head) {
                head = next
                invalidate()
            }
        }
    }

    init {
        context.withStyledAttributes(attrs, R.styleable.LoadingDots) {
            dotColor = getColor(R.styleable.LoadingDots_dotColor, dotColor)
        }
        contentDescription = context.getString(R.string.loading)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(defaultSize, widthMeasureSpec),
            resolveSize(defaultSize, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val size = min(width - paddingLeft - paddingRight, height - paddingTop - paddingBottom).toFloat()
        if (size <= 0f) return
        val cx = paddingLeft + (width - paddingLeft - paddingRight) / 2f
        val cy = paddingTop + (height - paddingTop - paddingBottom) / 2f
        val maxDot = size * DOT_RATIO
        val ring = size / 2f - maxDot
        val baseAlpha = android.graphics.Color.alpha(dotColor) / 255f
        for (i in 0 until DotSpinner.COUNT) {
            val style = DotSpinner.style(i, head)
            val angle = Math.toRadians(i * 360.0 / DotSpinner.COUNT - 90.0)
            paint.color = dotColor
            paint.alpha = (255 * baseAlpha * style.alpha).toInt()
            canvas.drawCircle(
                cx + ring * cos(angle).toFloat(),
                cy + ring * sin(angle).toFloat(),
                maxDot * style.scale,
                paint
            )
        }
    }

    private fun updateAnimation() {
        val shouldRun = isAttachedToWindow && isShown
        if (shouldRun && !animator.isStarted) animator.start()
        else if (!shouldRun && animator.isStarted) animator.cancel()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimation()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateAnimation()
    }

    companion object {
        private const val STEP_MS = 95L
        private const val DOT_RATIO = 0.125f
    }
}

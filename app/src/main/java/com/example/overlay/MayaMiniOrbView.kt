package com.example.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import com.example.R
import java.io.File
import kotlin.math.sin

enum class MiniOrbState {
    IDLE, LISTENING, THINKING, SPEAKING
}

class MayaMiniOrbView(context: Context) : View(context) {
    private var orbState: MiniOrbState = MiniOrbState.IDLE
    private var targetAmplitude: Float = 0f
    private var smoothAmplitude: Float = 0f
    private var spinAngle: Float = 0f
    private var avatarBitmap: Bitmap? = null

    private val clipPath = Path()
    private val imageMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val innerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val arcRect = RectF()

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { anim ->
            spinAngle = anim.animatedValue as Float
            smoothAmplitude += (targetAmplitude - smoothAmplitude) * 0.25f
            invalidate()
        }
    }

    init {
        loadAvatar(null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    fun setOrbState(state: MiniOrbState) {
        orbState = state
        if (state == MiniOrbState.IDLE) {
            targetAmplitude = 0f
        }
        invalidate()
    }

    fun setAmplitude(amp: Float) {
        targetAmplitude = amp.coerceIn(0f, 1f)
    }

    fun loadAvatar(customPath: String?) {
        val loaded = runCatching {
            if (!customPath.isNullOrBlank() && File(customPath).exists()) {
                BitmapFactory.decodeFile(customPath)
            } else {
                BitmapFactory.decodeResource(resources, R.drawable.img_maya_avatar_1796641096488)
            }
        }.getOrNull()
        avatarBitmap = loaded
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val minDim = minOf(width, height).toFloat()
        if (minDim <= 0f) return

        val accentColor = when (orbState) {
            MiniOrbState.IDLE -> Color.parseColor("#00F3FF")
            MiniOrbState.LISTENING -> Color.parseColor("#F59E0B")
            MiniOrbState.THINKING -> Color.parseColor("#2563EB")
            MiniOrbState.SPEAKING -> Color.parseColor("#10B981")
        }

        val secondaryColor = when (orbState) {
            MiniOrbState.LISTENING -> Color.parseColor("#00F3FF")
            MiniOrbState.SPEAKING -> Color.parseColor("#00F3FF")
            else -> Color.parseColor("#2563EB")
        }

        val idleBreath = (sin(Math.toRadians(spinAngle * 2.0)).toFloat() * 0.5f + 0.5f) * 0.04f
        val activePulse = smoothAmplitude * 0.14f
        val verticalBounce = if (orbState == MiniOrbState.SPEAKING || orbState == MiniOrbState.LISTENING) {
            -smoothAmplitude * (minDim * 0.05f)
        } else {
            0f
        }

        val drawCy = cy + verticalBounce
        val coreRadius = minDim * (0.31f + idleBreath + activePulse)

        // 1. Ambient Halo
        val haloRadius = minDim * (0.45f + activePulse * 0.4f)
        val haloAlpha = (70 + (smoothAmplitude * 120).toInt()).coerceIn(50, 200)
        haloPaint.shader = RadialGradient(
            cx,
            drawCy,
            haloRadius.coerceAtLeast(1f),
            intArrayOf(
                Color.argb(haloAlpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, drawCy, haloRadius, haloPaint)

        // 2. Rotating Cyber Ring Arcs
        val ringRadius = coreRadius + minDim * 0.06f
        arcRect.set(cx - ringRadius, drawCy - ringRadius, cx + ringRadius, drawCy + ringRadius)
        val speedMultiplier = when (orbState) {
            MiniOrbState.THINKING -> 3.2f
            MiniOrbState.SPEAKING -> 2.0f
            MiniOrbState.LISTENING -> 1.8f
            MiniOrbState.IDLE -> 1.0f
        }
        val effectiveAngle = (spinAngle * speedMultiplier) % 360f

        outerRingPaint.strokeWidth = minDim * 0.032f
        outerRingPaint.color = accentColor
        canvas.drawArc(arcRect, effectiveAngle, 130f, false, outerRingPaint)

        outerRingPaint.color = secondaryColor
        canvas.drawArc(arcRect, effectiveAngle + 185f, 115f, false, outerRingPaint)

        // 3. Circular Clipped Avatar Photo inside the Orb
        val bmp = avatarBitmap
        if (bmp != null && !bmp.isRecycled) {
            canvas.save()
            clipPath.reset()
            clipPath.addCircle(cx, drawCy, coreRadius, Path.Direction.CW)
            canvas.clipPath(clipPath)

            val scale = maxOf(
                (coreRadius * 2f) / bmp.width.toFloat(),
                (coreRadius * 2f) / bmp.height.toFloat()
            )
            imageMatrix.reset()
            imageMatrix.postScale(scale, scale)
            val dx = cx - (bmp.width * scale) / 2f
            val dy = drawCy - (bmp.height * scale) / 2f
            imageMatrix.postTranslate(dx, dy)
            canvas.drawBitmap(bmp, imageMatrix, bitmapPaint)
            canvas.restore()
        }

        // 4. Crisp Luminous Orb Rim
        innerBorderPaint.strokeWidth = minDim * 0.025f
        innerBorderPaint.color = accentColor
        canvas.drawCircle(cx, drawCy, coreRadius, innerBorderPaint)
    }
}

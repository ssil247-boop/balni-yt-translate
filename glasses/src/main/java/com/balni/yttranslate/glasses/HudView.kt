package com.balni.yttranslate.glasses

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.balni.yttranslate.shared.hud.HudAlign
import com.balni.yttranslate.shared.hud.HudLayoutEngine
import com.balni.yttranslate.shared.hud.HudShade

/**
 * 로키드 안경 HUD — 검정 바탕에 **#00FF66 단색 녹색** 계열 3단계(BRIGHT/NORMAL/DIM).
 * 좌표는 [HudLayoutEngine] 이 계산한 값을 그대로 그린다(폰 미리보기와 동일한 배치).
 *
 * 화면 위쪽 30% 안에만 감지 언어 뱃지 + 한국어 자막 1~2줄 + (옵션) 원문 작게를 그린다.
 * 중앙·하단은 투과형 안경 시야 확보를 위해 완전히 비운다.
 *
 * 터치: 한 번 탭 = 폰에 마지막 자막 다시 요청, 두 번 탭 = 앱 종료.
 */
class HudView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var state: HudState = HudState()
        set(value) {
            field = value
            invalidate()
        }

    var onSingleTap: (() -> Unit)? = null
    var onDoubleTap: (() -> Unit)? = null

    private val paints = HashMap<HudShade, Paint>()
    private val boldPaints = HashMap<HudShade, Paint>()
    private val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = HudShade.DIM.argb
        strokeWidth = 1f
        style = Paint.Style.STROKE
    }
    private val bgPaint = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            onSingleTap?.invoke()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            onDoubleTap?.invoke()
            return true
        }
    })

    private fun paintFor(shade: HudShade, bold: Boolean): Paint {
        val map = if (bold) boldPaints else paints
        return map.getOrPut(shade) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = shade.argb
                typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
                textSize = 24f
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val frame = HudLayoutEngine.build(
            subtitle = state.subtitle,
            width = width,
            height = height,
            notice = state.noticeForHud(),
            connected = state.btConnected
        )

        for (r in frame.rules) {
            rulePaint.color = r.shade.argb
            rulePaint.strokeWidth = r.strokeWidth
            canvas.drawLine(r.x1, r.y1, r.x2, r.y2, rulePaint)
        }
        for (t in frame.texts) {
            val paint = paintFor(t.shade, t.bold)
            paint.textSize = t.sizePx
            paint.textAlign = when (t.align) {
                HudAlign.LEFT -> Paint.Align.LEFT
                HudAlign.CENTER -> Paint.Align.CENTER
                HudAlign.RIGHT -> Paint.Align.RIGHT
            }
            canvas.drawText(t.text, t.x, t.baseline, paint)
        }

        // 종료 안내 문구만 화면 가운데에 잠깐 덮어 보여 준다(평소 자막은 상단에만)
        if (state.closingMessage.isNotBlank()) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
            val paint = paintFor(HudShade.BRIGHT, true).apply {
                textSize = minOf(width, height) * 0.07f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(state.closingMessage, width / 2f, height / 2f, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean =
        gestureDetector.onTouchEvent(event) || super.onTouchEvent(event)
}

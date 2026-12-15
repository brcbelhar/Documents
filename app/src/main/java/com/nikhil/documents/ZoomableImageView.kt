package com.nikhil.documents

import android.content.Context
import android.graphics.Matrix
import android.graphics.PointF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.abs

class ZoomableImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    private var matrix = Matrix()
    private var mode = NONE

    private var last = PointF()
    private var start = PointF()
    private var minScale = 1f
    private var maxScale = 5f
    private var m: FloatArray = FloatArray(9)

    private var viewWidth = 0
    private var viewHeight = 0
    private var saveScale = 1f
    private var origWidth = 0f
    private var origHeight = 0f

    private var mScaleDetector: ScaleGestureDetector
    private var mGestureDetector: GestureDetector

    companion object {
        const val NONE = 0
        const val DRAG = 1
        const val ZOOM = 2
    }

    init {
        super.setClickable(true)
        mScaleDetector = ScaleGestureDetector(context, ScaleListener())
        mGestureDetector = GestureDetector(context, GestureListener())
        matrix.setTranslate(1f, 1f)
        imageMatrix = matrix
        scaleType = ScaleType.MATRIX
    }

    fun resetZoom() {
        saveScale = 1f
        mode = NONE
        matrix.reset()
        if (viewWidth > 0 && viewHeight > 0 && drawable != null) {
            val bmWidth = drawable.intrinsicWidth.toFloat()
            val bmHeight = drawable.intrinsicHeight.toFloat()
            if (bmWidth > 0 && bmHeight > 0) {
                val scale: Float = if (viewWidth / bmWidth < viewHeight / bmHeight) viewWidth / bmWidth else viewHeight / bmHeight
                matrix.setScale(scale, scale)
                var redundantYSpace = viewHeight.toFloat() - scale * bmHeight
                var redundantXSpace = viewWidth.toFloat() - scale * bmWidth
                redundantYSpace /= 2f
                redundantXSpace /= 2f
                matrix.postTranslate(redundantXSpace, redundantYSpace)
                origWidth = viewWidth - 2 * redundantXSpace
                origHeight = viewHeight - 2 * redundantYSpace
            }
        }
        imageMatrix = matrix
        invalidate()
    }

    override fun setImageDrawable(drawable: android.graphics.drawable.Drawable?) {
        super.setImageDrawable(drawable)
        resetZoom()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        mScaleDetector.onTouchEvent(event)
        mGestureDetector.onTouchEvent(event)
        val curr = PointF(event.x, event.y)

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                last.set(curr)
                start.set(last)
                mode = DRAG
            }
            MotionEvent.ACTION_MOVE -> if (mode == DRAG) {
                val deltaX = curr.x - last.x
                val deltaY = curr.y - last.y
                val fixTransX = getFixDragTrans(deltaX, viewWidth.toFloat(), origWidth * saveScale)
                val fixTransY = getFixDragTrans(deltaY, viewHeight.toFloat(), origHeight * saveScale)
                matrix.postTranslate(fixTransX, fixTransY)
                fixTrans()
                last.set(curr.x, curr.y)
            }
            MotionEvent.ACTION_UP -> {
                mode = NONE
                val xDiff = abs(curr.x - start.x).toInt()
                val yDiff = abs(curr.y - start.y).toInt()
                if (xDiff < 3 && yDiff < 3) performClick()
            }
            MotionEvent.ACTION_POINTER_UP -> mode = NONE
        }

        imageMatrix = matrix
        invalidate()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            mode = ZOOM
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            var mScaleFactor = detector.scaleFactor
            val origScale = saveScale
            saveScale *= mScaleFactor
            if (saveScale > maxScale) {
                saveScale = maxScale
                mScaleFactor = maxScale / origScale
            } else if (saveScale < minScale) {
                saveScale = minScale
                mScaleFactor = minScale / origScale
            }

            if (origWidth * saveScale <= viewWidth || origHeight * saveScale <= viewHeight) {
                matrix.postScale(mScaleFactor, mScaleFactor, viewWidth / 2f, viewHeight / 2f)
            } else {
                matrix.postScale(mScaleFactor, mScaleFactor, detector.focusX, detector.focusY)
            }

            fixTrans()
            return true
        }
    }

    private inner class GestureListener : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            val targetScale = if (saveScale > 1f) 1f else 3f
            val mScaleFactor = targetScale / saveScale
            saveScale = targetScale

            matrix.postScale(mScaleFactor, mScaleFactor, e.x, e.y)
            fixTrans()
            return true
        }
    }

    private fun fixTrans() {
        matrix.getValues(m)
        val transX = m[Matrix.MTRANS_X]
        val transY = m[Matrix.MTRANS_Y]
        val fixTransX = getFixTrans(transX, viewWidth.toFloat(), origWidth * saveScale)
        val fixTransY = getFixTrans(transY, viewHeight.toFloat(), origHeight * saveScale)
        if (fixTransX != 0f || fixTransY != 0f) {
            matrix.postTranslate(fixTransX, fixTransY)
        }
        
        // Disallow ViewPager2 to intercept touch when zoomed in
        parent?.requestDisallowInterceptTouchEvent(saveScale > 1f)
        
        imageMatrix = matrix
        invalidate()
    }

    private fun getFixTrans(trans: Float, viewSize: Float, contentSize: Float): Float {
        if (contentSize <= viewSize) {
            // Center the image if it's smaller than the view
            val centerTrans = (viewSize - contentSize) / 2f
            return -trans + centerTrans
        }
        
        val minTrans = viewSize - contentSize
        val maxTrans = 0f

        if (trans < minTrans) return -trans + minTrans
        if (trans > maxTrans) return -trans + maxTrans
        return 0f
    }

    private fun getFixDragTrans(delta: Float, viewSize: Float, contentSize: Float): Float {
        return if (contentSize <= viewSize) 0f else delta
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        viewWidth = MeasureSpec.getSize(widthMeasureSpec)
        viewHeight = MeasureSpec.getSize(heightMeasureSpec)

        if (drawable == null || drawable.intrinsicWidth == 0 || drawable.intrinsicHeight == 0) return

        val bmWidth = drawable.intrinsicWidth.toFloat()
        val bmHeight = drawable.intrinsicHeight.toFloat()
        val scale: Float = if (viewWidth / bmWidth < viewHeight / bmHeight) viewWidth / bmWidth else viewHeight / bmHeight
        matrix.setScale(scale, scale)

        // Center the image
        var redundantYSpace = viewHeight.toFloat() - scale * bmHeight
        var redundantXSpace = viewWidth.toFloat() - scale * bmWidth
        redundantYSpace /= 2f
        redundantXSpace /= 2f
        matrix.postTranslate(redundantXSpace, redundantYSpace)
        origWidth = viewWidth - 2 * redundantXSpace
        origHeight = viewHeight - 2 * redundantYSpace
        imageMatrix = matrix
    }
}

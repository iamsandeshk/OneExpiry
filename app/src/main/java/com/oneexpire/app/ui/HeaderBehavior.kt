package com.oneexpire.app.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import com.google.android.material.appbar.AppBarLayout

/**
 * The One UI header, made to always finish opening or closing.
 *
 * After a quick swipe SESL leaves that to the fling, but a fling that runs out early left the header stuck
 * part way. Once a finger is up and the header has stopped, this sends it the way it was last moving.
 */
class HeaderBehavior(context: Context, attrs: AttributeSet?) : AppBarLayout.Behavior(context, attrs) {
    private var header: AppBarLayout? = null
    private var touching = false
    private var opening = false
    private var last = 0
    private val finish = Runnable {
        val bar = header ?: return@Runnable
        if (touching || !bar.isAttachedToWindow) return@Runnable
        val collapsed = bar.seslGetCollapsedHeight().toInt() - bar.height
        if (bar.top in collapsed + 1..-1) bar.setExpanded(opening, true)
    }

    private fun check() {
        val bar = header ?: return
        bar.removeCallbacks(finish)
        bar.postDelayed(finish, STOPPED_MS)
    }

    override fun onLayoutChild(parent: CoordinatorLayout, bar: AppBarLayout, layoutDirection: Int): Boolean {
        if (header !== bar) {
            header = bar
            last = bar.top
            bar.addOnOffsetChangedListener(AppBarLayout.OnOffsetChangedListener { _, offset ->
                if (offset != last) {
                    opening = offset > last
                    last = offset
                    check()
                }
            })
        }
        return super.onLayoutChild(parent, bar, layoutDirection)
    }

    override fun onInterceptTouchEvent(parent: CoordinatorLayout, child: AppBarLayout, ev: MotionEvent): Boolean {
        // A cancel here only means that the list took over the drag; the finger is still down.
        if (ev.actionMasked != MotionEvent.ACTION_CANCEL) track(ev)
        return super.onInterceptTouchEvent(parent, child, ev)
    }

    override fun onTouchEvent(parent: CoordinatorLayout, child: AppBarLayout, ev: MotionEvent): Boolean {
        track(ev)
        return super.onTouchEvent(parent, child, ev)
    }

    override fun onStartNestedScroll(
        parent: CoordinatorLayout, child: AppBarLayout, directTargetChild: View, target: View, nestedScrollAxes: Int, type: Int,
    ): Boolean {
        if (type == ViewCompat.TYPE_TOUCH) touching = true
        return super.onStartNestedScroll(parent, child, directTargetChild, target, nestedScrollAxes, type)
    }

    override fun onStopNestedScroll(coordinatorLayout: CoordinatorLayout, abl: AppBarLayout, target: View, type: Int) {
        super.onStopNestedScroll(coordinatorLayout, abl, target, type)
        // A list that is being dragged keeps the finger's release to itself.
        if (type == ViewCompat.TYPE_TOUCH) touching = false
        check()
    }

    private fun track(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> touching = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                check()
            }
        }
    }

    private companion object {
        /** Longer than a frame, so a header that is still moving is left alone. */
        const val STOPPED_MS = 60L
    }
}

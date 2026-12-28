package com.oneexpire.app.ui

import android.animation.AnimatorInflater
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.oneexpire.app.R

/** A pill of equal choices, exposed to accessibility services as radio buttons. */
class SegmentedControl @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    var onSelect: (Int) -> Unit = {}

    var selected: Int = -1
        set(value) {
            field = value
            for (i in 0 until childCount) getChildAt(i).isSelected = i == value
        }

    init {
        orientation = HORIZONTAL
        setBackgroundResource(R.drawable.bg_button_secondary)
        val pad = dp(4)
        setPadding(pad, pad, pad, pad)
    }

    fun setOptions(labels: List<CharSequence>) {
        removeAllViews()
        labels.forEachIndexed { index, label ->
            val view = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 15f
                minHeight = dp(40)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setBackgroundResource(R.drawable.bg_segment)
                stateListAnimator = AnimatorInflater.loadStateListAnimator(context, androidx.appcompat.R.animator.sesl_recoil_button_selector)
                setOnClickListener {
                    if (selected != index) {
                        selected = index
                        onSelect(index)
                    }
                }
                accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.className = RadioButton::class.java.name
                        info.isCheckable = true
                        info.isChecked = host.isSelected
                        info.isSelected = false
                    }
                }
            }
            addView(view, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        selected = selected
    }
}

fun View.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

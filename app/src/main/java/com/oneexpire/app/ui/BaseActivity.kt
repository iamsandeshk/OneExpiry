package com.oneexpire.app.ui

import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import com.oneexpire.app.data.Prefs
import com.oneexpire.app.data.Repository
import com.oneexpire.app.databinding.ViewAppBarBinding
import com.oneexpire.app.databinding.ViewToolbarBinding

abstract class BaseActivity : AppCompatActivity() {
    val repository by lazy { Repository(this) }
    val prefs by lazy { Prefs(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
    }

    /** One UI header with a back button. Sub-screens start collapsed. */
    protected fun setUpBar(bar: ViewAppBarBinding, tools: ViewToolbarBinding, title: CharSequence) {
        setSupportActionBar(tools.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setBarTitle(bar, tools, title)
        bar.appBar.setExpanded(false, false)
        tools.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
    }

    protected fun setBarTitle(bar: ViewAppBarBinding, tools: ViewToolbarBinding, title: CharSequence) {
        bar.collapsing.title = title
        tools.toolbar.title = title
        supportActionBar?.title = title
    }
}

/** Calls [block] with the system bar, cutout and (optionally) keyboard insets whenever they change. */
fun View.onInsets(ime: Boolean = false, block: (Insets) -> Unit) {
    val types = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
        if (ime) WindowInsetsCompat.Type.ime() else 0
    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        block(insets.getInsets(types))
        insets
    }
    doOnAttach { ViewCompat.requestApplyInsets(it) }
}

/** Lets the page scroll behind the system bar and [bottom], a row of floating buttons. */
fun NestedScrollView.floatOver(root: View, bottom: View) {
    seslSetFadingEdgeEnabled(true)
    seslSetAllowTopFadingEdgeWithoutEdgeToEdge(true)
    val gap = bottom.paddingBottom
    root.onInsets(ime = true) {
        // The keyboard is the only thing this tall; lift the whole page above it.
        val keyboard = if (it.bottom > dp(120)) it.bottom else 0
        val inset = it.bottom - keyboard
        root.updatePadding(left = it.left, top = it.top, right = it.right, bottom = keyboard)
        bottom.updatePadding(bottom = gap + inset)
        updatePadding(top = dp(8), bottom = dp(96) + inset)
    }
}

fun View.padForBars(bottom: Boolean = false) = onInsets {
    updatePadding(left = it.left, top = it.top, right = it.right, bottom = if (bottom) it.bottom else paddingBottom)
}

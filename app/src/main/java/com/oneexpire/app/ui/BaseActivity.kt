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
import com.oneexpire.app.data.Prefs
import com.oneexpire.app.data.Repository
import com.oneexpire.app.databinding.ViewAppBarBinding

abstract class BaseActivity : AppCompatActivity() {
    val repository by lazy { Repository(this) }
    val prefs by lazy { Prefs(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
    }

    /** One UI header with a back button. Sub-screens start collapsed. */
    protected fun setUpBar(bar: ViewAppBarBinding, title: CharSequence) {
        setSupportActionBar(bar.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setBarTitle(bar, title)
        bar.appBar.setExpanded(false, false)
        bar.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
    }

    protected fun setBarTitle(bar: ViewAppBarBinding, title: CharSequence) {
        bar.collapsing.title = title
        bar.toolbar.title = title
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

fun View.padForBars(bottom: Boolean = false) = onInsets {
    updatePadding(left = it.left, top = it.top, right = it.right, bottom = if (bottom) it.bottom else paddingBottom)
}

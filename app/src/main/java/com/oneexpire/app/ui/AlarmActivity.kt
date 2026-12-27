package com.oneexpire.app.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.addCallback
import androidx.core.view.isVisible
import com.oneexpire.app.App
import com.oneexpire.app.databinding.ActivityAlarmBinding
import com.oneexpire.app.reminders.Notifications
import com.oneexpire.app.reminders.ReminderReceiver
import kotlinx.coroutines.launch

/** Shown over the lock screen while a ringing alert is active. The notification makes the sound. */
class AlarmActivity : BaseActivity() {
    private lateinit var binding: ActivityAlarmBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < 27) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding = ActivityAlarmBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val pad = binding.root.dp(24)
        binding.root.onInsets { binding.root.setPadding(pad + it.left, it.top, pad + it.right, pad + it.bottom) }
        binding.stop.setOnClickListener { stop() }
        binding.snooze.setOnClickListener {
            val ids = ids()
            val app = application as App
            app.scope.launch { ReminderReceiver.snooze(app, ids, System.currentTimeMillis() + ReminderReceiver.HOUR_MS) }
            finish()
        }
        onBackPressedDispatcher.addCallback(this) { stop() }
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render()
    }

    private fun render() {
        binding.title.text = intent.getStringExtra(EXTRA_TITLE)
        binding.subtitle.text = intent.getStringExtra(EXTRA_TEXT)
        binding.snooze.isVisible = ids().isNotEmpty()
    }

    private fun ids() = intent.getLongArrayExtra(EXTRA_IDS) ?: LongArray(0)

    private fun stop() {
        Notifications.stopRinging(this)
        finish()
    }

    companion object {
        private const val EXTRA_IDS = "ids"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        fun intent(context: Context, ids: LongArray, title: String, text: String): Intent =
            Intent(context, AlarmActivity::class.java)
                .putExtra(EXTRA_IDS, ids).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}

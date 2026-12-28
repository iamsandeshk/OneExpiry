package com.oneexpire.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.picker.app.SeslDatePickerDialog
import com.oneexpire.app.R
import com.oneexpire.app.core.AlertPolicy
import com.oneexpire.app.core.ExpiryText
import com.oneexpire.app.core.Icons
import com.oneexpire.app.data.AlertStyle
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.data.Backup
import com.oneexpire.app.data.Category
import com.oneexpire.app.data.CheckHabit
import com.oneexpire.app.data.Item
import com.oneexpire.app.data.Photos
import com.oneexpire.app.data.Usage
import com.oneexpire.app.databinding.ActivityEditBinding
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Period

class EditItemActivity : BaseActivity() {
    private lateinit var binding: ActivityEditBinding
    private var categories: List<Category> = emptyList()

    /** What is on screen. [original] is the stored item, or the blank one when adding. */
    private lateinit var original: Item
    private lateinit var draft: Item
    private var hasDate = false
    private var alertTouched = false
    private var categoryTouched = false
    private var saved = false
    private var pendingPhoto: String? = null

    private val scan = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.takeIf { result.resultCode == RESULT_OK }?.let(::applyScan)
    }
    private val pickPhoto = registerForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) lifecycleScope.launch {
            val name = Photos.import(this@EditItemActivity, uri)
            if (name != null) addPhoto(name) else toast(R.string.error_photo)
        }
    }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        pendingPhoto?.let { if (ok) addPhoto(it) else Photos.delete(this, it) }
        pendingPhoto = null
    }
    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else toast(R.string.error_camera)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val id = intent.getLongExtra(EXTRA_ID, 0L)
        setUpBar(binding.bar, binding.tools, getString(if (id == 0L) R.string.add_item else R.string.edit_item))
        binding.tools.root.setNestedScrollView(binding.scroll)
        binding.scroll.floatOver(binding.root, binding.bottom)
        pendingPhoto = savedInstanceState?.getString(STATE_PENDING)
        lifecycleScope.launch {
            categories = repository.categories.all()
            val requested = intent.getLongExtra(EXTRA_CATEGORY, 0L)
            original = (if (id != 0L) repository.items.get(id) else null) ?: Item(
                name = "", categoryId = requested.takeIf { it != 0L } ?: AppDatabase.CAT_GROCERIES,
                expiryEpochDay = LocalDate.now().toEpochDay(),
                alertStyle = AlertPolicy.suggest(Usage.WEEKLY, prefs.checkHabit),
            )
            draft = original
            hasDate = original.id != 0L
            alertTouched = original.id != 0L
            categoryTouched = original.id != 0L || requested != 0L
            savedInstanceState?.getString(STATE_DRAFT)?.let { json ->
                draft = Backup.decode(json).first.single().copy(remindersFrom = original.remindersFrom)
                hasDate = savedInstanceState.getBoolean(STATE_HAS_DATE)
                alertTouched = savedInstanceState.getBoolean(STATE_ALERT)
                categoryTouched = savedInstanceState.getBoolean(STATE_CATEGORY)
            }
            // Everything beyond name, date and use has a sensible default, so new items start short.
            showMore(original.id != 0L || savedInstanceState?.getBoolean(STATE_MORE) == true)
            setUpFields()
            render()
        }
    }

    private fun showMore(open: Boolean) {
        binding.more.isVisible = !open
        binding.moreSection.isVisible = open
    }

    private fun setUpFields() = with(binding) {
        scan.setOnClickListener { this@EditItemActivity.scan.launch(Intent(this@EditItemActivity, ScanActivity::class.java)) }
        name.setText(draft.name)
        name.doAfterTextChanged { text ->
            draft = draft.copy(name = text.toString())
            name.error = null
            if (!categoryTouched) Icons.categoryFor(draft.name)?.let { suggestCategory(it) }
        }
        notes.setText(draft.notes)
        notes.doAfterTextChanged { draft = draft.copy(notes = it.toString()) }
        categoryRow.setOnClickListener { chooseCategory() }
        more.setOnClickListener {
            showMore(true)
            scroll.post { scroll.smoothScrollTo(0, moreSection.top) }
        }

        expiryRow.setOnClickListener {
            pickDate(if (hasDate) draft.expiry else LocalDate.now().plusWeeks(1)) { setExpiry(it) }
        }
        quick.removeAllViews()
        listOf(
            R.string.plus_week to Period.ofWeeks(1), R.string.plus_month to Period.ofMonths(1),
            R.string.plus_6_months to Period.ofMonths(6), R.string.plus_year to Period.ofYears(1),
            R.string.plus_2_years to Period.ofYears(2),
        ).forEach { (label, period) ->
            val chip = LayoutInflater.from(this@EditItemActivity).inflate(R.layout.view_chip, quick, false) as TextView
            chip.setText(label)
            chip.tag = period
            // A warranty runs from the day it was bought, so count from there when it is known.
            chip.setOnClickListener { setExpiry((draft.purchase ?: LocalDate.now()).plus(period)) }
            quick.addView(chip)
        }
        purchaseRow.setOnClickListener {
            pickDate(draft.purchase ?: LocalDate.now(), onClear = if (draft.purchase == null) null else {
                { draft = draft.copy(purchaseEpochDay = null); render() }
            }) { draft = draft.copy(purchaseEpochDay = it.toEpochDay()); render() }
        }

        usage.setOptions(listOf(R.string.usage_daily, R.string.usage_weekly, R.string.usage_rarely).map(::getString))
        usage.onSelect = {
            draft = draft.copy(usage = Usage.entries[it])
            if (!alertTouched) draft = draft.copy(alertStyle = AlertPolicy.suggest(draft.usage, prefs.checkHabit))
            render()
        }
        alert.setOptions(listOf(R.string.alert_standard, R.string.alert_priority, R.string.alert_ring).map(::getString))
        alert.onSelect = {
            alertTouched = true
            draft = draft.copy(alertStyle = AlertStyle.entries[it])
            render()
        }
        cancel.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        save.setOnClickListener { save() }
        onBackPressedDispatcher.addCallback(this@EditItemActivity) { confirmDiscard() }
        Unit
    }

    private fun render() = with(binding) {
        val category = categories.firstOrNull { it.id == draft.categoryId }
        categoryValue.text = category?.name
        categoryIcon.setImageResource(Icons.forCategory(category))
        expiryValue.text = if (hasDate) ExpiryText.date(draft.expiry) else getString(R.string.set_date)
        expiryValue.setTextColor(purchaseValue.textColors)
        for (i in 0 until quick.childCount) {
            val chip = quick.getChildAt(i)
            chip.isSelected = hasDate && draft.expiry == (draft.purchase ?: LocalDate.now()).plus(chip.tag as Period)
        }
        purchaseValue.text = draft.purchase?.let(ExpiryText::date) ?: getString(R.string.optional)
        usage.selected = draft.usage.ordinal
        alert.selected = draft.alertStyle.ordinal
        usageHint.isVisible = !alertTouched
        val byUsage = AlertPolicy.suggest(draft.usage, CheckHabit.DAILY)
        usageHint.setText(
            when {
                draft.alertStyle > byUsage && prefs.checkHabit == CheckHabit.RARELY -> R.string.usage_hint_habit
                draft.alertStyle == AlertStyle.RING -> R.string.usage_hint_daily
                draft.alertStyle == AlertStyle.PRIORITY -> R.string.usage_hint_weekly
                else -> R.string.usage_hint_rarely
            },
        )
        usage.updateBottomGap(alertTouched)
        alertHint.setText(
            when (draft.alertStyle) {
                AlertStyle.STANDARD -> R.string.alert_hint_standard
                AlertStyle.PRIORITY -> R.string.alert_hint_priority
                AlertStyle.RING -> R.string.alert_hint_ring
            },
        )
        photos.showPhotos(draft.photos, ::choosePhotoSource, ::photoOptions)
    }

    /** Keeps the card padded when the hint below the control is hidden. */
    private fun SegmentedControl.updateBottomGap(gap: Boolean) {
        val params = layoutParams as android.widget.LinearLayout.LayoutParams
        params.bottomMargin = if (gap) dp(16) else 0
        layoutParams = params
    }

    private fun suggestCategory(id: Long) {
        if (categories.any { it.id == id } && draft.categoryId != id) {
            draft = draft.copy(categoryId = id)
            render()
        }
    }

    private fun setExpiry(date: LocalDate) {
        hasDate = true
        draft = draft.copy(expiryEpochDay = date.toEpochDay())
        render()
    }

    private fun applyScan(data: Intent) {
        val name = data.getStringExtra(ScanActivity.EXTRA_NAME)
        val category = data.getLongExtra(ScanActivity.EXTRA_CATEGORY, 0L)
        data.getStringExtra(ScanActivity.EXTRA_PHOTO)?.let { draft = draft.copy(photos = draft.photos + it) }
        // Never overwrite something the user already typed or chose.
        if (!categoryTouched && category != 0L) suggestCategory(category)
        if (name != null && draft.name.isBlank()) binding.name.setText(name)
        binding.scanSummary.setText(R.string.scan_card_done)
        setExpiry(LocalDate.ofEpochDay(data.getLongExtra(ScanActivity.EXTRA_EXPIRY, 0L)))
    }

    private fun chooseCategory() {
        AlertDialog.Builder(this)
            .setTitle(R.string.category)
            .setSingleChoiceItems(
                categories.map { it.name }.toTypedArray(), categories.indexOfFirst { it.id == draft.categoryId },
            ) { dialog, which ->
                categoryTouched = true
                draft = draft.copy(categoryId = categories[which].id)
                render()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun pickDate(initial: LocalDate, onClear: (() -> Unit)? = null, onPick: (LocalDate) -> Unit) =
        showDatePicker(this, initial, onClear, onPick)

    // Photos

    private fun choosePhotoSource() {
        AlertDialog.Builder(this)
            .setTitle(R.string.add_photo)
            .setItems(arrayOf(getString(R.string.take_photo), getString(R.string.choose_photo))) { _, which ->
                if (which == 1) {
                    pickPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    launchCamera()
                } else {
                    // Declaring CAMERA means the system camera app needs it granted too.
                    askCamera.launch(Manifest.permission.CAMERA)
                }
            }
            .show()
    }

    private fun launchCamera() {
        val name = Photos.newName()
        pendingPhoto = name
        try {
            takePhoto.launch(Photos.uri(this, name))
        } catch (_: android.content.ActivityNotFoundException) {
            pendingPhoto = null
            toast(R.string.error_camera)
        }
    }

    private fun addPhoto(name: String) {
        // After process death the result can arrive before the draft is loaded.
        if (!::draft.isInitialized) {
            lifecycleScope.launch { binding.root.post { addPhoto(name) } }
            return
        }
        draft = draft.copy(photos = draft.photos + name)
        render()
    }

    private fun photoOptions(name: String) {
        AlertDialog.Builder(this)
            .setItems(arrayOf(getString(R.string.open_photo), getString(R.string.remove))) { _, which ->
                if (which == 0) openPhoto(name) else {
                    if (name !in original.photos) Photos.delete(this, name)
                    draft = draft.copy(photos = draft.photos - name)
                    render()
                }
            }
            .show()
    }

    // Leaving

    private fun save() {
        val name = draft.name.trim()
        if (name.isEmpty()) {
            binding.name.error = getString(R.string.error_name)
            binding.name.requestFocus()
            binding.scroll.smoothScrollTo(0, 0)
            return
        }
        if (!hasDate) {
            binding.expiryValue.setText(R.string.error_date)
            binding.expiryValue.setTextColor(getColor(R.color.urgent))
            binding.expiryValue.announceForAccessibility(getString(R.string.error_date))
            binding.scroll.smoothScrollTo(0, 0)
            return
        }
        binding.save.isEnabled = false
        lifecycleScope.launch {
            repository.save(draft.copy(name = name, notes = draft.notes.trim()))
            saved = true
            finish()
        }
    }

    private fun confirmDiscard() {
        if (draft == original) return finish()
        AlertDialog.Builder(this)
            .setTitle(R.string.discard_title)
            .setPositiveButton(R.string.discard) { _, _ ->
                (draft.photos - original.photos.toSet()).forEach { Photos.delete(this, it) }
                finish()
            }
            .setNegativeButton(R.string.keep_editing, null)
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING, pendingPhoto)
        if (::draft.isInitialized && !saved) {
            outState.putString(STATE_DRAFT, Backup.encode(listOf(draft), categories))
            outState.putBoolean(STATE_MORE, binding.moreSection.isVisible)
            outState.putBoolean(STATE_HAS_DATE, hasDate)
            outState.putBoolean(STATE_ALERT, alertTouched)
            outState.putBoolean(STATE_CATEGORY, categoryTouched)
        }
    }

    private fun toast(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_CATEGORY = "category"
        private const val STATE_DRAFT = "draft"
        private const val STATE_MORE = "more"
        private const val STATE_HAS_DATE = "has_date"
        private const val STATE_ALERT = "alert_touched"
        private const val STATE_CATEGORY = "category_touched"
        private const val STATE_PENDING = "pending_photo"

        fun intent(context: Context, id: Long = 0L, categoryId: Long = 0L) =
            Intent(context, EditItemActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_CATEGORY, categoryId)
    }
}

fun showDatePicker(context: Context, initial: LocalDate, onClear: (() -> Unit)? = null, onPick: (LocalDate) -> Unit) {
    val dialog = SeslDatePickerDialog(
        context, { _, year, month, day -> onPick(LocalDate.of(year, month + 1, day)) },
        initial.year, initial.monthValue - 1, initial.dayOfMonth,
    )
    if (onClear != null) {
        dialog.setButton(AlertDialog.BUTTON_NEUTRAL, context.getString(R.string.remove)) { _, _ -> onClear() }
    }
    dialog.show()
}

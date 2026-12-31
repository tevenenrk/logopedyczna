package pl.logopedyczna.miny.calibration

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import pl.logopedyczna.miny.R
import pl.logopedyczna.miny.detect.AnalyzedFrame
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Panel, w którym dorosły sam wybiera osobę i minę i robi dowolnie dużo zdjęć.
 * Apka nie sprawdza, czy mina się udała: te zdjęcia mają ją dopiero nauczyć, jak miny wyglądają.
 */
class CalibrationScreen(
    private val activity: Activity,
    private val store: CalibrationStore,
    /** Wybrano minę, trzeba pokazać jej rysunek. */
    private val onPose: (Pose) -> Unit,
    private val onClose: () -> Unit,
) {
    private val saver = PackageSaver(activity)
    private val panel: View = activity.findViewById(R.id.calib_panel)
    private val people: Spinner = panel.findViewById(R.id.calib_person)
    private val scroll: HorizontalScrollView = panel.findViewById(R.id.calib_scroll)
    private val chips: LinearLayout = panel.findViewById(R.id.calib_poses)
    private val hint: TextView = panel.findViewById(R.id.calib_hint)
    private val undo: Button = panel.findViewById(R.id.calib_undo)
    private val save: Button = panel.findViewById(R.id.calib_save)
    private val shoot: Button = panel.findViewById(R.id.calib_shoot)
    private val remove: View = panel.findViewById(R.id.calib_remove)
    private val countdown: TextView = activity.findViewById(R.id.countdown)

    private var person = store.people.lastOrNull() ?: 1
    private var pose = Pose.NEUTRAL
    private var burst: Burst? = null
    private var saving = false
    private var dialog: Dialog? = null

    /** Ostatnia seria, którą można cofnąć. */
    private var last = emptyList<File>()

    init {
        for (p in Pose.entries) chips.addView(chip(p))
        shoot.setOnClickListener { burst = Burst(); last = emptyList(); refresh() }
        undo.setOnClickListener { store.delete(last); last = emptyList(); refresh() }
        save.setOnClickListener { savePackage() }
        remove.setOnClickListener { askToRemove() }
        panel.findViewById<View>(R.id.calib_close).setOnClickListener { close() }
        panel.visibility = View.VISIBLE
        showPeople()
        select(pose)
        if (store.people.isEmpty()) dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.calibration)
            .setMessage(R.string.calib_intro)
            .setPositiveButton(R.string.calib_start, null)
            .show()
    }

    fun onFrame(frame: AnalyzedFrame, dt: Long) {
        val b = burst ?: return
        if (b.onFrame(dt)) {
            try {
                last = last + store.save(person, pose, frame)
            } catch (e: IOException) {
                Log.e(TAG, "Nie udało się zapisać zdjęcia", e)
                Toast.makeText(activity, R.string.calib_photo_error, Toast.LENGTH_LONG).show()
                burst = null
            }
            if (b.finished) burst = null
            refresh()
        } else {
            showCountdown()
        }
    }

    fun dismiss() { dialog?.dismiss() }

    private fun close() {
        burst = null
        dismiss()
        chips.removeAllViews()
        countdown.visibility = View.GONE
        panel.visibility = View.GONE
        onClose()
    }

    private fun select(p: Pose) {
        pose = p
        last = emptyList()
        onPose(p)
        refresh()
        val chip = chips.getChildAt(p.ordinal)
        scroll.post { scroll.smoothScrollTo(chip.left - (scroll.width - chip.width) / 2, 0) }
    }

    private fun refresh() {
        val shooting = burst != null
        showCountdown()
        hint.text = if (shooting) activity.getString(R.string.calib_hold) else pose.hint
        for (p in Pose.entries) (chips.getChildAt(p.ordinal) as TextView).apply {
            val count = store.photos(person, p).size
            text = if (count == 0) p.title else activity.getString(R.string.calib_pose_count, p.title, count)
            isSelected = p == pose
            setTextColor(activity.getColor(if (isSelected) android.R.color.white else R.color.navy))
            (background as GradientDrawable).setColor(
                when { isSelected -> activity.getColor(R.color.navy); count > 0 -> DONE; else -> EMPTY },
            )
            isEnabled = !shooting
        }
        val hasPhotos = store.people.isNotEmpty()
        shoot.isEnabled = !shooting
        undo.isEnabled = !shooting && !saving && last.isNotEmpty()
        save.isEnabled = !shooting && !saving && hasPhotos
        save.setText(if (saving) R.string.calib_saving else R.string.calib_save)
        people.isEnabled = !shooting
        remove.visibility = if (!shooting && !saving && person in store.people) View.VISIBLE else View.INVISIBLE
    }

    private fun showCountdown() {
        val left = burst?.secondsLeft
        countdown.visibility = if (left == null) View.GONE else View.VISIBLE
        if (left != null) countdown.text = if (left == 0) "★" else left.toString()
    }

    private fun showPeople() {
        // Nowa osoba trafia na listę od razu, choć nie ma jeszcze zdjęć.
        val numbers = (store.people + person).distinct().sorted()
        val labels = numbers.map { name(it) } + activity.getString(R.string.calib_new_person)
        val current = numbers.indexOf(person)
        people.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, labels)
        people.setSelection(current, false)
        people.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) {
                if (position == current) return
                person = numbers.getOrNull(position) ?: (numbers.last() + 1)
                showPeople()
                select(Pose.NEUTRAL)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun name(person: Int) = activity.getString(R.string.calib_person, person)

    private fun askToRemove() {
        dialog = AlertDialog.Builder(activity)
            .setMessage(activity.getString(R.string.calib_remove_question, name(person)))
            .setPositiveButton(R.string.remove) { _, _ ->
                store.remove(person)
                saver.clear() // gotowy pakiet zawiera też te zdjęcia
                person = store.people.lastOrNull() ?: 1
                showPeople()
                select(Pose.NEUTRAL)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun savePackage() {
        saving = true
        refresh()
        thread(name = "pakiet") {
            val saved = try {
                saver.save(store)
            } catch (e: Exception) { // MediaStore zgłasza też wyjątki inne niż IOException
                Log.e(TAG, "Nie udało się zapisać pakietu", e)
                null
            }
            activity.runOnUiThread {
                saving = false
                if (activity.isDestroyed || panel.visibility != View.VISIBLE) return@runOnUiThread
                refresh()
                if (saved == null) Toast.makeText(activity, R.string.calib_export_error, Toast.LENGTH_LONG).show()
                else showSaved(saved)
            }
        }
    }

    private fun showSaved(saved: PackageSaver.Saved) {
        val list = saved.files.joinToString("\n") {
            activity.getString(R.string.calib_file, it.name, String.format(Locale.getDefault(), "%.1f", it.length() / 1_000_000.0))
        }
        val message = when {
            !saved.inDownloads -> activity.getString(R.string.calib_only_send, list)
            saved.files.size == 1 -> activity.getString(R.string.calib_saved_one, PackageSaver.FOLDER, list)
            else -> activity.getString(R.string.calib_saved_many, PackageSaver.FOLDER, list)
        }
        dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.calib_ready)
            .setMessage(message)
            .setPositiveButton(R.string.calib_send) { _, _ ->
                activity.startActivity(Intent.createChooser(saver.sendIntent(saved.files), activity.getString(R.string.calib_save)))
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun chip(p: Pose): View {
        val dp = activity.resources.displayMetrics.density
        return TextView(activity).apply {
            gravity = Gravity.CENTER
            textSize = 14f
            setPadding((14 * dp).toInt(), 0, (14 * dp).toInt(), 0)
            background = GradientDrawable().apply { cornerRadius = 24 * dp }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (48 * dp).toInt())
                .apply { marginEnd = (8 * dp).toInt() }
            setOnClickListener { select(p) }
        }
    }

    private companion object {
        const val TAG = "SmieszneMiny"
        const val EMPTY = 0xFFE4E8F2.toInt()
        const val DONE = 0xFFBFE9CF.toInt()
    }
}

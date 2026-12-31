package pl.logopedyczna.miny.ui

import android.app.AlertDialog
import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import pl.logopedyczna.miny.Exercise
import pl.logopedyczna.miny.ExerciseSession
import pl.logopedyczna.miny.LevelKind
import pl.logopedyczna.miny.R
import pl.logopedyczna.miny.Settings
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Ustawienia dla rodzica lub logopedy. Paski na żywo pokazują, jak mocno aplikacja widzi daną minę. */
class SettingsDialog(
    context: Context,
    settings: Settings,
    onChange: () -> Unit,
    onRecalibrate: () -> Unit,
    /** Wybrano, dodano albo usunięto osobę. */
    onPersonChanged: () -> Unit,
    onTeach: () -> Unit,
    onCalibration: () -> Unit,
    onClose: () -> Unit,
) {
    private val live = ArrayList<ProgressBar>()
    private val dialog: AlertDialog

    init {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_settings, null)
        setUpPerson(context, view, settings, onPersonChanged, onTeach)
        val repsLabel = view.findViewById<TextView>(R.id.reps_label)
        fun showReps() { repsLabel.text = context.getString(R.string.reps, settings.reps) }
        showReps()
        view.findViewById<SeekBar>(R.id.reps).apply {
            max = MAX_REPS - 1
            progress = settings.reps - 1
            onMoved { settings.reps = it + 1; showReps(); onChange() }
        }
        val rows = view.findViewById<ViewGroup>(R.id.exercises)
        for (e in Exercise.entries) {
            val row = LayoutInflater.from(context).inflate(R.layout.row_sensitivity, rows, false)
            row.findViewById<CheckBox>(R.id.name).apply {
                text = e.title
                isChecked = settings.isEnabled(e)
                setOnCheckedChangeListener { box, on ->
                    if (!on && Exercise.entries.none { it != e && settings.isEnabled(it) }) {
                        box.isChecked = true // jedno ćwiczenie musi zostać
                    } else {
                        settings.setEnabled(e, on)
                        onChange()
                    }
                }
            }
            val percent = (settings.level(e) * 100).roundToInt()
            row.findViewById<TextView>(R.id.level).text = when (settings.levelKind(e)) {
                LevelKind.STANDARD -> context.getString(R.string.level_standard)
                LevelKind.EASY_START -> context.getString(R.string.level_easy, percent)
                LevelKind.LEARNED -> context.getString(R.string.level_learned, percent)
            }
            row.findViewById<SeekBar>(R.id.sensitivity).apply {
                contentDescription = context.getString(R.string.sensitivity_of, e.title)
                max = 100
                progress = (50 + 50 * ln(settings.sensitivity(e)) / ln(2f)).roundToInt()
                onMoved { settings.setSensitivity(e, 2f.pow((it - 50) / 50f)); onChange() }
            }
            live += row.findViewById<ProgressBar>(R.id.live)
            rows.addView(row)
        }
        view.findViewById<Button>(R.id.calibration).setOnClickListener { dialog.dismiss(); onCalibration() }
        dialog = AlertDialog.Builder(context)
            .setTitle(R.string.settings)
            .setView(view)
            .setPositiveButton(R.string.done, null)
            .setNeutralButton(R.string.recalibrate) { _, _ -> onRecalibrate() }
            .setOnDismissListener { onClose() }
            .create()
    }

    private fun setUpPerson(context: Context, view: View, settings: Settings, onChanged: () -> Unit, onTeach: () -> Unit) {
        val people = settings.profiles
        val active = settings.active
        val labels = listOf(context.getString(R.string.no_profile)) + people.map { it.name } + context.getString(R.string.add_person)
        val current = if (active == null) 0 else people.indexOf(active) + 1
        view.findViewById<Spinner>(R.id.person).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, labels)
            setSelection(current, false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) {
                    when (position) {
                        current -> return
                        labels.lastIndex -> {
                            setSelection(current, false)
                            askForName(context) { settings.addProfile(it); onChanged() }
                        }
                        else -> { settings.active = people.getOrNull(position - 1); onChanged() }
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }
        view.findViewById<TextView>(R.id.person_help).setText(if (active == null) R.string.no_profile_help else R.string.profile_help)
        view.findViewById<Button>(R.id.teach).apply {
            text = if (active == null) context.getString(R.string.add_person) else context.getString(R.string.teach, active.name)
            setOnClickListener {
                if (active == null) askForName(context) { settings.addProfile(it); onChanged() }
                else { dialog.dismiss(); onTeach() }
            }
        }
        view.findViewById<Button>(R.id.remove_person).apply {
            visibility = if (active == null) View.GONE else View.VISIBLE
            setOnClickListener {
                AlertDialog.Builder(context)
                    .setMessage(context.getString(R.string.remove_question, active!!.name))
                    .setPositiveButton(R.string.remove) { _, _ -> settings.removeProfile(active); onChanged() }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }

    private fun askForName(context: Context, onName: (String) -> Unit) {
        val input = EditText(context).apply {
            setHint(R.string.person_name)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            filters = arrayOf(InputFilter.LengthFilter(20))
            isSingleLine = true
        }
        val margin = (24 * context.resources.displayMetrics.density).toInt()
        AlertDialog.Builder(context)
            .setTitle(R.string.who)
            .setView(FrameLayout(context).apply { setPadding(margin, margin / 2, margin, 0); addView(input) })
            .setPositiveButton(R.string.add) { _, _ -> input.text.toString().trim().let { if (it.isNotEmpty()) onName(it) } }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun show() = dialog.show()

    fun dismiss() = dialog.dismiss()

    /** Pełny pasek oznacza minę zaliczoną. */
    fun showScores(scores: FloatArray?) = live.forEachIndexed { i, bar ->
        bar.progress = (100 * (scores?.get(i) ?: 0f) / ExerciseSession.ACCEPT).roundToInt()
    }

    private fun SeekBar.onMoved(action: (Int) -> Unit) = setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
            if (fromUser) action(value)
        }
        override fun onStartTrackingTouch(bar: SeekBar) = Unit
        override fun onStopTrackingTouch(bar: SeekBar) = Unit
    })

    private companion object {
        const val MAX_REPS = 10
    }
}

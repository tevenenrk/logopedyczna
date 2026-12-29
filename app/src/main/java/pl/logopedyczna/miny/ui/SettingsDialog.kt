package pl.logopedyczna.miny.ui

import android.app.AlertDialog
import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import pl.logopedyczna.miny.Exercise
import pl.logopedyczna.miny.ExerciseSession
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
    onClose: () -> Unit,
) {
    private val live = ArrayList<ProgressBar>()
    private val dialog: AlertDialog

    init {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_settings, null)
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
            row.findViewById<TextView>(R.id.name).text = e.title
            row.findViewById<SeekBar>(R.id.sensitivity).apply {
                contentDescription = context.getString(R.string.sensitivity_of, e.title)
                max = 100
                progress = (50 + 50 * ln(settings.sensitivity(e)) / ln(2f)).roundToInt()
                onMoved { settings.setSensitivity(e, 2f.pow((it - 50) / 50f)); onChange() }
            }
            live += row.findViewById<ProgressBar>(R.id.live)
            rows.addView(row)
        }
        dialog = AlertDialog.Builder(context)
            .setTitle(R.string.settings)
            .setView(view)
            .setPositiveButton(R.string.done, null)
            .setNeutralButton(R.string.recalibrate) { _, _ -> onRecalibrate() }
            .setOnDismissListener { onClose() }
            .create()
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

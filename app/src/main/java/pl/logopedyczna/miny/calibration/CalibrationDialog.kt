package pl.logopedyczna.miny.calibration

import android.app.AlertDialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import pl.logopedyczna.miny.R
import kotlin.math.ceil

/** Lista osób z kalibracji oraz wysyłanie i usuwanie ich zdjęć. */
class CalibrationDialog(
    private val context: Context,
    private val store: CalibrationStore,
    private val onStart: (person: Int) -> Unit,
    private val onSend: () -> Unit,
    private val onSave: () -> Unit,
    /** Usunięto zdjęcia, więc gotowy pakiet też trzeba skasować. */
    private val onRemoved: () -> Unit,
) {
    private val view = LayoutInflater.from(context).inflate(R.layout.dialog_calibration, null)
    private val dialog = AlertDialog.Builder(context)
        .setTitle(R.string.calibration)
        .setView(view)
        .setPositiveButton(R.string.close, null)
        .create()

    init {
        view.findViewById<Button>(R.id.calib_new).setOnClickListener { dialog.dismiss(); onStart(store.newPerson()) }
        view.findViewById<Button>(R.id.calib_send).setOnClickListener { onSend() }
        view.findViewById<Button>(R.id.calib_save).setOnClickListener { onSave() }
        view.findViewById<Button>(R.id.calib_remove_all).setOnClickListener {
            confirm(context.getString(R.string.calib_remove_all_question)) { store.removeAll() }
        }
        refresh()
    }

    fun show() = dialog.show()

    fun dismiss() = dialog.dismiss()

    private fun refresh() {
        val people = store.people
        val rows = view.findViewById<ViewGroup>(R.id.calib_people)
        rows.removeAllViews()
        for (person in people) {
            val row = LayoutInflater.from(context).inflate(R.layout.row_calibration, rows, false)
            val missing = store.missing(person).size
            row.findViewById<TextView>(R.id.calib_person).text =
                context.getString(R.string.calib_person_state, person, Pose.entries.size - missing, Pose.entries.size)
            row.findViewById<Button>(R.id.calib_continue).apply {
                visibility = if (missing > 0) View.VISIBLE else View.GONE
                contentDescription = context.getString(R.string.calib_continue_person, person)
                setOnClickListener { dialog.dismiss(); onStart(person) }
            }
            row.findViewById<Button>(R.id.calib_remove).apply {
                contentDescription = context.getString(R.string.calib_remove_person, person)
                setOnClickListener { confirm(context.getString(R.string.calib_remove_question, person)) { store.remove(person) } }
            }
            rows.addView(row)
        }
        view.findViewById<View>(R.id.calib_package).visibility = if (people.isEmpty()) View.GONE else View.VISIBLE
        view.findViewById<TextView>(R.id.calib_size).text =
            context.getString(R.string.calib_size, ceil(store.bytes() / 1_000_000.0).toInt())
    }

    private fun confirm(question: String, action: () -> Unit) {
        AlertDialog.Builder(context)
            .setMessage(question)
            .setPositiveButton(R.string.remove) { _, _ -> action(); onRemoved(); refresh() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}

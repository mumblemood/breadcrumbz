package de.breadcrumbz.app.ui.trips

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import java.util.Calendar

/** Erst Datum, dann Uhrzeit wählen – vorbelegt mit [current] (sonst jetzt). */
internal fun pickDateTime(context: Context, current: Long?, onPicked: (Long) -> Unit) {
    val chosen = Calendar.getInstance().apply {
        timeInMillis = current ?: System.currentTimeMillis()
    }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            chosen.set(year, month, day)
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    chosen.set(Calendar.HOUR_OF_DAY, hour)
                    chosen.set(Calendar.MINUTE, minute)
                    onPicked(chosen.timeInMillis)
                },
                chosen.get(Calendar.HOUR_OF_DAY),
                chosen.get(Calendar.MINUTE),
                true,
            ).show()
        },
        chosen.get(Calendar.YEAR),
        chosen.get(Calendar.MONTH),
        chosen.get(Calendar.DAY_OF_MONTH),
    ).show()
}

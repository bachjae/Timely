package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.Slate600
import com.example.ui.theme.Slate900
import java.util.Locale

/**
 * A time picker that accepts *any* hour and minute.
 *
 * Material3 1.3 ships [TimePicker] but not a dialog to host it, so this supplies the frame: a dial
 * for coarse picking and a keyboard entry mode for the specific times a dial makes fiddly (7:35,
 * 4:45). Used by both the task editor and the working-hours setup step, which previously offered
 * four fixed chips each.
 *
 * @param initialMinutes minutes from midnight, 0..1439.
 * @param onConfirm receives the chosen time, also as minutes from midnight.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeWheelDialog(
    title: String,
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val safeInitial = initialMinutes.coerceIn(0, 1439)
    val state = rememberTimePickerState(
        initialHour = safeInitial / 60,
        initialMinute = safeInitial % 60,
        is24Hour = false
    )
    var keyboardEntry by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Slate900,
                    modifier = Modifier.padding(bottom = 20.dp)
                )

                if (keyboardEntry) {
                    TimeInput(
                        state = state,
                        colors = TimePickerDefaults.colors(selectorColor = AccentIndigo)
                    )
                } else {
                    TimePicker(
                        state = state,
                        colors = TimePickerDefaults.colors(selectorColor = AccentIndigo)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = { keyboardEntry = !keyboardEntry }) {
                        Text(
                            text = if (keyboardEntry) "Use dial" else "Type a time",
                            color = Slate600,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text("Cancel", color = Slate600)
                        }
                        TextButton(
                            onClick = { onConfirm(state.hour * 60 + state.minute) },
                            modifier = Modifier.testTag("btn_time_picker_confirm")
                        ) {
                            Text(
                                text = "Set",
                                color = AccentIndigo,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Formats minutes from midnight as "7:35 AM". Wraps past midnight rather than overflowing. */
fun formatClockTime(totalMinutes: Int): String {
    val normalized = ((totalMinutes % 1440) + 1440) % 1440
    val hours24 = normalized / 60
    val mins = normalized % 60
    val hours12 = if (hours24 % 12 == 0) 12 else hours24 % 12
    val suffix = if (hours24 >= 12) "PM" else "AM"
    return String.format(Locale.getDefault(), "%d:%02d %s", hours12, mins, suffix)
}

/** Formats a duration in minutes as "45 min", "1 hr", or "1 hr 30 min". */
fun formatDuration(minutes: Int): String {
    if (minutes < 60) return "$minutes min"
    val hours = minutes / 60
    val mins = minutes % 60
    return if (mins == 0) "$hours hr" else "$hours hr $mins min"
}

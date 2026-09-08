package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DayTemplateEntity
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900

/**
 * Saved days: capture the one on screen, or lay a saved one down.
 *
 * A full-screen overlay in the ordinary composition rather than a `Dialog`, for the same reason
 * the task editor is: a Dialog window is sized to its content, so a list that grows past the
 * screen measures against constraints larger than the display and runs off the bottom.
 */
@Composable
fun DayTemplateSheet(
    templates: List<DayTemplateEntity>,
    selectedDayLabel: String,
    suggestedName: String,
    canSaveCurrentDay: Boolean,
    onSave: (String, Int, Int) -> Unit,
    onApply: (Long, Int?) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(suggestedName) { mutableStateOf(suggestedName) }
    // Which slice of the day to capture. A morning routine is the case that matters: four things
    // in an order with gaps between them, worth having on any morning rather than only the hours
    // it happened to occupy the day it was saved.
    var slice by remember { mutableStateOf(Slice.WHOLE_DAY) }
    // Where a partial template should start when it is laid down.
    var anchorHour by remember { mutableStateOf(7) }

    Surface(modifier = Modifier.fillMaxSize(), color = LightNeutralCard) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Saved days", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Slate900)
                    Text(
                        "Lay a whole day out again in one tap.",
                        fontSize = 13.sp,
                        color = Slate500
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_close_templates")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Slate700)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Slate100)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "Save $selectedDayLabel",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Slate900
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                placeholder = { Text("Name it — \"Gym day\", \"Deep work\"") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("input_template_name")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Slice.entries.forEach { option ->
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { slice = option }
                                            .testTag("chip_slice_${option.name}"),
                                        color = if (slice == option) AccentIndigo else LightNeutralCard
                                    ) {
                                        Text(
                                            text = option.label,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (slice == option) androidx.compose.ui.graphics.Color.White else Slate700,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { onSave(name, slice.fromMinutes, slice.toMinutes) },
                                enabled = canSaveCurrentDay && name.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().testTag("btn_save_template"),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo)
                            ) {
                                Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (canSaveCurrentDay) "Save this day" else "Nothing on this day yet",
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }

                if (templates.isEmpty()) {
                    item {
                        Text(
                            "No saved days yet. Build a day you'd happily repeat, then save it here.",
                            fontSize = 13.sp,
                            color = Slate500,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }

                if (templates.any { it.isPartial }) {
                    item {
                        Column {
                            Text(
                                "A part-day template starts at",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Slate900
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(6, 7, 8, 9, 18).forEach { hour ->
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { anchorHour = hour }
                                            .testTag("chip_anchor_$hour"),
                                        color = if (anchorHour == hour) AccentIndigo else Slate100
                                    ) {
                                        Text(
                                            text = "$hour:00",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (anchorHour == hour) androidx.compose.ui.graphics.Color.White else Slate700,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                items(templates, key = { it.id }) { template ->
                    TemplateRow(
                        template = template,
                        targetDayLabel = selectedDayLabel,
                        // A whole day keeps the hours it was saved with; a slice is a shape and
                        // lands where you say.
                        onApply = { onApply(template.id, if (template.isPartial) anchorHour * 60 else null) },
                        onDelete = { onDelete(template.id) }
                    )
                }
            }
        }
    }
}

/** Which slice of the day a save captures. */
private enum class Slice(val label: String, val fromMinutes: Int, val toMinutes: Int) {
    WHOLE_DAY("Whole day", 0, 24 * 60),
    MORNING("Morning", 0, 12 * 60),
    EVENING("Evening", 17 * 60, 24 * 60)
}

@Composable
private fun TemplateRow(
    template: DayTemplateEntity,
    targetDayLabel: String,
    onApply: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onApply() }
            .testTag("row_template_${template.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderCrisp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(template.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Slate900)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    buildString {
                        if (template.isPartial) append("Part of a day · ")
                        append("Tap to add to $targetDayLabel")
                        if (template.timesUsed > 0) {
                            append(" · used ${template.timesUsed} time${if (template.timesUsed == 1) "" else "s"}")
                        }
                    },
                    fontSize = 12.sp,
                    color = Slate500
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("btn_delete_template_${template.id}")
            ) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = Slate500)
            }
        }
    }
}

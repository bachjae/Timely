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
    onSave: (String) -> Unit,
    onApply: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(suggestedName) { mutableStateOf(suggestedName) }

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
                            Button(
                                onClick = { onSave(name) },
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

                items(templates, key = { it.id }) { template ->
                    TemplateRow(
                        template = template,
                        targetDayLabel = selectedDayLabel,
                        onApply = { onApply(template.id) },
                        onDelete = { onDelete(template.id) }
                    )
                }
            }
        }
    }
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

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.schedule.RunningLate
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate900

/**
 * "I'm running late."
 *
 * The commonest thing that happens to a planned day, and until now the app's only answer was to
 * watch it fail. Four numbers and a tap, because someone who is already forty minutes behind does
 * not want a form.
 *
 * The sheet is honest about the cost up front: pushing the day back does not create time, so
 * something at the end may not survive it.
 */
@Composable
fun RunningLateSheet(
    remainingBlocks: Int,
    onPush: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {}
                .testTag("sheet_running_late"),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = LightNeutralCard
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    "How far behind?",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = Slate900
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (remainingBlocks == 0) {
                        "Nothing left on today to move."
                    } else {
                        "The $remainingBlocks block${if (remainingBlocks == 1) "" else "s"} still " +
                            "ahead get pushed back. Anything that no longer fits the day goes to " +
                            "your unscheduled list — I'll say which."
                    },
                    fontSize = 13.sp,
                    color = Slate500
                )

                Spacer(modifier = Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RunningLate.PRESET_MINUTES.forEach { minutes ->
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = remainingBlocks > 0) { onPush(minutes) }
                                .testTag("btn_late_$minutes"),
                            color = if (remainingBlocks > 0) Slate100 else Slate100.copy(alpha = 0.5f)
                        ) {
                            Text(
                                text = "${minutes}m",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (remainingBlocks > 0) AccentIndigo else Slate500,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Cancel",
                    fontSize = 14.sp,
                    color = Slate500,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 12.dp)
                        .testTag("btn_late_cancel")
                )
            }
        }
    }
}

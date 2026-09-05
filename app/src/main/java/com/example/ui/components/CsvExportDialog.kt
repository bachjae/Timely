package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.OnLimeContainer

@Composable
fun CsvExportDialog(
    csvContent: String,
    onDismiss: () -> Unit,
    onShowSnackbar: (String) -> Unit
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp)),
            color = Color.White,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)
            ) {
                // Header.
                //
                // The title, its icon and the close button shared one row inside a fixed-width
                // dialog, so "Export Productivity CSV" at titleLarge had nowhere to go and
                // collided with the X. The close button now sits on its own line above a title
                // that has the full width to itself.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(40.dp).testTag("btn_close_csv")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = OnLightNeutral)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.FileDownload,
                        contentDescription = null,
                        tint = DarkCharcoal,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Export your data",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = DarkCharcoal
                    )
                }

                Text(
                    text = "Every block and habit as a spreadsheet — planned against actual time, " +
                        "categories and streaks. It never leaves your phone unless you send it somewhere.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnLightNeutral,
                    modifier = Modifier.padding(top = 8.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(LightNeutralCard)
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = csvContent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = DarkCharcoal
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Actions, stacked. Side by side, each button had half a narrow dialog for an
                // icon plus a label, so both captions were on the edge of truncating.
                Button(
                    onClick = {
                        // Hands the CSV to whatever the user picked -- Drive, email, Files.
                        // This button used to claim it had "Saved CSV to local encrypted document
                        // vault", which was not a thing that existed: nothing was written anywhere.
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_TITLE, "timely-export.csv")
                            putExtra(Intent.EXTRA_SUBJECT, "Timely export")
                            putExtra(Intent.EXTRA_TEXT, csvContent)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(share, "Export your data"))
                        }.onFailure {
                            onShowSnackbar("Nothing on this phone can receive a file.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DarkCharcoal, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("btn_download_csv")
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Send it somewhere", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Timely export", csvContent))
                        onShowSnackbar("Copied to the clipboard.")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("btn_copy_csv"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = DarkCharcoal, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Copy to clipboard", color = DarkCharcoal, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}


package com.example.ui.screens.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.example.domain.ai.ModelManager
import com.example.domain.ai.ModelManager.State
import com.example.ui.components.GlassCard
import com.example.ui.components.SecondaryButton
import com.example.ui.components.TextAction
import com.example.ui.components.ToggleRow
import com.example.ui.screens.OnboardingTitle
import com.example.ui.screens.TimelyField
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.launch

@Composable
internal fun AiSetup(
    planner: PlannerViewModel, token: String, onToken: (String) -> Unit, onSkip: () -> Unit,
    unsupported: String? = ModelManager.unsupportedReason(),
    stateOverride: State? = null,
    loadError: String? = planner.ai.llm.lastError
) {
    val ai = planner.ai
    val liveState by planner.aiState.collectAsState()
    val state = stateOverride ?: liveState
    val permissions = com.example.LocalPermissions.current
    val enabled by planner.aiEnabled.collectAsState()
    val focus = LocalFocusManager.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // An import can outlive the onboarding screen, just like a background download.
        if (uri != null) planner.viewModelScope.launch {
            if (ai.import(uri)) ai.setEnabled(true)
        }
    }

    OnboardingTitle("On-device AI", "Smart add, Plan my day and Travel brief run privately on your phone.")
    Spacer(Modifier.height(Space.xxl))
    GlassCard(Modifier.fillMaxWidth()) {
        Column {
            ModelStatus(state)
            Spacer(Modifier.height(Space.l))
            val problem = unsupported ?: loadError?.takeIf { state is State.Ready }
                ?.let { "This phone couldn't load the model, so AI features are off. ($it)" }
            if (problem != null) {
                Text(problem, style = TimelyType.Label, color = TimelyColors.Accent)
                Spacer(Modifier.height(Space.s))
            }
            when (state) {
                is State.Ready -> ToggleRow("Use on-device AI", enabled, ai::setEnabled)
                is State.Downloading -> {
                    Text("You can start using Timely while the download finishes.", style = TimelyType.Label, color = TimelyColors.TextSecondary)
                    TextAction("Cancel download", ai::cancelDownload)
                }
                is State.Importing -> Text("You can start using Timely while the file imports.", style = TimelyType.Label, color = TimelyColors.TextSecondary)
                State.NotDownloaded, is State.Failed -> {
                    GemmaAccess()
                    Spacer(Modifier.height(Space.s))
                    TimelyField(token, onToken, "Hugging Face read token", placeholder = "hf_…", secret = true)
                    Spacer(Modifier.height(Space.s))
                    SecondaryButton(
                        if (ai.partialBytes > 0) "Resume download" else "Download", {
                            focus.clearFocus()
                            ai.token = token
                            ai.setEnabled(true)
                            // The progress notification needs the permission; the download doesn't.
                            permissions.notifications()
                            ai.download()
                        },
                        Modifier.fillMaxWidth(), icon = Icons.Rounded.Download,
                        enabled = token.isNotBlank() && unsupported == null
                    )
                    TextAction("Import model file", {
                        focus.clearFocus()
                        picker.launch(arrayOf("*/*"))
                    }, Modifier.fillMaxWidth())
                }
            }
        }
    }
    if (state == State.NotDownloaded || state is State.Failed || unsupported != null) {
        Spacer(Modifier.height(Space.m))
        TextAction("Not now", onSkip)
        Text("You can set this up later in Settings.", style = TimelyType.Label, color = TimelyColors.TextMuted)
    }
}

@Composable
private fun GemmaAccess() {
    val browser = LocalUriHandler.current
    val modelPage = ModelManager.DEFAULT_URL.substringBefore("/resolve/")
    var showAddress by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Space.x5).clip(RoundedCornerShape(Radii.Small))
            .clickable(role = Role.Button, onClickLabel = "Open Gemma on Hugging Face") {
                try {
                    browser.openUri(modelPage)
                } catch (_: IllegalArgumentException) {
                    showAddress = true
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        Text(
            "Accept the Gemma license on Hugging Face to download over Wi-Fi.",
            Modifier.weight(1f), style = TimelyType.Label, color = TimelyColors.TextSecondary
        )
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(20.dp), tint = TimelyColors.TextSecondary)
    }
    if (showAddress) Text(modelPage, style = TimelyType.Label, color = TimelyColors.Accent)
}

@Composable
private fun ModelStatus(state: State) {
    val status = when (state) {
        State.NotDownloaded -> "Optional · About 530 MB"
        is State.Downloading -> if (state.total > 0) {
            "Downloading ${(state.fraction * 100).toInt()}% of ${state.total / 1_000_000} MB"
        } else if (!state.waiting) "Connecting…"
        else if (state.retrying) "Connection lost. Will try again on Wi-Fi…"
        else "Waiting for Wi-Fi (mobile data isn't used)…"
        is State.Importing -> "Importing ${state.bytes / 1_000_000} MB…"
        is State.Ready -> "Ready · ${state.sizeBytes / 1_000_000} MB"
        is State.Failed -> state.message
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Box(
            Modifier.size(Space.x5).background(TimelyColors.Accent.copy(alpha = .12f), RoundedCornerShape(Radii.Field)),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (state is State.Ready) Icons.Rounded.Check else Icons.Rounded.AutoAwesome, null, tint = TimelyColors.Accent)
        }
        Column {
            Text("Gemma 3 1B", style = TimelyType.TitleM, color = TimelyColors.TextPrimary)
            Text(
                status,
                Modifier.semantics { if (state is State.Failed || state is State.Ready) liveRegion = LiveRegionMode.Polite },
                style = TimelyType.Label, color = if (state is State.Failed) TimelyColors.Accent else TimelyColors.TextMuted
            )
        }
    }
    if (state is State.Downloading && state.total > 0) {
        Spacer(Modifier.height(Space.l))
        LinearProgressIndicator(
            progress = { state.fraction }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
            color = TimelyColors.Accent, trackColor = TimelyColors.Raised, drawStopIndicator = {}
        )
    }
}

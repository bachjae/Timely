package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.companion.CompanionAction
import android.content.Intent
import androidx.compose.material3.Switch
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.example.domain.companion.PairingLink
import com.example.domain.companion.SharedGrowth
import com.example.domain.companion.SharedState
import com.example.domain.companion.SharingLevel
import com.example.ui.components.formatClockTime
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.example.domain.companion.PairingCode
import com.example.domain.gamification.AccessoryCatalog
import com.example.domain.gamification.StreakEngine
import com.example.domain.gamification.DayWager
import com.example.domain.gamification.BadgeCatalog
import com.example.domain.gamification.HabitatCatalog
import com.example.domain.gamification.AccessorySlot
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.dialogueFor
import com.example.ui.mascot.AccessoryArt
import com.example.ui.mascot.TimmyArt
import com.example.ui.mascot.TimmyWithAccessories
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.AccentIndigoBg
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate450
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate900
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.TimmyPageTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun TimmyScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = uiState.mascotProfile.name,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold),
                color = Slate900
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(Color.White)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("🏅", fontSize = 14.sp)
                Text(
                    text = "Rank ${uiState.mascotProfile.level}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = AccentIndigo
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TimmyPageTab.entries.forEach { tab ->
                val selected = uiState.timmyPageTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(100.dp))
                        .background(if (selected) Slate900 else Color.White)
                        .clickable { viewModel.setTimmyPageTab(tab) }
                        .padding(vertical = 10.dp)
                        .testTag("timmy_tab_${tab.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.name.lowercase().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) Color.White else Slate500
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        when (uiState.timmyPageTab) {
            TimmyPageTab.MOOD -> MoodTabContent(uiState, viewModel)
            TimmyPageTab.WARDROBE -> WardrobeTabContent(uiState, viewModel)
            TimmyPageTab.QUESTS -> QuestsTabContent(uiState, viewModel)
        }
    }
}

@Composable
private fun MoodTabContent(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // null = show the live mood portrait; non-null = show a one-shot feed-sequence frame instead.
    var feedFrame by remember { mutableStateOf<TimmyArt.FeedFrame?>(null) }

    val hasSeeds = uiState.mascotProfile.seedsAvailable > 0

    /**
     * Feeding, as one tap.
     *
     * This was a seed you dragged from the dish onto Timmy. The seed was drawn in a Box outside
     * the scrolling content but positioned with `boundsInRoot()` coordinates, so it was laid out
     * relative to its own parent and rendered nowhere near the dish -- and the drop test compared
     * root pixels against a target measured the same wrong way. Nobody could feed him. A tap has
     * no coordinate space to get wrong.
     */
    val feed: () -> Unit = {
        if (hasSeeds) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            viewModel.feedTimmy()
            coroutineScope.launch {
                feedFrame = TimmyArt.FeedFrame.APPROACH
                delay(220)
                feedFrame = TimmyArt.FeedFrame.MUNCH
                delay(320)
                feedFrame = TimmyArt.FeedFrame.HAPPY
                delay(650)
                feedFrame = null
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 140.dp)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Timmy speaks: the bubble sits above him with its tail pointing down at his head,
                // so the line reads as him saying it rather than as a caption about him.
                TimmySpeechBubble(
                    text = uiState.mascotMood.dialogueFor(uiState.moodContext),
                    modifier = Modifier.padding(top = 4.dp)
                )

                // Tapping Timmy himself feeds him too -- the obvious thing to try.
                AnimatedContent(targetState = feedFrame ?: uiState.mascotMood, label = "timmy_mood_art") { state ->
                    // Wearing what he owns. Every screen used to draw a bare mood image, so
                    // buying a hat changed nothing you could see.
                    TimmyWithAccessories(
                        mood = uiState.mascotMood,
                        equippedIds = AccessoryCatalog.parseIdSet(
                            uiState.mascotProfile.equippedAccessoriesCsv
                        ),
                        size = 148.dp,
                        baseDrawableOverride = (state as? TimmyArt.FeedFrame)?.drawableRes,
                        modifier = Modifier
                            .clickable(enabled = hasSeeds, onClick = feed)
                            .testTag("timmy_portrait")
                    )
                }

                // Autopilot Energy
                Column(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "⚡ AUTOPILOT ENERGY",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Slate500
                        )
                        Text(
                            "${(uiState.currentEnergy * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Slate500
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { uiState.currentEnergy },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(6.dp)),
                        color = AccentIndigo,
                        trackColor = Slate200
                    )
                    Text(
                        text = if (uiState.currentEnergy >= 0.5f) {
                            "Charged. ${uiState.mascotProfile.name} is keeping an eye on the day."
                        } else {
                            "Running low — a seed tops him back up."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate450,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                // Seed dish + feed button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .padding(16.dp)
                        .testTag("seed_dock"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.icon_seed),
                        contentDescription = null,
                        modifier = Modifier.size(30.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "SEED DISH",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Slate500
                        )
                        Text(
                            "× ${uiState.mascotProfile.seedsAvailable}",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = Slate900
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = hasSeeds, onClick = feed)
                            .testTag("btn_feed_timmy"),
                        color = if (hasSeeds) AccentIndigo else Slate200
                    ) {
                        Text(
                            text = "Feed",
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (hasSeeds) Color.White else Slate500
                        )
                    }
                }

                if (!hasSeeds) {
                    Text(
                        text = "No seeds yet — finish a block to earn one.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate450,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }

                SharedTimmyCard(uiState, viewModel)

                CompanionLedgerCard(uiState)
            }
        }
    }
}

/**
 * Sharing Timmy with someone else.
 *
 * The feature this app is most likely to be kept for, and the one with the most ways to go wrong.
 * Three rules run through everything below:
 *
 * - **Nothing here ranks the two people.** There is no "you did more than them", no per-person
 *   score side by side, no winner. Apps built for couples and close friends that rank their two
 *   users measure beautifully for a fortnight and then lose both at once — the one behind stops
 *   opening it and the one ahead has nobody to be ahead of. Every number on this card is a "we"
 *   number or a thing one of them did *for* the other.
 * - **Their day is theirs.** What crosses is a shape — when they are busy, not what with — unless
 *   they said otherwise. The control for that is on this card rather than buried in settings,
 *   because a privacy setting nobody can find is a privacy setting nobody chose.
 * - **Their clock is not yours.** Every time on this card is converted, and a poke is refused when
 *   it is the middle of the night where they are. Long distance is the case this feature is *for*.
 */
@Composable
private fun SharedTimmyCard(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    var enteredCode by remember { mutableStateOf("") }
    var showSharingOptions by remember { mutableStateOf(false) }
    var askText by remember { mutableStateOf("") }
    val isPaired = uiState.pairingCode.isNotBlank()
    val partner = uiState.partnerName.ifBlank { "them" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .padding(16.dp)
            .testTag("shared_timmy_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("🤝", fontSize = 16.sp)
            Text(
                text = "Share ${uiState.mascotProfile.name}",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Slate900
            )
        }

        Text(
            text = "One ${uiState.mascotProfile.name}, looked after by two people. A good day of " +
                "yours lifts a bad one of theirs — for a few days, not for ever.",
            style = MaterialTheme.typography.bodySmall,
            color = Slate500,
            modifier = Modifier.padding(top = 6.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (isPaired) {
            PairingIdentityBlock(uiState)

            uiState.sharedState?.let { shared ->
                Spacer(modifier = Modifier.height(12.dp))
                TwoHamsters(uiState, shared)
            }

            // Where they are in time. Only drawn when it is actually a different answer, so a pair
            // in one house never reads a line about time zones.
            if (uiState.timeZoneLine.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "🕓 ${uiState.timeZoneLine}" + (
                        if (uiState.partnerClockMinutes >= 0) {
                            " It's ${formatClockTime(uiState.partnerClockMinutes)} there."
                        } else ""
                        ),
                    style = MaterialTheme.typography.labelMedium,
                    color = Slate500,
                    modifier = Modifier.testTag("text_partner_timezone")
                )
            }

            TheirDayLane(uiState)
            WePanel(uiState)
            HandoffInbox(uiState, viewModel)
            SeedJarRow(uiState, viewModel)
            MemoryShelfRow(uiState)

            // Things you can do *to* their companion. A shared number is not a co-op game; being
            // able to reach the other person is.
            Spacer(modifier = Modifier.height(14.dp))
            CompanionActions(uiState, viewModel, partner)

            // Asking for help. The single most useful thing two people who live together can do
            // in a planner, and it is an offer -- it lands on their day only if they accept it.
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = askText,
                    onValueChange = { askText = it },
                    label = { Text("Ask $partner to take something on") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("input_handoff_title")
                )
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = askText.isNotBlank()) {
                            viewModel.offerHandoff(
                                title = askText,
                                durationMinutes = 30,
                                dateString = uiState.todayDateString
                            )
                            askText = ""
                        }
                        .testTag("btn_send_handoff"),
                    color = if (askText.isNotBlank()) AccentIndigo else Slate200
                ) {
                    Text(
                        text = "Ask",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (askText.isNotBlank()) Color.White else Slate500
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = if (showSharingOptions) "Hide what they can see" else "What can $partner see?",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = AccentIndigo,
                modifier = Modifier
                    .clickable { showSharingOptions = !showSharingOptions }
                    .testTag("btn_sharing_options")
            )
            if (showSharingOptions) SharingControls(uiState, viewModel, partner)

            if (!uiState.companionSyncReachesPartner) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "This build has nowhere to send your day, so nothing above has reached " +
                        "another phone. Your side is real and kept; the moment sharing has " +
                        "somewhere to go it starts working with no setup.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate450
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Stop sharing",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = AccentIndigo,
                modifier = Modifier
                    .clickable { viewModel.unpairCompanion() }
                    .testTag("btn_unpair_companion")
            )
        } else {
            OutlinedTextField(
                value = enteredCode,
                onValueChange = {
                    // Tolerant of a pasted link as well as six typed characters: the two are the
                    // same intent, and refusing one of them is friction for no reason.
                    enteredCode = PairingLink.decode(it) ?: PairingCode.normalise(it)
                },
                label = { Text("Their code or link") },
                placeholder = { Text("6 characters") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_pairing_code")
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = PairingCode.isValid(enteredCode)) {
                            viewModel.pairCompanion(enteredCode, "You")
                        }
                        .testTag("btn_join_companion"),
                    color = if (PairingCode.isValid(enteredCode)) AccentIndigo else Slate200
                ) {
                    Text(
                        text = "Join",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 13.dp),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (PairingCode.isValid(enteredCode)) Color.White else Slate500,
                        textAlign = TextAlign.Center
                    )
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { viewModel.pairCompanion(viewModel.generatePairingCode(), "You") }
                        .testTag("btn_create_companion"),
                    color = Slate100
                ) {
                    Text(
                        text = "Create a code",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 13.dp),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = Slate900,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/**
 * The code, and the two easier ways to hand it over.
 *
 * Reading six characters aloud works, and stays as the fallback. It is also the step where a
 * feature like this quietly dies — one mistyped character, two confused people, nobody tries
 * again — so the same code is also a link to send and a square to point a camera at. The QR is
 * drawn on this device from the code it already holds; nothing about pairing touches a service.
 */
@Composable
private fun PairingIdentityBlock(uiState: PlannerUiState) {
    val context = LocalContext.current
    val link = remember(uiState.pairingCode) { PairingLink.encode(uiState.pairingCode) }
    var showQr by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Slate100
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "Your code",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Slate500
            )
            Text(
                text = uiState.pairingCode,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 4.sp
                ),
                color = Slate900,
                modifier = Modifier.testTag("text_pairing_code")
            )
            Text(
                text = if (uiState.partnerName.isNotBlank()) {
                    "Shared with ${uiState.partnerName}"
                } else {
                    "Send it, show it, or read it out. Any of the three."
                },
                style = MaterialTheme.typography.labelSmall,
                color = Slate500,
                modifier = Modifier.padding(top = 4.dp)
            )

            if (uiState.partnerName.isBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Send link",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = AccentIndigo,
                        modifier = Modifier
                            .clickable {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Look after ${uiState.mascotProfile.name} with me: $link"
                                    )
                                }
                                context.startActivity(Intent.createChooser(share, null))
                            }
                            .testTag("btn_share_pairing_link")
                    )
                    Text(
                        text = if (showQr) "Hide code" else "Show QR",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = AccentIndigo,
                        modifier = Modifier
                            .clickable { showQr = !showQr }
                            .testTag("btn_show_pairing_qr")
                    )
                }
                if (showQr) {
                    Spacer(modifier = Modifier.height(10.dp))
                    QrCode(content = link, modifier = Modifier.size(180.dp))
                }
            }
        }
    }
}

/**
 * The pairing link as a QR square, drawn from the matrix rather than from an image.
 *
 * Encoding happens on the device and is remembered for the life of the code, so nothing is
 * recomputed on every recomposition and nothing leaves the phone.
 */
@Composable
private fun QrCode(content: String, modifier: Modifier = Modifier) {
    val matrix = remember(content) {
        runCatching {
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 33, 33)
        }.getOrNull()
    } ?: return

    Canvas(modifier = modifier.testTag("qr_pairing_code")) {
        val cell = size.minDimension / matrix.width
        for (x in 0 until matrix.width) {
            for (y in 0 until matrix.height) {
                if (!matrix.get(x, y)) continue
                drawRect(
                    color = Slate900,
                    topLeft = Offset(x * cell, y * cell),
                    size = Size(cell, cell)
                )
            }
        }
    }
}

/**
 * Both of them, side by side, with one mood between them.
 *
 * Two hamsters rather than one because that is what is true: a partner who was a line of text was
 * a statistic, and the whole point of the feature is that there is somebody there.
 */
@Composable
private fun TwoHamsters(uiState: PlannerUiState, shared: SharedState) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Image(
            painter = painterResource(id = TimmyArt.forMood(shared.mood)),
            contentDescription = null,
            modifier = Modifier.size(44.dp)
        )
        if (uiState.partnerName.isNotBlank()) {
            Image(
                painter = painterResource(id = TimmyArt.forMood(shared.mood)),
                contentDescription = null,
                modifier = Modifier
                    .size(34.dp)
                    .alpha(0.75f)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = shared.summary,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = Slate900,
                modifier = Modifier.testTag("text_shared_summary")
            )
            Text(
                text = "Together: ${shared.jointProgress}% of the day" +
                    if (shared.someoneWasCarried) " · ${shared.carryApplied} of that carried" else "",
                style = MaterialTheme.typography.labelSmall,
                color = Slate500
            )
        }
    }
}

/**
 * Their day as a bar, and the times you are both free.
 *
 * The reason the shape of a day is shared at all. It replaces the exchange of six messages that
 * ends in "8?" "can't, 9?" — and it does it without either person having handed over what they
 * are actually doing.
 */
@Composable
private fun TheirDayLane(uiState: PlannerUiState) {
    if (uiState.partnerDay.isEmpty() && uiState.bothFreeWindows.isEmpty()) return
    val dayStart = uiState.settings.dayStartMinutes
    val dayEnd = uiState.settings.dayEndMinutes
    val span = (dayEnd - dayStart).coerceAtLeast(1)

    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "${uiState.partnerName.ifBlank { "Their" }}'s day, in your time",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = Slate500
    )
    Spacer(modifier = Modifier.height(6.dp))
    // Drawn rather than laid out. A row of positioned boxes has to solve "how far along is this
    // block" in layout units and gets it wrong at the edges; one canvas takes the fractions
    // directly, which is what they are.
    val takenToday = uiState.partnerDay.filter { it.dayOffset == 0 }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Slate100)
            .testTag("lane_partner_day")
    ) {
        takenToday.forEach { taken ->
            val startFraction = ((taken.startMinutes - dayStart).toFloat() / span).coerceIn(0f, 1f)
            val endFraction = ((taken.endMinutes - dayStart).toFloat() / span).coerceIn(0f, 1f)
            if (endFraction <= startFraction) return@forEach
            drawRect(
                // A block the two of them are in together is drawn as theirs, not as a wall:
                // "we're both at dinner" is not the same fact as "they're unavailable".
                color = if (taken.isShared) AccentIndigo else Slate450,
                topLeft = Offset(startFraction * size.width, 0f),
                size = Size((endFraction - startFraction) * size.width, size.height)
            )
        }
    }

    val free = uiState.bothFreeWindows
    Text(
        text = when {
            free.isEmpty() -> "Nothing lines up today."
            else -> "Both free: " + free.take(3).joinToString(", ") {
                "${formatClockTime(it.startMinutes)}–${formatClockTime(it.endMinutes)}"
            }
        },
        style = MaterialTheme.typography.labelSmall,
        color = Slate500,
        modifier = Modifier
            .padding(top = 6.dp)
            .testTag("text_both_free")
    )
}

/**
 * What the two of them have done, as one set of numbers.
 *
 * Every figure here goes up when either person does something, and none of them can be read as a
 * verdict on the other. That is the whole design constraint — see the card's own comment.
 */
@Composable
private fun WePanel(uiState: PlannerUiState) {
    val stats = uiState.weStats
    Spacer(modifier = Modifier.height(14.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AccentIndigoBg)
            .padding(14.dp)
            .testTag("panel_we")
    ) {
        Text(
            text = stats.headline(uiState.partnerName.ifBlank { "them" }),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = Slate900
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            LedgerStat("Together", "${stats.jointStreakDays}d")
            LedgerStat("Shared days", "${stats.daysSharedTogether}")
            LedgerStat("He's level", "${SharedGrowth.levelFor(stats.daysSharedTogether)}")
        }
        Text(
            text = SharedGrowth.describe(
                stats.daysSharedTogether,
                uiState.mascotProfile.name
            ),
            style = MaterialTheme.typography.labelSmall,
            color = Slate450,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

/** Offers waiting to be answered. Accepting one is the only way it becomes a real block. */
@Composable
private fun HandoffInbox(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    val offers = uiState.openHandoffs
    if (offers.isEmpty()) return

    Spacer(modifier = Modifier.height(14.dp))
    offers.forEach { offer ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Slate100)
                .padding(12.dp)
                .testTag("row_handoff_${offer.id}")
        ) {
            Text(
                text = if (offer.isMine) {
                    "You asked: ${offer.title}"
                } else {
                    "${offer.fromName} asked: ${offer.title}"
                },
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = Slate900
            )
            if (offer.isMine) {
                Text(
                    text = "Waiting on them. They can say no.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate450,
                    modifier = Modifier.padding(top = 4.dp)
                )
            } else {
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = "Take it on",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = AccentIndigo,
                        modifier = Modifier
                            .clickable { viewModel.acceptHandoff(offer.id) }
                            .testTag("btn_accept_handoff_${offer.id}")
                    )
                    Text(
                        text = "Not this time",
                        style = MaterialTheme.typography.labelMedium,
                        color = Slate500,
                        modifier = Modifier
                            .clickable { viewModel.declineHandoff(offer.id) }
                            .testTag("btn_decline_handoff_${offer.id}")
                    )
                }
            }
        }
    }
}

/**
 * The jar they both feed.
 *
 * The line under it never says who put in more, and it must not start: the moment it does, a
 * shared pot becomes a leaderboard with a lid.
 */
@Composable
private fun SeedJarRow(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    Spacer(modifier = Modifier.height(12.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.testTag("row_seed_jar")
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "🫙 The jar",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = Slate900
            )
            Text(
                text = uiState.seedJar.describe(uiState.partnerName.ifBlank { "them" }),
                style = MaterialTheme.typography.labelSmall,
                color = Slate500
            )
        }
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = uiState.mascotProfile.seedsAvailable >= 5) {
                    viewModel.contributeToJar(5)
                }
                .testTag("btn_contribute_jar"),
            color = if (uiState.mascotProfile.seedsAvailable >= 5) Slate100 else Color.Transparent
        ) {
            Text(
                text = "Add 🌻 5",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (uiState.mascotProfile.seedsAvailable >= 5) Slate900 else Slate450
            )
        }
    }
}

/**
 * Things that happened to the two of them, kept.
 *
 * Every line was detected from something real. Nothing is written here to fill the shelf — an
 * empty shelf is worth more than a memory of something that did not happen.
 */
@Composable
private fun MemoryShelfRow(uiState: PlannerUiState) {
    if (uiState.sharedMemories.isEmpty()) return
    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "On the shelf",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = Slate500
    )
    uiState.sharedMemories.takeLast(4).forEach { memory ->
        Text(
            text = "· ${memory.caption}",
            style = MaterialTheme.typography.labelSmall,
            color = Slate450,
            modifier = Modifier
                .padding(top = 4.dp)
                .testTag("text_memory_${memory.kind}")
        )
    }
}

/**
 * Reaching the other person: a poke, a wave, or paying to save their run.
 *
 * The poke is capped and refused during their night; the wave is free because it asks nothing of
 * them; the rescue costs twelve seeds, which is what makes it mean something.
 */
@Composable
private fun CompanionActions(uiState: PlannerUiState, viewModel: PlannerViewModel, partner: String) {
    val blocked = uiState.nudgeBlockedReason

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = blocked == null) {
                    viewModel.nudgePartner(CompanionAction.Nudge.SUGGESTIONS.random())
                }
                .testTag("btn_nudge_partner"),
            color = Slate100
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "👉 Nudge",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (blocked == null) Slate900 else Slate450
                )
                Text(
                    text = "🌻 ${CompanionAction.Nudge.COST_SEEDS}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate450
                )
            }
        }
        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = blocked == null) { viewModel.sendThinkingOfYou() }
                .testTag("btn_thinking_of_you"),
            color = Slate100
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "💭 Hello",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (blocked == null) Slate900 else Slate450
                )
                Text(
                    text = "Free. No reply needed.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate450
                )
            }
        }
        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = uiState.canRescuePartner) { viewModel.rescuePartner() }
                .testTag("btn_rescue_partner"),
            color = if (uiState.canRescuePartner) AccentIndigoBg else Slate100
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "🛟 Rescue",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (uiState.canRescuePartner) Slate900 else Slate450
                )
                Text(
                    text = if (uiState.canRescuePartner) {
                        "🌻 ${CompanionAction.Rescue.COST_SEEDS}"
                    } else {
                        "Their run is safe"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate450
                )
            }
        }
    }

    // Said plainly, and without saying what they are doing. "It's 2am there" is a reason; "they're
    // in a meeting" would be somebody else's business.
    if (blocked != null) {
        Text(
            text = blocked,
            style = MaterialTheme.typography.labelSmall,
            color = Slate450,
            modifier = Modifier
                .padding(top = 8.dp)
                .testTag("text_nudge_blocked")
        )
    }
}

/**
 * How much of my day they see, and when I am not to be disturbed.
 *
 * On this card rather than in settings on purpose: a privacy control nobody can find is a privacy
 * control nobody chose, and the default here is the middle one.
 */
@Composable
private fun SharingControls(uiState: PlannerUiState, viewModel: PlannerViewModel, partner: String) {
    Spacer(modifier = Modifier.height(10.dp))
    SharingLevel.entries.forEach { level ->
        val selected = uiState.sharingLevel == level
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { viewModel.setSharingLevel(level) }
                .background(if (selected) AccentIndigoBg else Color.Transparent)
                .padding(10.dp)
                .testTag("btn_sharing_${level.name}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (level) {
                        SharingLevel.COUNTS -> "How the day's going"
                        SharingLevel.BUSY -> "When I'm free"
                        SharingLevel.TITLES -> "What's on my day"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = Slate900
                )
                Text(
                    text = when (level) {
                        SharingLevel.COUNTS -> "$partner sees 3 of 5 done. Nothing else."
                        SharingLevel.BUSY -> "They see when you're busy, never what with."
                        SharingLevel.TITLES -> "They see what each block is called."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate500
                )
            }
            if (selected) {
                Text("✓", style = MaterialTheme.typography.labelLarge, color = AccentIndigo)
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Don't disturb me at night",
                style = MaterialTheme.typography.labelLarge,
                color = Slate900
            )
            Text(
                text = "${formatClockTime(uiState.quietHours.startMinutes)} to " +
                    "${formatClockTime(uiState.quietHours.endMinutes)}, your time. " +
                    "$partner's phone refuses to poke you inside it.",
                style = MaterialTheme.typography.labelSmall,
                color = Slate500
            )
        }
        Switch(
            checked = uiState.quietHours.enabled,
            onCheckedChange = {
                viewModel.setQuietHours(uiState.quietHours.copy(enabled = it))
            },
            modifier = Modifier.testTag("switch_quiet_hours")
        )
    }
}

/**
 * A rounded speech bubble with a tail that points down at whatever follows it. Drawn rather than
 * styled with a card so the tail carries the same fill and shadow as the body.
 */
@Composable
private fun TimmySpeechBubble(text: String, modifier: Modifier = Modifier) {
    val bubbleColor = Color.White
    val tailWidth = 26.dp
    val tailHeight = 13.dp

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = bubbleColor,
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("timmy_speech_bubble")
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Slate900,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
            )
        }

        // The tail. Its top edge overlaps the bubble by a hair so the two read as one shape.
        Canvas(
            modifier = Modifier
                .offset(y = (-1).dp)
                .size(width = tailWidth, height = tailHeight)
        ) {
            drawPath(
                path = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width / 2f, size.height)
                    close()
                },
                color = bubbleColor
            )
        }
    }
}

/**
 * Timmy's standing, drawn from the same persisted profile the rest of the app writes to -- rank
 * progress, lifetime seeds, and how today's schedule is actually holding together.
 */
@Composable
private fun CompanionLedgerCard(uiState: PlannerUiState) {
    val profile = uiState.mascotProfile
    val xpProgress = if (profile.xpToNextLevel > 0) {
        (profile.currentXp.toFloat() / profile.xpToNextLevel).coerceIn(0f, 1f)
    } else 0f

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .testTag("companion_ledger"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = GamificationEngine.rankTitleForLevel(profile.level),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = Slate900
                )
                Text(
                    text = "${profile.currentXp} / ${profile.xpToNextLevel} XP",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = Slate500
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { xpProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(6.dp)),
                color = AccentIndigo,
                trackColor = Slate200
            )
            Text(
                text = "Rank ${profile.level} → ${profile.level + 1}",
                style = MaterialTheme.typography.labelSmall,
                color = Slate450,
                modifier = Modifier.padding(top = 6.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LedgerStat("Today", uiState.dayProgress.ringLabel)
                LedgerStat("Contract", "${uiState.contractProgress.completedCount}/3")
                LedgerStat("Seeds earned", "${profile.totalSeedsHarvested}")
            }
        }
    }
}

@Composable
private fun LedgerStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = Slate900
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Slate500
        )
    }
}

@Composable
private fun WardrobeTabContent(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    val profile = uiState.mascotProfile
    val unlocked = AccessoryCatalog.parseIdSet(profile.unlockedAccessoriesCsv)
    val equipped = AccessoryCatalog.parseIdSet(profile.equippedAccessoriesCsv)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Both purses, side by side. Ordinary seeds run the day-to-day; golden ones come only
        // from milestones and buy nothing but the wardrobe -- keeping them apart is what stops a
        // hat competing with tomorrow's streak freeze.
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CurrencyChip("🌻", profile.seedsAvailable, "Seeds", "Quests, blocks, wagers", Modifier.weight(1f))
                CurrencyChip("🌟", profile.goldenSeeds, "Golden", "Badges & cleared days", Modifier.weight(1f))
            }
        }

        AccessorySlot.entries.forEach { slot ->
            val items = AccessoryCatalog.all.filter { it.slot == slot }
            item {
                Text(
                    text = when (slot) {
                        AccessorySlot.HEAD -> "Headwear"
                        AccessorySlot.FACE -> "Face / Eyewear"
                        AccessorySlot.DESK -> "Desk Trinkets"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = Slate900,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items.forEach { item ->
                        val isUnlocked = item.id in unlocked
                        val isEquipped = item.id in equipped
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isEquipped) AccentIndigoBg else Color.White)
                                .clickable {
                                    if (isUnlocked) viewModel.equipAccessory(item.id) else viewModel.unlockAccessory(item.id)
                                }
                                .padding(vertical = 12.dp)
                                .testTag("wardrobe_item_${item.id}"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val drawable = AccessoryArt.drawableFor(item.id)
                            if (drawable != null) {
                                Image(
                                    painter = painterResource(id = drawable),
                                    contentDescription = item.displayName,
                                    modifier = Modifier.size(40.dp)
                                )
                            } else {
                                Text(item.emoji, fontSize = 26.sp)
                            }
                            // Two lines, centred: at one line the longer names lost words
                            // outright ("Focus Headphones" showed as "Focus").
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Slate900,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                            Text(
                                text = if (isEquipped) "Equipped" else if (isUnlocked) "Unlocked" else "🌟 ${item.goldenPrice}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isEquipped) AccentIndigo else Slate500
                            )
                        }
                    }
                }
            }
        }

        item { HabitatSection(uiState, viewModel) }
    }
}

@Composable
private fun QuestsTabContent(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    val profile = uiState.mascotProfile

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Streak, and what protects it.
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Slate900)
                    .padding(18.dp)
                    .testTag("streak_card")
            ) {
                Text(
                    text = "🔥 ${profile.currentStreakDays}",
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = Color.White
                )
                Text(
                    text = StreakEngine.describe(profile),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = 4.dp)
                )
                if (profile.bestStreakDays > profile.currentStreakDays) {
                    Text(
                        text = "Best: ${profile.bestStreakDays} days",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                // Freezes get their own line, always.
                //
                // They were only mentioned inside the streak description, which does not mention
                // them at all when the streak is zero -- so buying one on day one produced a toast
                // and then nothing, and looked like seeds spent on air.
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("streak_freezes")
                ) {
                    repeat(StreakEngine.MAX_FREEZES) { index ->
                        Text(
                            text = if (index < profile.streakFreezes) "❄️" else "◦",
                            fontSize = 15.sp,
                            color = Color.White.copy(alpha = if (index < profile.streakFreezes) 1f else 0.3f)
                        )
                    }
                    Text(
                        text = when (profile.streakFreezes) {
                            0 -> "No freezes banked"
                            1 -> "1 freeze banked"
                            else -> "${profile.streakFreezes} freezes banked"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { viewModel.buyStreakFreeze() }
                        .testTag("btn_buy_freeze"),
                    color = Color.White.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "❄️ Buy a freeze · ${StreakEngine.FREEZE_COST_SEEDS} seeds",
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
                Text(
                    text = "A freeze is spent automatically on a day you miss, so one bad evening " +
                        "doesn't cost you the run.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        // Today's three quests.
        item {
            Text(
                text = "Today's three",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Slate900
            )
        }

        items(uiState.questProgress, key = { it.quest.id }) { progress ->
            val claimed = progress.quest.id in uiState.claimedQuestIds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .clickable(enabled = progress.isComplete && !claimed) {
                        viewModel.claimQuest(progress.quest.id)
                    }
                    .padding(16.dp)
                    .testTag("quest_${progress.quest.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (claimed || progress.isComplete) AccentIndigo else Slate200),
                    contentAlignment = Alignment.Center
                ) {
                    if (claimed || progress.isComplete) {
                        Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = progress.quest.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Slate900
                    )
                    Text(
                        text = progress.quest.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate500
                    )
                }
                Text(
                    text = when {
                        claimed -> "Claimed"
                        progress.isComplete -> "Claim +${progress.quest.rewardSeeds}"
                        else -> "🌻 ${progress.quest.rewardSeeds}"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (progress.isComplete && !claimed) AccentIndigo else Slate450
                )
            }
        }

        item {
            Text(
                text = "Clear all three for a golden seed. New three tomorrow.",
                style = MaterialTheme.typography.labelSmall,
                color = Slate450
            )
        }

        // Stake seeds on the day.
        item {
            WagerCard(uiState, viewModel)
        }

        // Badges earned.
        item {
            Text(
                text = "Badges",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Slate900,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(BadgeCatalog.ALL.chunked(2)) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { badge ->
                    val earned = badge.id in uiState.earnedBadgeIds
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (earned) Color.White else Slate100)
                            .padding(14.dp)
                            .testTag("badge_${badge.id}")
                    ) {
                        Text(
                            text = if (earned) badge.emoji else "🔒",
                            fontSize = 20.sp
                        )
                        Text(
                            text = badge.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (earned) Slate900 else Slate450,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        Text(
                            text = badge.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate450
                        )
                        Text(
                            text = "🌟 ${badge.goldenSeeds}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (earned) AccentIndigo else Slate450,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/** One purse, labelled with what fills it and what it spends on. */
@Composable
private fun CurrencyChip(
    emoji: String,
    amount: Int,
    label: String,
    source: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(emoji, fontSize = 16.sp)
            Text(
                text = "$amount",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = Slate900
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = Slate900
        )
        Text(
            text = source,
            style = MaterialTheme.typography.labelSmall,
            color = Slate450,
            maxLines = 2
        )
    }
}

/**
 * Furniture for the room.
 *
 * Ordinary seeds go here. A hat is a moment; a room that fills up over months is what makes the
 * fourth month feel different from the first week, and it is visibly the user's own rather than a
 * number that happens to be large.
 */
@Composable
private fun HabitatSection(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    val owned = uiState.ownedHabitatIds

    Column(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Text(
            text = "${uiState.mascotProfile.name}'s room",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = Slate900
        )
        Text(
            text = HabitatCatalog.describeProgress(owned),
            style = MaterialTheme.typography.bodySmall,
            color = Slate500,
            modifier = Modifier.padding(top = 4.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))

        HabitatCatalog.ALL.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { item ->
                    val isOwned = item.id in owned
                    val affordable = uiState.mascotProfile.seedsAvailable >= item.seedPrice
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isOwned) AccentIndigoBg else Color.White)
                            .clickable(enabled = !isOwned) { viewModel.buyHabitatItem(item.id) }
                            .padding(14.dp)
                            .testTag("habitat_${item.id}")
                    ) {
                        Text(text = item.emoji, fontSize = 22.sp)
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Slate900,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate500,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isOwned) "In the room" else "🌻 ${item.seedPrice}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = when {
                                isOwned -> AccentIndigo
                                affordable -> Slate900
                                else -> Slate450
                            },
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Staking seeds on clearing the day.
 *
 * The stake leaves the dish when the bet is placed, not when it settles, which is the point: the
 * cost lands at the moment of over-planning rather than at the moment of failing.
 */
@Composable
private fun WagerCard(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    // Tomorrow's, never today's. A bet on a day you have already lived is not a bet.
    val wager = uiState.tomorrowsWager
    val blocks = uiState.tomorrowBlockCount
    val settling = uiState.todaysWager

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .padding(18.dp)
            .testTag("wager_card")
    ) {
        Text(
            text = "🎲 Back yourself — tomorrow",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = Slate900
        )

        when {
            wager != null -> Text(
                text = "${wager.stakedSeeds} seeds staked on clearing tomorrow's " +
                    "${wager.blocksAtStake} blocks. Settles once the day is over.",
                style = MaterialTheme.typography.bodySmall,
                color = Slate500,
                modifier = Modifier.padding(top = 6.dp)
            )

            blocks < DayWager.MIN_BLOCKS_TO_WAGER -> Text(
                text = "Plan at least ${DayWager.MIN_BLOCKS_TO_WAGER} blocks for tomorrow and you " +
                    "can bet on clearing them.",
                style = MaterialTheme.typography.bodySmall,
                color = Slate500,
                modifier = Modifier.padding(top = 6.dp)
            )

            else -> {
                Text(
                    text = "Stake seeds on finishing tomorrow's $blocks blocks. Clear them and you " +
                        "get double back — miss, and they're gone. Betting the night before is the " +
                        "point: it prices the plan while you can still make it honest.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate500,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DayWager.STAKE_OPTIONS.forEach { stake ->
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.placeWager(stake) }
                                .testTag("btn_wager_$stake"),
                            color = Slate100
                        ) {
                            Text(
                                text = "🌻 $stake",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = Slate900,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        // Yesterday's bet on today, if there is one: it is riding right now and cannot be changed.
        if (settling != null) {
            Text(
                text = when {
                    !settling.isSettled ->
                        "Riding today: ${settling.stakedSeeds} seeds on ${settling.blocksAtStake} blocks."
                    settling.wasWon ->
                        "You cleared today. ${settling.stakedSeeds * DayWager.PAYOUT_MULTIPLIER} seeds came back."
                    else ->
                        "Today didn't land. ${settling.stakedSeeds} seeds gone."
                },
                style = MaterialTheme.typography.labelSmall,
                color = Slate500,
                modifier = Modifier
                    .padding(top = 12.dp)
                    .testTag("text_wager_today")
            )
        }
    }
}

@Composable
private fun ContractRow(label: String, done: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (done) AccentIndigo else Slate200),
            contentAlignment = Alignment.Center
        ) {
            if (done) {
                Text("✓", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (done) Slate400 else Slate900,
            modifier = Modifier.weight(1f)
        )
    }
}

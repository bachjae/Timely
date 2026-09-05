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
import com.example.domain.companion.PairingCode
import com.example.domain.gamification.AccessoryCatalog
import com.example.domain.gamification.AccessorySlot
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.dialogueFor
import com.example.ui.mascot.AccessoryArt
import com.example.ui.mascot.TimmyArt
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
            TimmyPageTab.CONTRACT -> ContractTabContent(uiState, viewModel)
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
                    val res = when (state) {
                        is TimmyArt.FeedFrame -> state.drawableRes
                        else -> TimmyArt.forMood(uiState.mascotMood)
                    }
                    Image(
                        painter = painterResource(id = res),
                        contentDescription = if (hasSeeds) "Feed Timmy" else "Timmy",
                        modifier = Modifier
                            .size(148.dp)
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
                            "Charged. Timmy's keeping an eye on the day."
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
 * The point of a shared companion is that neither person can carry the other: Timmy is only as
 * happy as whoever is having the worse day, so abandoning your own plan is visible to someone who
 * will notice. The rules for that live in [SharedCompanion] and are the same wherever the
 * partner's day comes from.
 *
 * What is *not* built yet is the transport. Two phones cannot share anything without something in
 * between, and Timely has no accounts and no server -- so this says so plainly rather than leaving
 * someone waiting for a partner who cannot arrive. Everything else is real: the pairing, the
 * storage, the joint mood.
 */
@Composable
private fun SharedTimmyCard(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    var enteredCode by remember { mutableStateOf("") }
    val isPaired = uiState.pairingCode.isNotBlank()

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
                text = "Share Timmy",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Slate900
            )
        }

        Text(
            text = "Look after one Timmy together. He's only as happy as whichever of you is " +
                "having the worse day — so you both have to keep up.",
            style = MaterialTheme.typography.bodySmall,
            color = Slate500,
            modifier = Modifier.padding(top = 6.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (isPaired) {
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
                            "Read it out to whoever's joining you."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate500,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            uiState.sharedState?.let { shared ->
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = TimmyArt.forMood(shared.mood)),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = shared.summary,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Slate900
                        )
                        Text(
                            text = "Together: ${shared.jointHarmony}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate500
                        )
                    }
                }
            }

            if (!uiState.companionSyncReachesPartner) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Timely can't reach another phone yet — it has no server and no " +
                        "accounts, by design. Your side is being kept ready, and the moment " +
                        "sharing has somewhere to go, this starts working with no setup.",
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
                onValueChange = { enteredCode = PairingCode.normalise(it) },
                label = { Text("Their code") },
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
                LedgerStat("Harmony", "${uiState.harmony.total}%")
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
                                text = if (isEquipped) "Equipped" else if (isUnlocked) "Unlocked" else "🌻 ${item.seedPrice}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isEquipped) AccentIndigo else Slate500
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContractTabContent(uiState: PlannerUiState, viewModel: PlannerViewModel) {
    val progress = uiState.contractProgress
    val alreadyClaimed = uiState.todaysContractRow?.rewardClaimed == true

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 140.dp)
    ) {
        item {
            Text(
                text = "Today's Heist",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = Slate900,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                text = "Clear all 3 objectives for a Golden Seed Drop.",
                style = MaterialTheme.typography.bodyMedium,
                color = Slate500,
                modifier = Modifier.padding(top = 2.dp, bottom = 16.dp)
            )
        }

        item {
            ContractRow("Execute the morning anchor block before noon", progress.morningAnchorDone)
            ContractRow("Zero overlap collisions — travel buffers honored", progress.zeroOverlapsDone)
            ContractRow("Triage or complete all afternoon blocks", progress.afternoonTriageDone)
        }

        item {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = { viewModel.claimContractReward() },
                enabled = progress.allDone && !alreadyClaimed,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("btn_claim_contract"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo, contentColor = Color.White)
            ) {
                Text(
                    text = when {
                        alreadyClaimed -> "Reward Claimed ✓"
                        progress.allDone -> "Claim Golden Seed Drop 🌟"
                        else -> "${progress.completedCount}/3 objectives complete"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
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

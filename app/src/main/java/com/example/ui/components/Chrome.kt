package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.Tab
import com.example.ui.viewmodel.Toast
import kotlinx.coroutines.delay

private data class DockItem(val tab: Tab, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val dockItems = listOf(
    DockItem(Tab.TODAY, "Today", Icons.Outlined.Home, Icons.Rounded.Home),
    DockItem(Tab.CALENDAR, "Calendar", Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
    DockItem(Tab.MAP, "Map", Icons.Outlined.Map, Icons.Rounded.Map),
    DockItem(Tab.FOCUS, "Focus", Icons.Outlined.Timer, Icons.Rounded.Timer)
)

/** Each destination retains a full touch target and an accessible name. */
@Composable
fun BottomDock(current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(horizontal = Space.l, vertical = Space.s)
            .fillMaxWidth().background(TimelyColors.Solid, CircleShape).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        dockItems.forEach { item ->
            val active = item.tab == current
            Row(
                Modifier.weight(if (active) 1.9f else 1f)
                    .heightIn(min = 48.dp).clip(CircleShape)
                    .background(if (active) TimelyColors.TextPrimary else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(item.tab) }
                    .semantics {
                        selected = active
                        contentDescription = item.label
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (active) item.selectedIcon else item.icon, null,
                    tint = if (active) TimelyColors.Inverse else TimelyColors.TextMuted,
                    modifier = Modifier.size(22.dp)
                )
                if (active) {
                    Spacer(Modifier.width(6.dp))
                    Text(item.label, style = TimelyType.Label, color = TimelyColors.Inverse, maxLines = 1)
                }
            }
        }
    }
}

/** 56dp Glass 2 bar with a message and optional Undo; disappears after 6 s. */
@Composable
fun ToastBar(toast: Toast?, onDismiss: (Long) -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(toast?.id) {
        if (toast != null) {
            delay(6_000)
            onDismiss(toast.id)
        }
    }
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn(tween(160)) + slideInVertically(tween(280)) { it / 3 },
        exit = fadeOut(tween(180)),
        modifier = modifier
    ) {
        val t = toast ?: return@AnimatedVisibility
        Row(
            Modifier
                .padding(horizontal = Space.l)
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .glass(RoundedCornerShape(Radii.Button), GlassLevel.Two, blur = true)
                .padding(start = Space.l, end = Space.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(t.message, style = TimelyType.Label, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
            if (t.undo != null) {
                TextAction("Undo", onClick = { t.undo.invoke(); onDismiss(t.id) })
            }
        }
    }
}

/**
 * Glass 3 bottom sheet: top radii 28, handle, 48dp title row with Close.
 *
 * [onDismiss] must remove the sheet: a swipe, scrim tap or Close hides it, and a hidden sheet
 * left in composition keeps an invisible window over the app. Sub-pages pass [onBack], shown as
 * a back arrow, to return to the parent page. System Back also uses it where the platform lets
 * content handle Back first; elsewhere (predictive back on API 33+) it closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelySheet(
    title: String?,
    onDismiss: () -> Unit,
    skipPartiallyExpanded: Boolean = true,
    onBack: (() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = Radii.Modal, topEnd = Radii.Modal),
        containerColor = TimelyColors.Glass3Fallback,
        contentColor = TimelyColors.TextPrimary,
        scrimColor = TimelyColors.Scrim,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(TimelyColors.Control))
            }
        }
    ) {
        BackHandler(enabled = onBack != null) { onBack?.invoke() }
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            if (title != null) {
                Row(
                    Modifier.fillMaxWidth().height(48.dp)
                        .padding(start = if (onBack != null) Space.s else Space.xl, end = Space.s),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onBack != null) IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Text(title, style = TimelyType.TitleM, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
                    IconAction(Icons.Rounded.Close, "Close", onDismiss)
                }
            }
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.xl)
            ) {
                content()
                Spacer(Modifier.height(Space.l))
            }
            if (footer != null) {
                Column(Modifier.padding(start = Space.xl, end = Space.xl, bottom = Space.l, top = Space.s)) { footer() }
            }
        }
    }
}

/** Glass 3 dialog, radius 28, 24 inset. */
@Composable
fun TimelyDialog(
    title: String,
    onDismiss: () -> Unit,
    confirm: String,
    onConfirm: () -> Unit,
    dismiss: String = "Later",
    confirmEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(Space.m)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .glass(RoundedCornerShape(Radii.Modal), GlassLevel.Three)
                .padding(Space.l)
        ) {
            Text(title, style = TimelyType.TitleL, color = TimelyColors.TextPrimary)
            Spacer(Modifier.height(Space.m))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { content() }
            Spacer(Modifier.height(Space.xxl))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton(dismiss, onDismiss)
                Spacer(Modifier.width(Space.s))
                PrimaryButton(confirm, onConfirm, enabled = confirmEnabled)
            }
        }
    }
}

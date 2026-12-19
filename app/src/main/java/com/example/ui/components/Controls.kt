package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType

private val pressEasing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** 52dp white button with inverse label. Busy keeps its width and swaps the icon for a spinner. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    busy: Boolean = false
) {
    val bg = if (enabled) TimelyColors.TextPrimary else TimelyColors.Raised
    val fg = if (enabled) TimelyColors.Inverse else TimelyColors.TextDisabled
    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(Radii.Button))
            .background(bg)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = fg, strokeWidth = 2.dp)
            Spacer(Modifier.width(Space.s))
        } else if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Space.s))
        }
        Text(text, style = TimelyType.BodyStrong, color = fg, textAlign = TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val fg = if (enabled) TimelyColors.TextPrimary else TimelyColors.TextDisabled
    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(Radii.Button))
            .border(1.dp, if (enabled) TimelyColors.Control else TimelyColors.Raised, RoundedCornerShape(Radii.Button))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Space.s))
        }
        Text(text, style = TimelyType.BodyStrong, color = fg, textAlign = TextAlign.Center)
    }
}

/** Text-only action with a 48dp target. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(Radii.Small))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.m),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = TimelyType.BodyStrong, color = if (enabled) TimelyColors.TextPrimary else TimelyColors.TextDisabled)
    }
}

/** 48x48 icon target. */
@Composable
fun IconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = TimelyColors.TextPrimary,
    enabled: Boolean = true,
    size: Dp = 24.dp
) {
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (enabled) tint else TimelyColors.TextDisabled, modifier = Modifier.size(size))
    }
}

/** 32dp raised capsule. Selected inverts to white. */
@Composable
fun TimelyChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val bg by animateColorAsState(if (selected) TimelyColors.Accent else TimelyColors.Raised, tween(160, easing = pressEasing), label = "chip")
    val fg = if (selected) TimelyColors.Inverse else TimelyColors.TextPrimary
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(if (onClick != null) Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            ).semantics { this.selected = selected } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .heightIn(min = 32.dp)
                .clip(CircleShape)
                .background(bg)
                .padding(horizontal = Space.m),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, style = TimelyType.Label, color = fg, maxLines = 1)
        }
    }
}

/** 48dp well capsule with equal slots; selected slot is a raised 40dp capsule. */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(TimelyColors.Well)
            .padding(4.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val bg by animateColorAsState(if (isSelected) TimelyColors.Raised else Color.Transparent, tween(160, easing = pressEasing), label = "seg")
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable(role = Role.Tab) { onSelect(option) }
                    .semantics { this.selected = isSelected },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(option),
                    style = if (isSelected) TimelyType.Label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) else TimelyType.Label,
                    color = if (isSelected) TimelyColors.Accent else TimelyColors.TextMuted,
                    maxLines = 1
                )
            }
        }
    }
}

/** Top bar: Title L on the left, trailing 48dp actions. */
@Composable
fun TopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(start = if (onBack != null) Space.xs else Space.Gutter, end = Space.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            Spacer(Modifier.width(Space.xs))
        }
        Text(title, style = TimelyType.TitleL, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** 32dp initials avatar in a 48dp target; opens Profile. */
@Composable
fun Avatar(name: String, onClick: () -> Unit) {
    val initials = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Profile" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(TimelyColors.Raised)
                .border(1.dp, TimelyColors.Hairline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (initials.isEmpty()) {
                Icon(Icons.Rounded.Person, null, tint = TimelyColors.TextSecondary, modifier = Modifier.size(18.dp))
            } else {
                Text(initials, style = TimelyType.Caption, color = TimelyColors.TextPrimary)
            }
        }
    }
}

/** Collapsible 48dp group heading with a count. */
@Composable
fun SectionHeader(title: String, count: Int? = null, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = TimelyType.Label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = TimelyColors.TextSecondary)
        if (count != null) {
            Spacer(Modifier.width(Space.s))
            Text("$count", style = TimelyType.Label, color = TimelyColors.TextMuted)
        }
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {}
) {
    Column(
        modifier.fillMaxWidth().heightIn(min = 200.dp).padding(Space.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = TimelyColors.TextMuted, modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(Space.m))
        Text(title, style = TimelyType.TitleM, color = TimelyColors.TextPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.xs))
        Text(body, style = TimelyType.Body, color = TimelyColors.TextSecondary, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(Space.l))
            SecondaryButton(action, onAction)
        }
    }
}

/** 56-64dp settings-style row with optional value and trailing content. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = 60.dp,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Space.l, vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = TimelyColors.TextSecondary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(Space.l))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
            if (!supporting.isNullOrBlank()) {
                Text(supporting, style = TimelyType.Label, color = TimelyColors.TextMuted)
            }
        }
        trailing()
    }
}

@Composable
fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, supporting: String? = null) {
    // The row is the one switch target, so screen readers announce a single labelled switch.
    ListRow(title, Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange), supporting = supporting) {
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = TimelyColors.Inverse,
                checkedTrackColor = TimelyColors.Accent,
                uncheckedThumbColor = TimelyColors.Control,
                uncheckedTrackColor = TimelyColors.Well,
                uncheckedBorderColor = TimelyColors.Control
            )
        )
    }
}

/** Card with the Glass 1 treatment and 16dp inset. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(Space.l),
    content: @Composable () -> Unit
) {
    Box(
        modifier
            .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding)
    ) { content() }
}

/** -/+ stepper for minutes. */
@Composable
fun Stepper(value: Int, onChange: (Int) -> Unit, range: IntRange, step: Int, format: (Int) -> String) =
    Stepper(value, onChange, range, step, "", format)

/** Same, with [label] ("duration") appended to the Decrease/Increase descriptions so each pair is distinct. */
@Composable
fun Stepper(value: Int, onChange: (Int) -> Unit, range: IntRange, step: Int, label: String, format: (Int) -> String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.Rounded.Remove, "Decrease${if (label.isEmpty()) "" else " $label"}", { onChange((value - step).coerceIn(range)) }, enabled = value > range.first)
        Text(format(value), style = TimelyType.MonoS, color = TimelyColors.TextPrimary, modifier = Modifier.widthIn(min = 64.dp), textAlign = TextAlign.Center)
        IconAction(Icons.Rounded.Add, "Increase${if (label.isEmpty()) "" else " $label"}", { onChange((value + step).coerceIn(range)) }, enabled = value < range.last)
    }
}

@Composable
fun ProvideContentColor(color: Color, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalContentColor provides color, content = content)

package io.github.androidpad

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun GestureSettings(
    assignments: Map<SwipeDirection, KeyChord>,
    onChange: (SwipeDirection, KeyChord?) -> Unit,
    onClose: () -> Unit,
) {
    var editingDirection by remember { mutableStateOf<SwipeDirection?>(null) }
    var draftKey by remember { mutableStateOf<GestureKey?>(null) }
    var draftModifierMask by remember { mutableStateOf(0) }
    val isEditing = editingDirection != null
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    fun cancelEditing() {
        editingDirection = null
        draftKey = null
        draftModifierMask = 0
    }

    BackHandler {
        if (isEditing) cancelEditing() else onClose()
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(AndroidPadPalette.Panel)
            .safeDrawingPadding()
            .padding(horizontal = if (isLandscape) 12.dp else 16.dp, vertical = if (isLandscape) 6.dp else 12.dp),
    ) {
        val direction = editingDirection
        if (direction == null) {
            if (isLandscape) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(span = { GridItemSpan(2) }) {
                        SettingsHeader(
                            title = "Swipe shortcuts",
                            actionLabel = "Close",
                            onAction = onClose,
                        )
                    }
                    item(span = { GridItemSpan(2) }) {
                        SettingsText(
                            "Assign a key to each swipe. Shortcuts are sent to your Mac or iPad as a Bluetooth keyboard.",
                            color = AndroidPadPalette.Muted,
                        )
                    }
                    items(SwipeDirection.values().toList(), key = { it.name }) { direction ->
                        val chord = assignments[direction]
                        SettingsRow(
                            title = direction.label,
                            value = chord?.let(::formatChord) ?: "None",
                            selected = false,
                            onClick = {
                                draftKey = chord?.key
                                draftModifierMask = chord?.modifierMask ?: 0
                                editingDirection = direction
                            },
                        )
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        SettingsHeader(
                            title = "Swipe shortcuts",
                            actionLabel = "Close",
                            onAction = onClose,
                        )
                    }
                    item {
                        SettingsText(
                            "Assign a key to each swipe. Shortcuts are sent to your Mac or iPad as a Bluetooth keyboard.",
                            color = AndroidPadPalette.Muted,
                        )
                    }
                    items(SwipeDirection.values().toList(), key = { it.name }) { direction ->
                        val chord = assignments[direction]
                        SettingsRow(
                            title = direction.label,
                            value = chord?.let(::formatChord) ?: "None",
                            selected = false,
                            onClick = {
                                draftKey = chord?.key
                                draftModifierMask = chord?.modifierMask ?: 0
                                editingDirection = direction
                            },
                        )
                    }
                }
            }
        } else {
            SettingsHeader(
                title = "${direction.label} shortcut",
                actionLabel = "Cancel",
                onAction = ::cancelEditing,
            )
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = if (isLandscape) 4.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 10.dp),
            ) {
                item {
                    SettingsText("Select one or more modifier keys. Changes take effect when you save.", color = AndroidPadPalette.Muted)
                }
                item { SettingsText("iPad presets", bold = true) }
                items(IPAD_SHORTCUT_PRESETS, key = { it.label }) { preset ->
                    val selected = draftKey == preset.chord.key && draftModifierMask == preset.chord.modifierMask
                    SettingsRow(
                        title = preset.label,
                        value = formatChord(preset.chord),
                        selected = selected,
                        onClick = {
                            draftKey = preset.chord.key
                            draftModifierMask = preset.chord.modifierMask
                        },
                    )
                }
                item { SettingsText("Modifier keys", bold = true) }
                items(GestureModifier.values().toList(), key = { it.name }) { modifierKey ->
                    val selected = draftModifierMask and modifierKey.mask != 0
                    SettingsRow(
                        title = modifierKey.label,
                        value = if (selected) "Selected" else "Off",
                        selected = selected,
                        onClick = {
                            draftModifierMask = if (selected) {
                                draftModifierMask and modifierKey.mask.inv()
                            } else {
                                draftModifierMask or modifierKey.mask
                            }
                        },
                    )
                }
                item { SettingsText("Key to send", bold = true) }
                items(GestureKey.entries, key = { it.name }) { key ->
                    val selected = draftKey == key
                    SettingsRow(
                        title = key.label,
                        value = if (selected) "Selected" else "",
                        selected = selected,
                        onClick = { draftKey = key },
                    )
                }
            }
            SettingsText(draftKey?.let { formatChord(KeyChord(it, draftModifierMask)) } ?: "None")
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsButton(
                    label = "Clear",
                    modifier = Modifier.weight(1f),
                    emphasized = false,
                    onClick = {
                        draftKey = null
                        draftModifierMask = 0
                    },
                )
                SettingsButton(
                    label = "Save",
                    modifier = Modifier.weight(1f),
                    emphasized = true,
                    onClick = {
                        onChange(direction, draftKey?.let { KeyChord(it, draftModifierMask) })
                        cancelEditing()
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingsHeader(title: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsText(title, size = 23, bold = true)
        SettingsButton(label = actionLabel, emphasized = false, onClick = onAction)
    }
}

@Composable
private fun SettingsRow(
    title: String,
    value: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) AndroidPadPalette.Pressed else AndroidPadPalette.Surface)
            .border(1.dp, AndroidPadPalette.Line, RoundedCornerShape(12.dp))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = listOf(title, value).filter(String::isNotBlank).joinToString(", ")
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsText(title, bold = true, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) {
            SettingsText(value, color = if (selected) AndroidPadPalette.Accent else AndroidPadPalette.Muted)
        }
    }
}

@Composable
private fun SettingsButton(
    label: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (emphasized) AndroidPadPalette.Action else AndroidPadPalette.Surface)
            .border(1.dp, if (emphasized) AndroidPadPalette.Action else AndroidPadPalette.Line, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        SettingsText(label, color = if (emphasized) AndroidPadPalette.Panel else AndroidPadPalette.Text, bold = true)
    }
}

@Composable
private fun SettingsText(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 15,
    color: Color = AndroidPadPalette.Text,
    bold: Boolean = false,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = size.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        ),
    )
}

private fun formatChord(chord: KeyChord): String {
    val modifiers = GestureModifier.values()
        .filter { chord.modifierMask and it.mask != 0 }
        .joinToString("+") { it.label }
    return listOf(modifiers, chord.key.label).filter(String::isNotBlank).joinToString("+")
}

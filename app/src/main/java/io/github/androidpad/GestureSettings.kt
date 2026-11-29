package io.github.androidpad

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.safeDrawingPadding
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val GestureSettingsBackground = Color(0xFFF3F5F8)
private val GestureSettingsInk = Color(0xFF18212F)
private val GestureSettingsMuted = Color(0xFF536175)
private val GestureSettingsAccent = Color(0xFF2457BD)
private val GestureSettingsLine = Color(0xFFD8DFE8)
private val GestureSettingsSelected = Color(0xFFDCE7FE)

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
            .background(GestureSettingsBackground)
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val direction = editingDirection
        if (direction == null) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    SettingsHeader(
                        title = "スワイプ操作",
                        actionLabel = "閉じる",
                        onAction = onClose,
                    )
                }
                item {
                    SettingsText(
                        "上下左右のスワイプにキーを割り当てます。操作はBluetoothキーボードとしてMacに送信されます。",
                        color = GestureSettingsMuted,
                    )
                }
                items(SwipeDirection.values().toList(), key = { it.name }) { direction ->
                    val chord = assignments[direction]
                    SettingsRow(
                        title = direction.label,
                        value = chord?.let(::formatChord) ?: "割り当てなし",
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
            SettingsHeader(
                title = "${direction.label}のキー",
                actionLabel = "キャンセル",
                onAction = ::cancelEditing,
            )
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    SettingsText("修飾キーは複数選べます。キーと修飾キーの変更は保存するまで反映されません。", color = GestureSettingsMuted)
                }
                item { SettingsText("修飾キー", bold = true) }
                items(GestureModifier.values().toList(), key = { it.name }) { modifierKey ->
                    val selected = draftModifierMask and modifierKey.mask != 0
                    SettingsRow(
                        title = modifierKey.label,
                        value = if (selected) "選択中" else "オフ",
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
                item { SettingsText("送信するキー", bold = true) }
                items(GestureKey.entries, key = { it.name }) { key ->
                    val selected = draftKey == key
                    SettingsRow(
                        title = key.label,
                        value = if (selected) "選択中" else "",
                        selected = selected,
                        onClick = { draftKey = key },
                    )
                }
            }
            SettingsText(draftKey?.let { formatChord(KeyChord(it, draftModifierMask)) } ?: "割り当てなし")
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsButton(
                    label = "割り当てをクリア",
                    modifier = Modifier.weight(1f),
                    emphasized = false,
                    onClick = {
                        draftKey = null
                        draftModifierMask = 0
                    },
                )
                SettingsButton(
                    label = "保存",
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
            .background(if (selected) GestureSettingsSelected else Color.White)
            .border(1.dp, GestureSettingsLine, RoundedCornerShape(12.dp))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = listOf(title, value).filter(String::isNotBlank).joinToString("、")
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsText(title, bold = true, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) {
            SettingsText(value, color = if (selected) GestureSettingsAccent else GestureSettingsMuted)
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
            .background(if (emphasized) GestureSettingsAccent else Color.White)
            .border(1.dp, if (emphasized) GestureSettingsAccent else GestureSettingsLine, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        SettingsText(label, color = if (emphasized) Color.White else GestureSettingsInk, bold = true)
    }
}

@Composable
private fun SettingsText(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 15,
    color: Color = GestureSettingsInk,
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

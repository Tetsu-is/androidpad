package io.github.androidpad

enum class SwipeDirection(val label: String) {
    Up("Up"), Down("Down"), Left("Left"), Right("Right"),
}

enum class GestureModifier(val label: String, val mask: Int) {
    Control("Control", 1),
    Shift("Shift", 2),
    Option("Option", 4),
    Command("Command", 8),
}

enum class GestureKey(val label: String, val usage: Int) {
    Up("↑", 0x52), Down("↓", 0x51), Left("←", 0x50), Right("→", 0x4F),
    Enter("Return", 0x28), Escape("Esc", 0x29), Tab("Tab", 0x2B), Space("Space", 0x2C),
    Backspace("Delete", 0x2A), ForwardDelete("Forward Delete", 0x4C),
    Home("Home", 0x4A), End("End", 0x4D), PageUp("Page Up", 0x4B), PageDown("Page Down", 0x4E),
    A("A", 0x04), B("B", 0x05), C("C", 0x06), D("D", 0x07), E("E", 0x08), F("F", 0x09),
    G("G", 0x0A), H("H", 0x0B), I("I", 0x0C), J("J", 0x0D), K("K", 0x0E), L("L", 0x0F),
    M("M", 0x10), N("N", 0x11), O("O", 0x12), P("P", 0x13), Q("Q", 0x14), R("R", 0x15),
    S("S", 0x16), T("T", 0x17), U("U", 0x18), V("V", 0x19), W("W", 0x1A), X("X", 0x1B),
    Y("Y", 0x1C), Z("Z", 0x1D),
    Digit0("0", 0x27), Digit1("1", 0x1E), Digit2("2", 0x1F), Digit3("3", 0x20),
    Digit4("4", 0x21), Digit5("5", 0x22), Digit6("6", 0x23), Digit7("7", 0x24),
    Digit8("8", 0x25), Digit9("9", 0x26),
    F1("F1", 0x3A), F2("F2", 0x3B), F3("F3", 0x3C), F4("F4", 0x3D),
    F5("F5", 0x3E), F6("F6", 0x3F), F7("F7", 0x40), F8("F8", 0x41),
    F9("F9", 0x42), F10("F10", 0x43), F11("F11", 0x44), F12("F12", 0x45),
    Minus("-", 0x2D), Equal("=", 0x2E), LeftBracket("[", 0x2F), RightBracket("]", 0x30),
    Backslash("Backslash", 0x31), Semicolon(";", 0x33), Apostrophe("'", 0x34),
    Grave("Backtick", 0x35), Comma(",", 0x36), Period(".", 0x37), Slash("/", 0x38),
}

data class KeyChord(val key: GestureKey, val modifierMask: Int = 0)

data class ShortcutPreset(val label: String, val chord: KeyChord)

private val COMMAND = GestureModifier.Command.mask

// Shortcuts that work on iPadOS, where Control+arrow Spaces switching does not exist.
val IPAD_SHORTCUT_PRESETS = listOf(
    ShortcutPreset("Home Screen", KeyChord(GestureKey.H, COMMAND)),
    ShortcutPreset("App Switcher (next app)", KeyChord(GestureKey.Tab, COMMAND)),
    ShortcutPreset("Previous app", KeyChord(GestureKey.Tab, COMMAND or GestureModifier.Shift.mask)),
    ShortcutPreset("Spotlight Search", KeyChord(GestureKey.Space, COMMAND)),
    ShortcutPreset("Show/Hide Dock", KeyChord(GestureKey.D, COMMAND or GestureModifier.Option.mask)),
    ShortcutPreset("Back", KeyChord(GestureKey.LeftBracket, COMMAND)),
    ShortcutPreset("Forward", KeyChord(GestureKey.RightBracket, COMMAND)),
    ShortcutPreset("Previous tab", KeyChord(GestureKey.LeftBracket, COMMAND or GestureModifier.Shift.mask)),
    ShortcutPreset("Next tab", KeyChord(GestureKey.RightBracket, COMMAND or GestureModifier.Shift.mask)),
    ShortcutPreset("Screenshot", KeyChord(GestureKey.Digit3, COMMAND or GestureModifier.Shift.mask)),
)

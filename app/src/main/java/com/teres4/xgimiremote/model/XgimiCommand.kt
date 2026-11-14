package com.teres4.xgimiremote.model

enum class XgimiCommand(
    val commandKey: String,
    val displayName: String,
    val keyCode: Int? = null,
    val strParam: String? = null,
    val actionCode: Int = 20001,
) {
    POWER_OFF("poweroff", "Power Off", keyCode = 26, strParam = "poweroff"),
    VOLUME_UP("volumeup", "Volume Up", keyCode = 24, strParam = "volumeup"),
    VOLUME_DOWN("volumedown", "Volume Down", keyCode = 25, strParam = "volumedown"),
    VOLUME_MUTE("volumemute", "Mute", keyCode = 164, strParam = "volumemute"),
    UP("up", "Up", keyCode = 19, strParam = "up"),
    DOWN("down", "Down", keyCode = 20, strParam = "down"),
    LEFT("left", "Left", keyCode = 21, strParam = "left"),
    RIGHT("right", "Right", keyCode = 22, strParam = "right"),
    OK("ok", "OK / Center", keyCode = 23, strParam = "ok"),
    HOME("home", "Home", keyCode = 3, strParam = "home"),
    BACK("back", "Back", keyCode = 4, strParam = "back"),
    MENU("menu", "Menu", keyCode = 82, strParam = "menu"),
    AUTOFOCUS("autofocus", "Auto Focus", strParam = "autofocus"),
    MANUAL_FOCUS_LEFT("manual_focus_left", "Focus -", strParam = "manual_focus_left"),
    MANUAL_FOCUS_RIGHT("manual_focus_right", "Focus +", strParam = "manual_focus_right"),
    CHOOSE_SOURCE("choose_source", "Source", keyCode = 178, strParam = "choose_source");

    /**
     * Builds a list of candidate JSON payloads for XGIMI network remote protocol.
     */
    fun buildJsonPayloads(): List<String> {
        val payloads = mutableListOf<String>()

        // 1. Primary combined JSON
        if (keyCode != null && strParam != null) {
            payloads.add("{\"action\":$actionCode,\"key_code\":$keyCode,\"str_param\":\"$strParam\"}")
            payloads.add("{\"action\":$actionCode,\"key_code\":$keyCode,\"mode\":0}")
            payloads.add("{\"action\":$actionCode,\"key_code\":$keyCode,\"click\":1}")
            payloads.add("{\"action\":$actionCode,\"key_code\":$keyCode}")
            payloads.add("{\"action\":$actionCode,\"str_param\":\"$strParam\"}")
            payloads.add("{\"msg_type\":$actionCode,\"key_code\":$keyCode}")
            payloads.add("{\"action_id\":$actionCode,\"key_code\":$keyCode}")
        } else if (keyCode != null) {
            payloads.add("{\"action\":$actionCode,\"key_code\":$keyCode}")
            payloads.add("{\"action\":$actionCode,\"key_code\":$keyCode,\"mode\":0}")
            payloads.add("{\"msg_type\":$actionCode,\"key_code\":$keyCode}")
        } else if (strParam != null) {
            payloads.add("{\"action\":$actionCode,\"str_param\":\"$strParam\"}")
            payloads.add("{\"action\":20000,\"str_param\":\"$strParam\"}")
            payloads.add("{\"action\":$actionCode,\"key\":\"$strParam\"}")
        }

        // 2. Alternate key codes for OK (66) and MENU (139)
        if (this == OK) {
            payloads.add("{\"action\":$actionCode,\"key_code\":66,\"str_param\":\"ok\"}")
            payloads.add("{\"action\":$actionCode,\"key_code\":66}")
            payloads.add("{\"action\":$actionCode,\"key_code\":66,\"mode\":0}")
        } else if (this == MENU) {
            payloads.add("{\"action\":$actionCode,\"key_code\":139,\"str_param\":\"menu\"}")
            payloads.add("{\"action\":$actionCode,\"key_code\":139}")
            payloads.add("{\"action\":$actionCode,\"key_code\":139,\"mode\":0}")
        }

        // 3. Special cases for focus / autofocus
        if (this == AUTOFOCUS) {
            payloads.add("{\"action\":30001,\"str_param\":\"autofocus\"}")
            payloads.add("{\"action\":20002,\"str_param\":\"autofocus\"}")
        } else if (this == MANUAL_FOCUS_LEFT) {
            payloads.add("{\"action\":20002,\"str_param\":\"focus_out\"}")
            payloads.add("{\"action\":20001,\"str_param\":\"focus_left\"}")
        } else if (this == MANUAL_FOCUS_RIGHT) {
            payloads.add("{\"action\":20002,\"str_param\":\"focus_in\"}")
            payloads.add("{\"action\":20001,\"str_param\":\"focus_right\"}")
        }

        // 4. Legacy raw payload fallback
        if (strParam != null) {
            payloads.add(strParam)
        }

        return payloads.distinct()
    }

    val udpPayload: String
        get() = strParam ?: commandKey

    companion object {
        fun fromKey(key: String): XgimiCommand? =
            entries.firstOrNull { it.commandKey.equals(key, ignoreCase = true) }
    }
}

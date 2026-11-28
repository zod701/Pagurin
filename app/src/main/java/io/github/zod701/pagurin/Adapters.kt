package io.github.zod701.pagurin

import androidx.annotation.StringRes
import org.json.JSONObject

// A value and how it reads: a string resource, or as the text itself where no words need translating. marker: for a value only some hosts take, text the host
// library holds when it does (as Setting.marker); a host without it is not offered the value
data class Choice(val value: String, @StringRes val label: Int = 0, val text: String = value, val marker: String? = null)

// One setting a kind of port reads at its start. inEnv: a row of env.txt, else of settings.txt (nx2android's two files).
// marker: text the host library holds when it reads this setting, as a C string; a host without it gets no row for the setting. info: what it does, where its name
// does not tell (the settings tab's ⓘ)
data class Setting(val key: String, @StringRes val label: Int, @StringRes val group: Int, val inEnv: Boolean, val choices: List<Choice>, val marker: String, @StringRes val info: Int = 0)

// How a kind of port's saves are reached: HOST_REQUEST, through the host's own save manager (a request file, then a start); NONE, not from Pagurin
enum class SaveMode { HOST_REQUEST, NONE }

// What Pagurin knows about one kind of port: the file that marks its game folder, what can be set and what the host does when it is not, how its saves and GPU drivers
// are reached. Each kind is studied once, for all its games; a game of a kind Pagurin does not know is not listed
interface Adapter {
    val kind: String
    val manifest: String
    val settings: List<Setting>
    fun hostDefault(key: String): String
    val saves: SaveMode
    val driverMarker: String?   // a host holding it takes the GPU driver Pagurin names; null: the kind takes none

    // A word of the kind's own that a game carries on its card and overview, from its manifest; null: the kind has none
    @StringRes fun badge(manifest: JSONObject): Int? = null

    // The settings as they apply to one game, from its manifest: a choice the game lacks dropped, a setting with fewer than two choices left out
    fun gameSettings(manifest: JSONObject): List<Setting> = settings

    val languageKey: String? get() = null   // the setting the app's game language sets (Store.setGameLanguage), its values GAME_LANGUAGES' codes; null: none

    // env.txt rows a chosen value needs beside its own; settings: the game's
    fun envRows(settings: List<Setting>, chosen: Map<String, String>): List<String> = emptyList()

    // settings.txt rows from a game's values, and its values from settings.txt rows: for a host that keeps several settings in one row
    fun toFile(values: Map<String, String>): Map<String, String> = values
    fun fromFile(rows: Map<String, String>): Map<String, String> = rows

    // The settings, the values with a marker ("key=value") and the driver ("driver") this host reads: the markers found in its library
    fun hostKnows(host: ByteArray): Set<String> =
        (settings.filter { contains(host, it.marker) }.map { it.key } + settings.flatMap { s -> s.choices.filter { c -> c.marker?.let { contains(host, it) } == true }.map { "${s.key}=${it.value}" } } +
            listOfNotNull("driver".takeIf { driverMarker != null && contains(host, driverMarker!!) })).toSet()

    companion object {
        fun contains(hay: ByteArray, text: String): Boolean {
            val needle = (text + '\u0000').toByteArray(Charsets.ISO_8859_1)   // whole C strings only: DM_VK_PASS_SPLIT is not found in DM_VK_PASS_SPLIT_DEPTH
            outer@ for (i in 0..hay.size - needle.size) { for (k in needle.indices) if (hay[i + k] != needle[k]) continue@outer; return true }
            return false
        }
    }
}

private val ON_OFF = listOf(Choice("1", R.string.on), Choice("0", R.string.off))

// The frame rate counter's rows, a value each in Pagurin and a bit each of settings.txt's fps_rows (overlay_layout.h FPSO_FPS .. FPSO_GRAPH)
private val FPS_ROWS = listOf("fps_rows.fps" to 1, "fps_rows.soc" to 2, "fps_rows.bat" to 4, "fps_rows.driver" to 8, "fps_rows.graph" to 16)

// The languages a Switch game can have, in its control data's order (nx2android's nacp.py LANGUAGES), each named in its own language: the app's game language
// and nx2android's DM_LANG choose among them
val GAME_LANGUAGES = listOf("en-US" to "English (US)", "en-GB" to "English (UK)", "ja" to "日本語", "fr" to "Français", "de" to "Deutsch",
    "es-419" to "Español (Latinoamérica)", "es" to "Español", "it" to "Italiano", "nl" to "Nederlands", "fr-CA" to "Français (Canada)", "pt" to "Português",
    "ru" to "Русский", "ko" to "한국어", "zh-Hant" to "繁體中文", "zh-Hans" to "简体中文", "pt-BR" to "Português (Brasil)").map { (code, name) -> Choice(code, text = name) }

// Ports made with nx2android: a data pack with nx2a-data.json, its host run by Pagurin's stub. The settings are what its host reads at its start
// (front_android.c settings_load reads settings.txt, gfx_vk_exec.c and perf_android.c read env.txt's switches), nothing the engine lacks
object Nx2Android : Adapter {
    override val kind = "nx2android"
    override val manifest = "nx2a-data.json"
    override val saves = SaveMode.HOST_REQUEST
    override val driverMarker = "DM_VK_DRIVER"
    override val settings = listOf(
        Setting("docked", R.string.setting_docked, R.string.group_display, false, listOf(Choice("0", R.string.mode_handheld), Choice("1", R.string.mode_docked)), "docked=%d", info = R.string.info_docked),
        // The picture upscaled into a larger window (gfx_vk_present.c, SGSR 1.0), and its sharpening in steps of 25
        Setting("sr", R.string.setting_sr, R.string.group_display, false, ON_OFF, "sr=%d", info = R.string.info_sr),
        Setting("sharpness", R.string.setting_sharpness, R.string.group_display, false, (0..100 step 25).map { Choice("$it", text = "$it%") }, "sharpness=%d", info = R.string.info_sharpness),
        // The frame rate counter, its rows (one bit each of fps_rows, which toFile and fromFile pack and unpack) and its look (overlay_layout.h FPSO_*)
        Setting("fps", R.string.setting_fps, R.string.group_fps, false, ON_OFF, "fps=%d"),
        Setting(FPS_ROWS[0].first, R.string.fps_row_fps, R.string.group_fps, false, ON_OFF, "fps_rows=%d"),
        Setting(FPS_ROWS[1].first, R.string.fps_row_soc, R.string.group_fps, false, ON_OFF, "fps_rows=%d"),
        Setting(FPS_ROWS[2].first, R.string.fps_row_bat, R.string.group_fps, false, ON_OFF, "fps_rows=%d"),
        Setting(FPS_ROWS[3].first, R.string.fps_row_drv, R.string.group_fps, false, ON_OFF, "fps_rows=%d"),
        Setting(FPS_ROWS[4].first, R.string.fps_row_graph, R.string.group_fps, false, ON_OFF, "fps_rows=%d"),
        Setting("fps_pos", R.string.fps_pos, R.string.group_fps, false,
            listOf(R.string.fps_pos_tl, R.string.fps_pos_tr, R.string.fps_pos_bl, R.string.fps_pos_br).mapIndexed { i, l -> Choice("$i", l) }, "fps_pos=%d"),
        Setting("fps_colour", R.string.fps_colour, R.string.group_fps, false,
            listOf(R.string.fps_white, R.string.fps_yellow, R.string.fps_green, R.string.fps_cyan, R.string.fps_magenta).mapIndexed { i, l -> Choice("$i", l) }, "fps_colour=%d"),
        Setting("fps_outline", R.string.fps_outline, R.string.group_fps, false,
            listOf(R.string.fps_box, R.string.fps_none, R.string.fps_thin, R.string.fps_medium, R.string.fps_thick).mapIndexed { i, l -> Choice("$i", l) }, "fps_outline=%d"),
        Setting("fps_size", R.string.fps_size, R.string.group_fps, false,
            listOf(R.string.fps_small, R.string.fps_normal, R.string.fps_large, R.string.fps_xl).mapIndexed { i, l -> Choice("$i", l) }, "fps_size=%d"),
        Setting("overlay", R.string.setting_overlay, R.string.group_gamepad, false, listOf(Choice("1", R.string.overlay_show), Choice("0", R.string.overlay_hide)), "overlay=%d"),
        Setting("opacity", R.string.setting_opacity, R.string.group_gamepad, false, (20..80 step 5).map { Choice("$it", text = "$it%") }, "opacity=%d"),
        // The touch sticks' area: their circles, or half the screen each (overlay_layout.h dm_overlay_stick_zone)
        Setting("stick_zone", R.string.setting_stick_zone, R.string.group_gamepad, false, listOf(Choice("0", R.string.zone_circle), Choice("1", R.string.zone_half)), "stick_zone=%d", info = R.string.info_stick_zone),
        // The on-screen menu button; without it Back opens the menu (front_android.c g_menu_btn, read after env.txt; porter --no-menu-button)
        Setting("DM_MENU_BUTTON", R.string.setting_menu_button, R.string.group_gamepad, true, listOf(Choice("1", R.string.overlay_show), Choice("0", R.string.overlay_hide)), "DM_MENU_BUTTON", info = R.string.info_menu_button),
        // A controller's face buttons by their position (the Switch's layout) or by their label (front_android.c pad_labels, the pause menu's Face buttons row)
        Setting("labels", R.string.setting_face_buttons, R.string.group_controller, false, listOf(Choice("0", R.string.pad_position), Choice("1", R.string.pad_label)), "labels=%d", info = R.string.info_labels),
        // Each controller a player of its own, or every controller player 1 (front_android.c pad_player)
        Setting("DM_PAD_MERGE", R.string.setting_pad_merge, R.string.group_controller, true, listOf(Choice("0", R.string.pad_each), Choice("1", R.string.pad_merged)), "DM_PAD_MERGE", info = R.string.info_pad_merge),
        Setting("rumble", R.string.setting_rumble, R.string.group_controller, false, ON_OFF, "rumble=%d"),
        // The GPU at its highest clock: always, while frames miss the display, or while the game is held below its target (perf_android.c gpu_turbo, dm_pacing.c).
        // The marker is a log line of the hosts that know auto: the first hosts with DM_GPU_TURBO read auto as 0, and hosts before 2026-11-22 read need as 0
        Setting("DM_GPU_TURBO", R.string.setting_gpu_turbo, R.string.group_performance, true,
            listOf(Choice("0", R.string.off), Choice("1", R.string.on), Choice("auto", R.string.turbo_auto), Choice("need", R.string.turbo_need)),
            "[perf] DM_GPU_TURBO=auto: off (GPU %.1f ms at the highest clock)", info = R.string.info_gpu_turbo),
        // need: the fastest cores only while the replay is slow (perf_android.c replay_need, from 2026-11-22); an older host reads it as the big cores
        Setting("DM_PIN_REPLAY", R.string.setting_pin_replay, R.string.group_performance, true,
            listOf(Choice("0", R.string.off), Choice("big", R.string.pin_big), Choice("prime", R.string.pin_prime), Choice("need", R.string.pin_need)), "DM_PIN_REPLAY", info = R.string.info_pin_replay),
        Setting("DM_VK_PASS_SPLIT", R.string.setting_pass_split, R.string.group_advanced, true, listOf(Choice("0", R.string.off), Choice("64"), Choice("128"), Choice("256")), "DM_VK_PASS_SPLIT", info = R.string.info_pass_split),
        Setting("DM_VK_PASS_SPLIT_DEPTH", R.string.setting_pass_split_depth, R.string.group_advanced, true, ON_OFF, "DM_VK_PASS_SPLIT_DEPTH", info = R.string.info_pass_split_depth),
        Setting("DM_VK_SETSPLIT", R.string.setting_set_split, R.string.group_advanced, true, ON_OFF, "DM_VK_SETSPLIT", info = R.string.info_set_split),
        // The language the game is told the system has (hle_oe.c GetDesiredLanguage and GetRegionCode answer from DM_LANG). system: the device's, picked among the
        // game's at start (front_android.c select_game_language); an older host would hand the game "system" itself
        Setting("DM_LANG", R.string.setting_language, R.string.group_system, true,
            listOf(Choice("system", R.string.lang_system, marker = "[locale] Android %s -> game %s")) + GAME_LANGUAGES, "DM_LANG", info = R.string.info_language),
    )
    override val languageKey get() = "DM_LANG"

    // What the host does without the row (front_android.c g_set_*, hle_oe.c: docked unless the profile says otherwise, gfx_vk_exec.c, perf_android.c)
    private val defaults = mapOf("docked" to "1", "overlay" to "1", "opacity" to "60", "rumble" to "1", "labels" to "0", "fps" to "0",
        "sr" to "0", "sharpness" to "0", "stick_zone" to "0", "DM_MENU_BUTTON" to "1", "DM_PAD_MERGE" to "0", "DM_GPU_TURBO" to "0",
        "DM_VK_PASS_SPLIT" to "0", "DM_VK_PASS_SPLIT_DEPTH" to "0", "DM_VK_SETSPLIT" to "0", "DM_PIN_REPLAY" to "0", "DM_LANG" to "en-US",
        "fps_pos" to "0", "fps_colour" to "0", "fps_outline" to "0", "fps_size" to "1") + fromFile(mapOf("fps_rows" to "7"))   // FPSO_DEFAULT: FPS, SOC and BAT rows
    override fun hostDefault(key: String) = defaults.getValue(key)

    override fun toFile(values: Map<String, String>): Map<String, String> {
        if (FPS_ROWS.none { it.first in values }) return values
        return values - FPS_ROWS.map { it.first }.toSet() + ("fps_rows" to FPS_ROWS.sumOf { (k, bit) -> if (values[k] == "1") bit else 0 }.toString())
    }
    override fun fromFile(rows: Map<String, String>): Map<String, String> {
        val packed = rows["fps_rows"]?.toIntOrNull() ?: return rows
        return rows - "fps_rows" + FPS_ROWS.map { (k, bit) -> k to if (packed and bit != 0) "1" else "0" }
    }

    // The languages the game has, which the import tool reads from its control data (pagurin.languages): a language it lacks is not offered, as in the
    // engine's own launchers (settings.py). Unknown (a port taken from an installed app, or an older import): no language row
    override fun gameSettings(manifest: JSONObject): List<Setting> {
        val has = manifest.optJSONObject("pagurin")?.optJSONArray("languages")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
        return settings.mapNotNull { s -> if (s.key != "DM_LANG") s else s.copy(choices = s.choices.filter { it.value in has || it.value == "system" }).takeIf { l -> l.choices.count { it.value != "system" } > 1 } }
    }

    // The device's language is picked among the game's: the languages it has, as its language row offers them
    override fun envRows(settings: List<Setting>, chosen: Map<String, String>) = listOfNotNull(chosen["DM_LANG"]?.takeIf { it == "system" }?.let {
        "DM_LANG_SUPPORTED=" + settings.first { s -> s.key == "DM_LANG" }.choices.map { c -> c.value }.filter { v -> v != "system" }.joinToString(" ") })

    // The game profile's status (android.tsv, which the port copies into nx2a-data.json); none written: experimental, as porter treats it
    override fun badge(manifest: JSONObject) = when (manifest.optString("status")) {
        "playable" -> R.string.status_playable; "wip" -> R.string.status_wip; "boots" -> R.string.status_boots; else -> R.string.status_experimental }
}

// The app's game language for one game's language setting: that language when the game has it, else English, else the game's first
fun pickLanguage(s: Setting, code: String) = (s.choices.firstOrNull { it.value == code } ?: s.choices.firstOrNull { it.value == "en-US" } ?: s.choices.first { it.marker == null }).value

// Every kind Pagurin runs. Another kind of port is one more object here, after it has been studied: where its games are marked, what it reads, where its saves are
val ADAPTERS: List<Adapter> = listOf(Nx2Android)

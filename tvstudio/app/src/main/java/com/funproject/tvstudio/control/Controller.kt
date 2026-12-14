package com.funproject.tvstudio.control

import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

enum class RemoteKey(val label: String) {
    POWER("Power"), POWER_ON("Power on"), POWER_OFF("Power off"),
    UP("Up"), DOWN("Down"), LEFT("Left"), RIGHT("Right"), OK("OK"),
    BACK("Back"), HOME("Home"), MENU("Menu"), SETTINGS("Settings"), INFO("Info"), EXIT("Exit"),
    VOL_UP("Vol +"), VOL_DOWN("Vol −"), MUTE("Mute"), CH_UP("Ch +"), CH_DOWN("Ch −"),
    INPUT("Input"), PLAY_PAUSE("Play/Pause"), PLAY("Play"), PAUSE("Pause"), STOP("Stop"),
    REWIND("Rewind"), FAST_FORWARD("Forward"),
    NUM_0("0"), NUM_1("1"), NUM_2("2"), NUM_3("3"), NUM_4("4"), NUM_5("5"), NUM_6("6"), NUM_7("7"), NUM_8("8"), NUM_9("9"),
    RED("Red"), GREEN("Green"), YELLOW("Yellow"), BLUE("Blue"),
    GUIDE("Guide"), CAPTIONS("CC"), PICTURE_MODE("Picture"), SOUND_MODE("Sound"), ASPECT("Aspect"),
    HDMI1("HDMI 1"), HDMI2("HDMI 2"), HDMI3("HDMI 3"), HDMI4("HDMI 4");

    companion object {
        fun parse(s: String): RemoteKey? = entries.firstOrNull { it.name.equals(s, ignoreCase = true) }
    }
}

sealed interface LinkState {
    data object Idle : LinkState
    data object Connecting : LinkState
    data class NeedsPairing(val prompt: PairingPrompt) : LinkState
    data object Connected : LinkState
    data class Failed(val message: String) : LinkState
}

data class PairingPrompt(
    val kind: Kind,
    val title: String,
    val message: String,
    val inputLength: Int? = null,
) {
    enum class Kind { ACCEPT_ON_TV, PIN, PSK, TOKEN }
}

data class VolumeState(val level: Int, val max: Int = 100, val muted: Boolean = false, val stepOnly: Boolean = false)

data class TvApp(val id: String, val name: String, val iconUrl: String? = null, val extra: Map<String, String> = emptyMap())

class UnsupportedOp(message: String) : Exception(message)

/** One transport to one device (a TV can carry several: e.g. Android TV Remote v2 + ADB). */
interface DeviceController {
    val device: DeviceRecord
    val driverId: String
    val state: StateFlow<LinkState>
    val volume: StateFlow<VolumeState?>
    val supportedKeys: Set<RemoteKey>
    val supportsApps: Boolean
    val supportsText: Boolean

    suspend fun connect()
    suspend fun submitPairing(input: String)
    suspend fun disconnect()

    suspend fun sendKey(key: RemoteKey)
    suspend fun sendText(text: String)
    suspend fun apps(): List<TvApp>
    suspend fun launchApp(app: TvApp)

    suspend fun setVolume(level: Int)
    suspend fun setMute(muted: Boolean)
    suspend fun refreshVolume()

    /** Read the current value addressed by a capability binding. Null when the device can't say. */
    suspend fun read(binding: JsonObject): JsonPrimitive?
    suspend fun write(binding: JsonObject, value: JsonPrimitive)
    /** Live value description reported by the device itself (ranges, enum candidates). */
    suspend fun describe(binding: JsonObject): ValueSpec?

    /** Open a URI/intent/deeplink on the device (settings screen fallbacks, store pages). */
    suspend fun openUri(uri: String)
    suspend fun info(): Map<String, String>
}

abstract class BaseController(
    final override val device: DeviceRecord,
    protected val store: SecureStore,
) : DeviceController {
    protected val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    override val state: StateFlow<LinkState> = _state
    protected val _volume = MutableStateFlow<VolumeState?>(null)
    override val volume: StateFlow<VolumeState?> = _volume

    override val supportsApps: Boolean = false
    override val supportsText: Boolean = false

    protected fun cred(name: String): String? = store.get("cred:${device.id}:$driverId:$name")
    protected fun saveCred(name: String, value: String) = store.put("cred:${device.id}:$driverId:$name", value)
    protected fun clearCreds() = store.remove("cred:${device.id}:$driverId:")

    protected fun unsupported(what: String): Nothing = throw UnsupportedOp("$what is not available over the network on ${device.name}")

    override suspend fun submitPairing(input: String): Unit = unsupported("Pairing input")
    override suspend fun disconnect() { _state.value = LinkState.Idle }
    override suspend fun sendText(text: String): Unit = unsupported("Text input")
    override suspend fun apps(): List<TvApp> = unsupported("App list")
    override suspend fun launchApp(app: TvApp): Unit = unsupported("App launch")
    override suspend fun setVolume(level: Int): Unit = unsupported("Absolute volume")
    override suspend fun setMute(muted: Boolean): Unit = unsupported("Mute")
    override suspend fun refreshVolume() {}
    override suspend fun describe(binding: JsonObject): ValueSpec? = null
    override suspend fun openUri(uri: String): Unit = unsupported("Opening links")
    override suspend fun info(): Map<String, String> = mapOf("host" to device.host)

    /** Generic ops every driver understands; drivers call this from their read/write first. */
    protected suspend fun genericRead(op: String): JsonPrimitive? = when (op) {
        "volume" -> { refreshVolume(); _volume.value?.let { JsonPrimitive(it.level) } }
        "mute" -> { refreshVolume(); _volume.value?.let { JsonPrimitive(it.muted) } }
        else -> null
    }

    protected suspend fun genericWrite(op: String, value: JsonPrimitive): Boolean = when (op) {
        "volume" -> { setVolume(value.int()); true }
        "mute" -> { setMute(value.bool()); true }
        else -> false
    }

    /** Step volume towards a target with key presses when a device only has relative volume. */
    protected suspend fun stepVolumeTo(target: Int, up: RemoteKey = RemoteKey.VOL_UP, down: RemoteKey = RemoteKey.VOL_DOWN) {
        refreshVolume()
        val cur = _volume.value?.level ?: unsupported("Absolute volume (no read-back)")
        val diff = target - cur
        val key = if (diff > 0) up else down
        repeat(kotlin.math.abs(diff).coerceAtMost(100)) {
            sendKey(key)
            kotlinx.coroutines.delay(60)
        }
        refreshVolume()
    }
}

fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
fun JsonObject.op(): String = str("op") ?: ""
fun JsonPrimitive.int(): Int = intOrNull ?: doubleOrNull?.toInt() ?: content.toIntOrNull() ?: content.toDouble().toInt()
fun JsonPrimitive.bool(): Boolean = when (content.lowercase()) { "true", "on", "1", "yes" -> true; else -> false }
fun JsonPrimitive.num(): Double = doubleOrNull ?: content.toDouble()

package com.funproject.tvstudio.device

import android.content.Context
import com.funproject.tvstudio.core.Net
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

@Serializable
data class DeviceRecord(
    val id: String,
    val name: String,
    val host: String,
    val platform: String,
    val kind: String,                       // tv | audio
    val modelYear: Int? = null,
    val model: String? = null,
    val mac: String? = null,
    val extra: Map<String, String> = emptyMap(),
    val linkedAudioId: String? = null,      // a soundbar/AVR this TV feeds
    val enabledDrivers: List<String> = emptyList(), // optional transports switched on (e.g. "adb")
    val addedAt: Long = System.currentTimeMillis(),
)

/** Saved devices. Non-secret metadata only; credentials live in SecureStore under "cred:<id>:". */
class DeviceStore(context: Context) {
    private val file = File(context.filesDir, "devices.json")
    private val ser = ListSerializer(DeviceRecord.serializer())
    private val _devices = MutableStateFlow(load())
    val devices: StateFlow<List<DeviceRecord>> = _devices

    private fun load(): List<DeviceRecord> = runCatching {
        if (file.exists()) Net.json.decodeFromString(ser, file.readText()) else emptyList()
    }.getOrElse { emptyList() }

    @Synchronized
    fun upsert(d: DeviceRecord) {
        val list = _devices.value.filterNot { it.id == d.id } + d
        save(list.sortedBy { it.addedAt })
    }

    @Synchronized
    fun remove(id: String) = save(_devices.value.filterNot { it.id == id }.map { if (it.linkedAudioId == id) it.copy(linkedAudioId = null) else it })

    fun get(id: String): DeviceRecord? = _devices.value.firstOrNull { it.id == id }

    private fun save(list: List<DeviceRecord>) {
        val tmp = File(file.parentFile, "devices.json.tmp")
        tmp.writeText(Net.json.encodeToString(ser, list))
        tmp.renameTo(file)
        _devices.value = list
    }
}

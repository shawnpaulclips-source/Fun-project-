package com.funproject.tvstudio

import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.DeviceController
import com.funproject.tvstudio.control.Hub
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.UnsupportedOp
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException

/** Reconnect behaviour: stale links are re-dialled with saved credentials, pairing prompts are never thrown away. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = TvStudioApp::class)
class LinkTest {
    private val dev = DeviceRecord("t", "Test TV", "192.0.2.1", "roku", "tv")

    /** Fake transport: [dropAfter] sends succeed, then the socket "dies" until the next connect. */
    private class Fake(d: DeviceRecord, store: SecureStore, var pairing: Boolean = false) : BaseController(d, store) {
        override val driverId = "fake"
        override val supportedKeys = setOf(RemoteKey.OK)
        var connects = 0
        var sent = 0
        var dead = false
        override suspend fun connect() {
            connects++
            dead = false
            _state.value = if (pairing) LinkState.NeedsPairing(PairingPrompt(PairingPrompt.Kind.PIN, "Code", "Enter it", 6)) else LinkState.Connected
        }
        override suspend fun sendKey(key: RemoteKey) {
            if (dead) throw IOException("Socket closed")
            sent++
        }
        fun kill() { dead = true }
        fun lose() { _state.value = LinkState.Failed("Connection lost") }
        override suspend fun read(binding: JsonObject): JsonPrimitive? = null
        override suspend fun write(binding: JsonObject, value: JsonPrimitive) = Unit
        override suspend fun describe(binding: JsonObject): ValueSpec? = null
    }

    private fun hub(): Hub {
        val app = RuntimeEnvironment.getApplication() as TvStudioApp
        return app.hub
    }

    @Test fun connectsBeforeFirstKey() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as TvStudioApp
        val c = Fake(dev, app.store)
        hub().withLink(c) { it.sendKey(RemoteKey.OK) }
        assertEquals(1, c.connects); assertEquals(1, c.sent)
    }

    @Test fun staleSocketReconnectsAndResends() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as TvStudioApp
        val c = Fake(dev, app.store)
        hub().ensure(c)
        c.kill() // TV slept; state still says Connected
        hub().withLink(c) { it.sendKey(RemoteKey.OK) }
        assertEquals(2, c.connects)
        assertEquals(1, c.sent)
    }

    @Test fun failedLinkIsRetriedOnNextKey() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as TvStudioApp
        val c = Fake(dev, app.store)
        c.connect()
        c.lose()
        hub().withLink(c) { it.sendKey(RemoteKey.OK) }
        assertEquals(LinkState.Connected, c.state.value)
        assertEquals(1, c.sent)
    }

    @Test fun pendingPairingIsNotRestarted() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as TvStudioApp
        val c = Fake(dev, app.store, pairing = true)
        c.connect()
        try { hub().withLink(c) { it.sendKey(RemoteKey.OK) }; fail("should ask to finish pairing") }
        catch (e: UnsupportedOp) { assertTrue(e.message!!.contains("pairing")) }
        assertEquals(1, c.connects) // the code on the TV is still valid
    }

    @Test fun refusalsAreNotTreatedAsDrops() {
        val c: DeviceController? = null
        assertFalse(Hub.isLinkLoss(UnsupportedOp("nope"), c))
        assertFalse(Hub.isLinkLoss(IOException("TV returned an error"), c))
        assertTrue(Hub.isLinkLoss(java.net.SocketException("Broken pipe"), c))
        assertTrue(Hub.isLinkLoss(IOException("Socket closed"), c))
    }
}

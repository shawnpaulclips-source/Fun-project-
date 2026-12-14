package com.funproject.tvstudio

import com.funproject.tvstudio.boost.TvBooster
import com.funproject.tvstudio.ui.friendly
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoostTest {
    @Test fun gainMapping() {
        assertEquals(0, TvBooster.gainMbFor(100))
        assertEquals(585, TvBooster.gainMbFor(150))
        assertEquals(1000, TvBooster.gainMbFor(200))
        assertEquals(1000, TvBooster.gainMbFor(400)) // clamped to 200%
        assertEquals(0, TvBooster.gainMbFor(50))     // never attenuates
    }

    @Test fun parsesCompanionLine() {
        val l = "I/TvStudioBoost( 1234): event=on on=true gain_mb=1000 global=ok sessions=2 sdk=31 version=1 nonce=abc123"
        val s = TvBooster.parse(l)!!
        assertTrue(s.on); assertEquals(1000, s.gainMb); assertTrue(s.globalOk); assertNull(s.globalError)
        assertEquals(2, s.sessions); assertEquals(1, s.version); assertEquals("abc123", s.nonce); assertTrue(s.effective)
    }

    @Test fun parsesGlobalFailure() {
        val s = TvBooster.parse("I/TvStudioBoost(1): event=on on=true gain_mb=585 global=RuntimeException:_Cannot_initialize_effect_engine sessions=0 sdk=28 version=1 nonce=x")!!
        assertFalse(s.globalOk)
        assertEquals("RuntimeException:_Cannot_initialize_effect_engine", s.globalError)
        assertFalse(s.effective) // on, but nothing routed through it yet
    }

    @Test fun ignoresForeignLines() {
        assertNull(TvBooster.parse(null))
        assertNull(TvBooster.parse("--------- beginning of main"))
    }

    @Test fun friendlyErrors() {
        assertTrue(friendly(java.net.ConnectException("ECONNREFUSED")).contains("same Wi-Fi"))
        assertTrue(friendly(RuntimeException("wrap", java.net.SocketTimeoutException())).contains("didn't answer"))
        assertTrue(friendly(java.net.UnknownHostException("x")).contains("doesn't exist"))
    }
}

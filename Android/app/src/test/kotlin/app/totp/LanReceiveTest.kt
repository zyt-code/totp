package app.totp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanReceiveTest {
    @Test
    fun parsesTotpSyncUri() {
        val endpoint = parseTotpSyncUri("totp-sync://192.168.1.8:54321/abc123?c=042891")
        assertEquals("192.168.1.8", endpoint!!.host)
        assertEquals(54321, endpoint.port)
        assertEquals("abc123", endpoint.sessionId)
        assertEquals("042891", endpoint.code)
    }

    @Test
    fun rejectsOtpauth() {
        assertNull(parseTotpSyncUri("otpauth://totp/GitHub?secret=GEZDGNBV"))
    }

    @Test
    fun acceptPairingPayloadsRequiresUnique() {
        val ready = acceptPairingPayloads(listOf("totp-sync://10.0.0.2:9/sid?c=000001"))
        assertTrue(ready is PairingScanResult.Ready)
        val rejected = acceptPairingPayloads(listOf("not-a-qr"))
        assertTrue(rejected is PairingScanResult.Rejected)
    }
}

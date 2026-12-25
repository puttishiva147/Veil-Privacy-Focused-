package com.veil.privacy

import com.veil.privacy.privacy.VeilProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VeilProtocolTest {
    private val pairing = ByteArray(32) { it.toByte() }
    private val aKey = VeilProtocol.directionKey(pairing, 'A')

    @Test fun roundTripKeepsUnicode() {
        val text = "Hello Rahul \u0928\u092e\u0938\u094d\u0924\u0947 \u0915\u0938\u093e \u0906\u0939\u0947\u0938 \uD83D\uDE42 <>&"
        assertEquals(text, VeilProtocol.open(aKey, VeilProtocol.seal(aKey, text))?.text)
    }

    @Test fun roundTripLongMessage() {
        val text = "x".repeat(20000)
        assertEquals(text, VeilProtocol.open(aKey, VeilProtocol.seal(aKey, text))?.text)
    }

    @Test fun eachSealIsFresh() {
        val first = VeilProtocol.seal(aKey, "same")
        val second = VeilProtocol.seal(aKey, "same")
        assertNotEquals(first, second)
        assertNotEquals(VeilProtocol.open(aKey, first)?.messageId, VeilProtocol.open(aKey, second)?.messageId)
    }

    @Test fun wrongKeyOrDirectionIsRejected() {
        val payload = VeilProtocol.seal(aKey, "secret")
        assertNull(VeilProtocol.open(VeilProtocol.directionKey(pairing, 'B'), payload))
        assertNull(VeilProtocol.open(VeilProtocol.directionKey(ByteArray(32), 'A'), payload))
    }

    @Test fun tamperedOrMalformedIsRejected() {
        val payload = VeilProtocol.seal(aKey, "secret")
        val i = payload.length / 2
        val changed = payload.substring(0, i) + (if (payload[i] == 'A') 'B' else 'A') + payload.substring(i + 1)
        assertNull(VeilProtocol.open(aKey, changed))
        assertNull(VeilProtocol.open(aKey, "VEIL2:not base64!"))
        assertNull(VeilProtocol.open(aKey, "VEIL2:"))
    }
}

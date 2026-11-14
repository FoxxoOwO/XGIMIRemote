package com.teres4.xgimiremote

import com.teres4.xgimiremote.model.XgimiCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class XgimiCoreUnitTest {

    @Test
    fun testXgimiCommandParsing() {
        val cmd = XgimiCommand.fromKey("poweroff")
        assertNotNull(cmd)
        assertEquals(XgimiCommand.POWER_OFF, cmd)
        assertEquals("poweroff", cmd?.udpPayload)

        val volumeUp = XgimiCommand.fromKey("volumeup")
        assertEquals(XgimiCommand.VOLUME_UP, volumeUp)
    }

    @Test
    fun testHexStringToByteArray() {
        val hexToken = "51f55a6d78e450ffffff0000000b000d"
        val cleanHex = hexToken.replace(" ", "").replace(":", "").replace("-", "")
        val len = cleanHex.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < (len - 1)) {
            val high = Character.digit(cleanHex[i], 16)
            val low = Character.digit(cleanHex[i + 1], 16)
            if (high != -1 && low != -1) {
                data[i / 2] = ((high shl 4) + low).toByte()
            }
            i += 2
        }

        assertEquals(16, data.size)
        assertEquals(0x51.toByte(), data[0])
        assertEquals(0xf5.toByte(), data[1])
        assertEquals(0x5a.toByte(), data[2])
        assertEquals(0x6d.toByte(), data[3])
        assertEquals(0x0d.toByte(), data[15])
    }
}

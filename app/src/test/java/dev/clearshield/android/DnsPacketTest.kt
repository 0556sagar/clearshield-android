package dev.clearshield.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DnsPacketTest {
    private fun query(name: String, type: Int = 1): ByteArray {
        val labels = name.split('.').flatMap { label -> listOf(label.length.toByte()) + label.toByteArray(Charsets.US_ASCII).toList() }.toByteArray()
        val out = ByteArray(12 + labels.size + 1 + 4)
        out[0] = 0x12; out[1] = 0x34
        out[2] = 0x01; out[3] = 0x00
        out[5] = 0x01
        System.arraycopy(labels, 0, out, 12, labels.size)
        out[12 + labels.size] = 0
        val typeOffset = 13 + labels.size
        out[typeOffset] = (type ushr 8).toByte()
        out[typeOffset + 1] = type.toByte()
        out[typeOffset + 2] = 0
        out[typeOffset + 3] = 1
        return out
    }

    @Test fun readsDomainAndBuildsSinkholeResponse() {
        val request = query("ads.example.com")
        assertEquals("ads.example.com", DnsPacket.readQuestionDomain(request))
        val response = DnsPacket.makeBlockedResponse(request)
        assertNotNull(response)
        assertEquals(0x12, response!![0].toInt() and 0xFF)
        assertEquals(0x80, response[2].toInt() and 0xFF)
        assertEquals(1, response[7].toInt() and 0xFF)
        assertEquals(0, response.last().toInt() and 0xFF)
    }

    @Test fun handlesIpv6TypeAsAnEmptyIpv6Answer() {
        val response = DnsPacket.makeBlockedResponse(query("track.example", 28))
        assertNotNull(response)
        assertEquals(28, response!!.size - query("track.example", 28).size)
    }

    @Test fun rejectsMalformedDnsQuery() {
        assertNull(DnsPacket.readQuestionDomain(byteArrayOf(1, 2, 3)))
        assertNull(DnsPacket.makeBlockedResponse(byteArrayOf(1, 2, 3)))
    }
}

package dev.clearshield.android

internal object DnsPacket {
    data class Info(val dnsOffset: Int, val dnsLength: Int)

    fun parse(packet: ByteArray, length: Int): Info? {
        if (length < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ipHeaderLength = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLength < 20 || length < ipHeaderLength + 8) return null
        if ((packet[9].toInt() and 0xFF) != 17) return null // UDP only
        val fragment = u16(packet, 6)
        if ((fragment and 0x3FFF) != 0) return null
        val udpOffset = ipHeaderLength
        val destinationPort = u16(packet, udpOffset + 2)
        if (destinationPort != 53) return null
        val udpLength = u16(packet, udpOffset + 4)
        if (udpLength < 20 || udpOffset + udpLength > length) return null
        return Info(udpOffset + 8, udpLength - 8)
    }

    fun readQuestionDomain(dns: ByteArray): String? {
        if (dns.size < 17 || u16(dns, 4) < 1) return null
        var offset = 12
        val labels = ArrayList<String>()
        while (offset < dns.size) {
            val size = dns[offset].toInt() and 0xFF
            offset++
            if (size == 0) break
            if ((size and 0xC0) != 0 || size > 63 || offset + size > dns.size) return null
            labels.add(String(dns, offset, size, Charsets.US_ASCII))
            offset += size
        }
        if (labels.isEmpty()) return null
        val domain = labels.joinToString(".")
        return HostParser.normalize(domain)
    }

    fun makeBlockedResponse(query: ByteArray): ByteArray? {
        if (query.size < 17 || u16(query, 4) < 1) return null
        var end = 12
        while (end < query.size) {
            val size = query[end].toInt() and 0xFF
            end++
            if (size == 0) break
            if ((size and 0xC0) != 0 || size > 63 || end + size > query.size) return null
            end += size
        }
        if (end + 4 > query.size) return null
        val qType = u16(query, end)
        val qClass = u16(query, end + 2)
        val questionEnd = end + 4
        val answer = when {
            qClass != 1 -> byteArrayOf()
            qType == 1 -> byteArrayOf(
                0xC0.toByte(), 0x0C, 0x00, 0x01, 0x00, 0x01,
                0x00, 0x00, 0x00, 0x3C, 0x00, 0x04, 0, 0, 0, 0
            )
            qType == 28 -> byteArrayOf(
                0xC0.toByte(), 0x0C, 0x00, 0x1C, 0x00, 0x01,
                0x00, 0x00, 0x00, 0x3C, 0x00, 0x10,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
            )
            else -> byteArrayOf()
        }

        val response = ByteArray(12 + (questionEnd - 12) + answer.size)
        System.arraycopy(query, 0, response, 0, 12)
        System.arraycopy(query, 12, response, 12, questionEnd - 12)
        if (answer.isNotEmpty()) System.arraycopy(answer, 0, response, questionEnd, answer.size)
        val originalFlags = u16(query, 2)
        put16(response, 2, (originalFlags and 0x0100) or 0x8080) // QR + RA + preserve RD
        put16(response, 4, 1)
        put16(response, 6, if (answer.isNotEmpty()) 1 else 0)
        put16(response, 8, 0)
        put16(response, 10, 0)
        return response
    }

    fun wrapIpv4UdpResponse(request: ByteArray, length: Int, dnsResponse: ByteArray): ByteArray? {
        if (length < 28 || (request[0].toInt() ushr 4 and 0x0F) != 4) return null
        val ipHeaderLength = (request[0].toInt() and 0x0F) * 4
        if (ipHeaderLength < 20 || (request[9].toInt() and 0xFF) != 17) return null
        val udpOffset = ipHeaderLength
        if (udpOffset + 8 > length) return null
        val sourcePort = u16(request, udpOffset)
        val destinationPort = u16(request, udpOffset + 2)
        val totalLength = 20 + 8 + dnsResponse.size
        if (totalLength > 65535) return null
        val response = ByteArray(totalLength)

        response[0] = 0x45
        response[1] = 0
        put16(response, 2, totalLength)
        put16(response, 4, u16(request, 4))
        put16(response, 6, 0x4000)
        response[8] = 64
        response[9] = 17
        // The response source is the virtual DNS address (the original destination).
        System.arraycopy(request, 16, response, 12, 4)
        System.arraycopy(request, 12, response, 16, 4)
        put16(response, 10, checksum(response, 0, 20))

        val responseUdpOffset = 20
        put16(response, responseUdpOffset, destinationPort)
        put16(response, responseUdpOffset + 2, sourcePort)
        put16(response, responseUdpOffset + 4, 8 + dnsResponse.size)
        put16(response, responseUdpOffset + 6, 0)
        System.arraycopy(dnsResponse, 0, response, responseUdpOffset + 8, dnsResponse.size)
        val udpChecksum = udpChecksum(response, responseUdpOffset, 8 + dnsResponse.size)
        put16(response, responseUdpOffset + 6, if (udpChecksum == 0) 0xFFFF else udpChecksum)
        return response
    }

    private fun udpChecksum(packet: ByteArray, udpOffset: Int, udpLength: Int): Int {
        var sum = 0L
        // IPv4 pseudo header: source, destination, zero, protocol, UDP length.
        for (i in 12..19 step 2) sum += u16(packet, i).toLong()
        sum += 17L
        sum += udpLength.toLong()
        var i = udpOffset
        val end = udpOffset + udpLength
        while (i + 1 < end) {
            sum += u16(packet, i).toLong()
            i += 2
        }
        if (i < end) sum += ((packet[i].toInt() and 0xFF) shl 8).toLong()
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun checksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += u16(data, i).toLong()
            i += 2
        }
        if (i < end) sum += ((data[i].toInt() and 0xFF) shl 8).toLong()
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun u16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun put16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 8).toByte()
        data[offset + 1] = value.toByte()
    }
}

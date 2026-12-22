package com.preludealarm.android.mqtt

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class MqttPublisherTest {
    private class Received(val type: Int, val flags: Int, val body: ByteArray)

    /** A broker that answers CONNECT with [connectCode] and acknowledges the first [ackCount] publishes. */
    private fun broker(connectCode: Int = 0, ackCount: Int = Int.MAX_VALUE, received: MutableList<Received>): ServerSocket {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            server.accept().use { socket ->
                val input = DataInputStream(socket.getInputStream())
                val output = socket.getOutputStream()
                var acks = 0
                while (true) {
                    val header = input.read().takeIf { it >= 0 } ?: break
                    var length = 0
                    var multiplier = 1
                    do {
                        val byte = input.read()
                        length += (byte and 0x7F) * multiplier
                        multiplier *= 128
                    } while (byte and 0x80 != 0)
                    val body = ByteArray(length).also(input::readFully)
                    received += Received(header and 0xF0, header and 0x0F, body)
                    when (header and 0xF0) {
                        0x10 -> output.write(byteArrayOf(0x20, 2, 0, connectCode.toByte()))
                        0x30 -> if (acks++ < ackCount) {
                            val topicLength = (body[0].toInt() and 0xFF shl 8) or (body[1].toInt() and 0xFF)
                            output.write(byteArrayOf(0x40, 2, body[2 + topicLength], body[3 + topicLength]))
                        } else {
                            break
                        }
                        0xE0 -> break
                    }
                    output.flush()
                }
            }
        }
        return server
    }

    @Test
    fun `publishes with QoS 1, retained only when asked, then disconnects`() {
        val received = CopyOnWriteArrayList<Received>()
        val server = broker(received = received)
        val result = MqttPublisher().publish(
            Broker("127.0.0.1", server.localPort, "prelude", "secret"),
            "client",
            listOf(MqttMessage("prelude/phone/coffee", "{}".toByteArray()), MqttMessage("prelude/phone/lights", "{}".toByteArray(), duplicate = true), MqttMessage("t", byteArrayOf(), retained = true)),
        )
        assertNull(result.error)
        assertEquals(3, result.acknowledged)
        Thread.sleep(100)
        assertEquals(listOf(0x10, 0x30, 0x30, 0x30, 0xE0), received.map { it.type })
        assertEquals(0x02, received[1].flags)
        assertEquals(0x0A, received[2].flags)
        assertEquals(0x03, received[3].flags)

        val connect = received[0].body
        assertArrayEquals(byteArrayOf(0, 4, 'M'.code.toByte(), 'Q'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 4), connect.copyOfRange(0, 7))
        assertEquals(0xC2, connect[7].toInt() and 0xFF)
        assertTrue(String(connect).contains("secret"))

        val publish = received[1].body
        val topicLength = publish[1].toInt()
        assertEquals("prelude/phone/coffee", String(publish, 2, topicLength))
        assertEquals("{}", String(publish, 4 + topicLength, publish.size - 4 - topicLength))
    }

    @Test
    fun `only connects and disconnects without messages`() {
        val received = CopyOnWriteArrayList<Received>()
        val result = MqttPublisher().publish(Broker("127.0.0.1", broker(received = received).localPort, "", ""), "client", emptyList())
        assertNull(result.error)
        Thread.sleep(100)
        assertEquals(listOf(0x10, 0xE0), received.map { it.type })
    }

    @Test
    fun `reports a refused connection`() {
        val server = broker(connectCode = 4, received = CopyOnWriteArrayList())
        val result = MqttPublisher().publish(Broker("127.0.0.1", server.localPort, "u", "p"), "client", listOf(MqttMessage("t", byteArrayOf())))
        assertEquals(0, result.acknowledged)
        assertEquals(4, (result.error as ConnectionRefused).code)
    }

    @Test
    fun `counts the messages acknowledged before the connection dropped`() {
        val server = broker(ackCount = 1, received = CopyOnWriteArrayList())
        val messages = List(3) { MqttMessage("t/$it", byteArrayOf()) }
        val result = MqttPublisher(timeoutMillis = 2_000).publish(Broker("127.0.0.1", server.localPort, "", ""), "client", messages)
        assertEquals(1, result.acknowledged)
        assertTrue(result.error != null)
    }

    @Test
    fun `reports an unreachable broker`() {
        val port = ServerSocket(0).use { it.localPort }
        val result = MqttPublisher(timeoutMillis = 1_000).publish(Broker("127.0.0.1", port, "", ""), "client", listOf(MqttMessage("t", byteArrayOf())))
        assertEquals(0, result.acknowledged)
        assertTrue(result.error != null)
    }

    @Test
    fun `payload carries event type, id, alarm, cue, scheduled time and test flag`() {
        val payload = CuePayload.of("id-1", "Work", "coffee", 1_798_000_000_000, java.time.ZoneId.of("Europe/Paris"), test = true)
        assertEquals(
            """{"event_type":"test","id":"id-1","alarm":"Work","cue":"coffee","scheduled_at":"2026-12-23T05:26:40+01:00","test":true}""",
            String(payload.encode()),
        )
    }
}

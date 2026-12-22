package com.preludealarm.android.mqtt

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

class MqttPublisherTest {
    private var broker: FakeBroker? = null

    private fun broker(connectCode: Int = 0, ackCount: Int = Int.MAX_VALUE) = FakeBroker(connectCode, ackCount).also { broker = it }

    @After
    fun tearDown() {
        broker?.close()
    }

    @Test
    fun `publishes with QoS 1, retained only when asked, then disconnects`() {
        val broker = broker()
        val result = MqttPublisher().publish(
            broker.address.copy(username = "prelude", password = "secret"),
            "client",
            listOf(MqttMessage("prelude/phone/coffee", "{}".toByteArray()), MqttMessage("prelude/phone/lights", "{}".toByteArray(), duplicate = true), MqttMessage("t", byteArrayOf(), retained = true)),
        )
        assertNull(result.error)
        assertEquals(3, result.acknowledged)
        Thread.sleep(100)
        val received = broker.received
        assertEquals(listOf(0x10, 0x30, 0x30, 0x30, 0xE0), received.map { it.type })
        assertEquals(0x02, received[1].flags)
        assertEquals(0x0A, received[2].flags)
        assertEquals(0x03, received[3].flags)

        val connect = received[0].body
        assertArrayEquals(byteArrayOf(0, 4, 'M'.code.toByte(), 'Q'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 4), connect.copyOfRange(0, 7))
        assertEquals(0xC2, connect[7].toInt() and 0xFF)
        assertTrue(String(connect).contains("secret"))

        assertEquals("prelude/phone/coffee", received[1].topic)
        assertEquals("{}", received[1].payload)
    }

    @Test
    fun `only connects and disconnects without messages`() {
        val broker = broker()
        val result = MqttPublisher().publish(broker.address, "client", emptyList())
        assertNull(result.error)
        Thread.sleep(100)
        val received = broker.received
        assertEquals(listOf(0x10, 0xE0), received.map { it.type })
    }

    @Test
    fun `reports a refused connection`() {
        val broker = broker(connectCode = 4)
        val result = MqttPublisher().publish(broker.address.copy(username = "u", password = "p"), "client", listOf(MqttMessage("t", byteArrayOf())))
        assertEquals(0, result.acknowledged)
        assertEquals(4, (result.error as ConnectionRefused).code)
    }

    @Test
    fun `counts the messages acknowledged before the connection dropped`() {
        val broker = broker(ackCount = 1)
        val messages = List(3) { MqttMessage("t/$it", byteArrayOf()) }
        val result = MqttPublisher(timeoutMillis = 2_000).publish(broker.address, "client", messages)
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

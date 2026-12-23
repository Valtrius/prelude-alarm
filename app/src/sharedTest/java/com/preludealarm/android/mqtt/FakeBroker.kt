package com.preludealarm.android.mqtt

import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A broker that answers CONNECT with [connectCode], acknowledges the first [ackCount] publishes of each connection and serves one subscriber. */
class FakeBroker(@Volatile var connectCode: Int = 0, @Volatile var ackCount: Int = Int.MAX_VALUE) : Closeable {
    class Received(val type: Int, val flags: Int, val body: ByteArray) {
        private val topicLength get() = (body[0].toInt() and 0xFF shl 8) or (body[1].toInt() and 0xFF)
        val packetId get() = body.copyOfRange(2 + topicLength, 4 + topicLength)
        val topic get() = String(body, 2, topicLength)
        val payload get() = String(body, 4 + topicLength, body.size - 4 - topicLength)
    }

    private val server = ServerSocket(0)
    val received = CopyOnWriteArrayList<Received>()
    private val retained = ConcurrentHashMap<String, String>()
    @Volatile private var subscriber: Socket? = null
    val published: List<Received> get() = received.filter { it.type == 0x30 }
    val address = Broker("127.0.0.1", server.localPort, "", "")

    init {
        thread(isDaemon = true) {
            try {
                while (true) {
                    val socket = server.accept()
                    thread(isDaemon = true) { try { socket.use(::answer) } catch (_: IOException) { /* Closed. */ } }
                }
            } catch (_: SocketException) {
                // Closed.
            }
        }
    }

    /** Keeps [payload] on [topic], and sends it to the subscriber if there is one. */
    fun send(topic: String, payload: String) {
        retained[topic] = payload
        subscriber?.getOutputStream()?.write(publish(topic, payload))
    }

    fun dropSubscriber() {
        subscriber?.close()
        subscriber = null
    }

    private fun publish(topic: String, payload: String): ByteArray {
        val body = byteArrayOf(0, topic.length.toByte()) + topic.encodeToByteArray() + payload.encodeToByteArray()
        return byteArrayOf(0x30, body.size.toByte()) + body
    }

    private fun answer(socket: Socket) {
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
            val packet = Received(header and 0xF0, header and 0x0F, ByteArray(length).also(input::readFully))
            received += packet
            when (packet.type) {
                0x10 -> output.write(byteArrayOf(0x20, 2, 0, connectCode.toByte()))
                0x30 -> if (acks++ < ackCount) output.write(byteArrayOf(0x40, 2) + packet.packetId) else break
                0x80 -> {
                    // Before the answer, after which a test may drop the subscriber at once.
                    subscriber = socket
                    output.write(byteArrayOf(0x90.toByte(), 3) + packet.body.copyOf(2) + 0)
                    // The topic follows the packet id.
                    val topic = String(packet.body, 4, packet.body.size - 5)
                    retained[topic]?.let { output.write(publish(topic, it)) }
                }
                0xC0 -> output.write(byteArrayOf(0xD0.toByte(), 0))
                0xE0 -> break
            }
            output.flush()
        }
    }

    override fun close() = server.close()
}

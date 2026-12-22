package com.preludealarm.android.mqtt

import java.io.Closeable
import java.io.DataInputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A broker that answers CONNECT with [connectCode] and acknowledges the first [ackCount] publishes of each connection. */
class FakeBroker(@Volatile var connectCode: Int = 0, @Volatile var ackCount: Int = Int.MAX_VALUE) : Closeable {
    class Received(val type: Int, val flags: Int, val body: ByteArray) {
        private val topicLength get() = (body[0].toInt() and 0xFF shl 8) or (body[1].toInt() and 0xFF)
        val packetId get() = body.copyOfRange(2 + topicLength, 4 + topicLength)
        val topic get() = String(body, 2, topicLength)
        val payload get() = String(body, 4 + topicLength, body.size - 4 - topicLength)
    }

    private val server = ServerSocket(0)
    val received = CopyOnWriteArrayList<Received>()
    val published: List<Received> get() = received.filter { it.type == 0x30 }
    val address = Broker("127.0.0.1", server.localPort, "", "")

    init {
        thread(isDaemon = true) {
            try {
                while (true) server.accept().use(::answer)
            } catch (_: SocketException) {
                // Closed.
            }
        }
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
                0xE0 -> break
            }
            output.flush()
        }
    }

    override fun close() = server.close()
}

package com.preludealarm.android.mqtt

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

data class Broker(val host: String, val port: Int, val username: String, val password: String)

data class MqttMessage(val topic: String, val payload: ByteArray, val duplicate: Boolean = false, val retained: Boolean = false)

/** The messages the broker acknowledged, in order, and why publishing stopped if it did. */
data class PublishResult(val acknowledged: Int, val error: Exception?)

open class MqttException(message: String) : IOException(message)

/** The broker answered CONNECT with a non-zero return [code]. */
class ConnectionRefused(val code: Int) : MqttException("Connection refused ($code)")

/**
 * A minimal MQTT 3.1.1 client that connects, publishes with QoS 1 and disconnects.
 */
class MqttPublisher(
    private val timeoutMillis: Int = 10_000,
    private val socketFactory: () -> Socket = { Socket() },
) {
    fun publish(broker: Broker, clientId: String, messages: List<MqttMessage>): PublishResult {
        var acknowledged = 0
        return try {
            socketFactory().use { socket ->
                socket.connect(InetSocketAddress(broker.host, broker.port), timeoutMillis)
                socket.soTimeout = timeoutMillis
                val output = socket.getOutputStream().buffered()
                val input = DataInputStream(socket.getInputStream().buffered())

                output.writePacket(0x10, connectBody(broker, clientId))
                val connack = input.readPacket()
                if (connack.type != 0x20 || connack.body.size < 2) throw MqttException("Unexpected reply to CONNECT")
                val code = connack.body[1].toInt()
                if (code != 0) throw ConnectionRefused(code)

                messages.forEachIndexed { index, message ->
                    val packetId = index + 1
                    val flags = 0x02 or (if (message.duplicate) 0x08 else 0) or (if (message.retained) 0x01 else 0)
                    output.writePacket(0x30 or flags, publishBody(message, packetId))
                    val puback = input.readPacket()
                    if (puback.type != 0x40 || puback.body.size < 2 || puback.body.readShort(0) != packetId) {
                        throw MqttException("Unexpected reply to PUBLISH")
                    }
                    acknowledged++
                }

                output.writePacket(0xE0, ByteArray(0))
            }
            PublishResult(acknowledged, null)
        } catch (e: Exception) {
            PublishResult(acknowledged, e)
        }
    }

    private fun connectBody(broker: Broker, clientId: String): ByteArray = ByteArrayOutputStream().apply {
        writeString("MQTT")
        write(4)
        var flags = 0x02
        if (broker.username.isNotEmpty()) flags = flags or 0x80
        if (broker.username.isNotEmpty() && broker.password.isNotEmpty()) flags = flags or 0x40
        write(flags)
        writeShort(KEEP_ALIVE_SECONDS)
        writeString(clientId)
        if (flags and 0x80 != 0) writeString(broker.username)
        if (flags and 0x40 != 0) writeString(broker.password)
    }.toByteArray()

    private fun publishBody(message: MqttMessage, packetId: Int): ByteArray = ByteArrayOutputStream().apply {
        writeString(message.topic)
        writeShort(packetId)
        write(message.payload)
    }.toByteArray()

    private class Packet(val type: Int, val body: ByteArray)

    private fun OutputStream.writePacket(header: Int, body: ByteArray) {
        write(header)
        var remaining = body.size
        do {
            var byte = remaining % 128
            remaining /= 128
            if (remaining > 0) byte = byte or 0x80
            write(byte)
        } while (remaining > 0)
        write(body)
        flush()
    }

    private fun DataInputStream.readPacket(): Packet {
        val header = readByteOrThrow()
        var length = 0
        var shift = 0
        do {
            if (shift == 28) throw MqttException("Malformed packet length")
            val byte = readByteOrThrow()
            length = length or ((byte and 0x7F) shl shift)
            shift += 7
        } while (byte and 0x80 != 0)
        val body = ByteArray(length)
        readFully(body)
        return Packet(header and 0xF0, body)
    }

    private fun InputStream.readByteOrThrow(): Int = read().also { if (it < 0) throw IOException("Connection closed by broker") }

    private fun ByteArrayOutputStream.writeShort(value: Int) {
        write(value shr 8 and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.writeString(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeShort(bytes.size)
        write(bytes)
    }

    private fun ByteArray.readShort(offset: Int): Int = (this[offset].toInt() and 0xFF shl 8) or (this[offset + 1].toInt() and 0xFF)

    private companion object {
        const val KEEP_ALIVE_SECONDS = 30
    }
}

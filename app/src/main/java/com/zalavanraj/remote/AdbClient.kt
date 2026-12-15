package com.zalavanraj.remote

import android.content.Context
import android.util.Base64
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

class AdbClient(private val context: Context) {
    private val lock = Any()
    private var socket: Socket? = null
    private var out: DataOutputStream? = null
    private var inp: DataInputStream? = null
    private var currentIp: String? = null
    private var currentPort: Int = 5555
    private var nextStreamId = 1

    private val keyPair: KeyPair by lazy { loadOrCreateKeyPair() }
    private val adbPubKeyPayload: ByteArray by lazy {
        buildAdbPublicKey(keyPair.public as RSAPublicKey)
    }

    private val sha1Prefix = byteArrayOf(
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
        0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
    )

    companion object {
        private const val CMD_CNXN = 0x4e584e43
        private const val CMD_AUTH = 0x48545541
        private const val CMD_OPEN = 0x4e45504f
        private const val CMD_OKAY = 0x59414b4f
        private const val CMD_CLSE = 0x45534c43
        private const val CMD_WRTE = 0x45545257
    }

    private data class AdbPacket(val cmd: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private fun loadOrCreateKeyPair(): KeyPair {
        val privFile = File(context.filesDir, "adb_priv.key")
        val pubFile = File(context.filesDir, "adb_pub.key")
        if (privFile.exists() && pubFile.exists()) {
            val kf = KeyFactory.getInstance("RSA")
            val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
            val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
            return KeyPair(pub, priv)
        }
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(2048)
        val kp = gen.generateKeyPair()
        privFile.writeBytes(kp.private.encoded)
        pubFile.writeBytes(kp.public.encoded)
        return kp
    }

    private fun toFixedLittleEndian(value: BigInteger, size: Int): ByteArray {
        val src = value.toByteArray()
        val be = ByteArray(size)
        if (src.size >= size) {
            System.arraycopy(src, src.size - size, be, 0, size)
        } else {
            System.arraycopy(src, 0, be, size - src.size, src.size)
        }
        return be.reversedArray()
    }

    private fun buildAdbPublicKey(pub: RSAPublicKey): ByteArray {
        val n = pub.modulus
        val r32 = BigInteger.ZERO.setBit(32)
        val n0inv = r32.subtract(n.mod(r32).modInverse(r32)).toInt()
        val r = BigInteger.ZERO.setBit(2048)
        val rr = r.multiply(r).mod(n)
        val buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(64)
        buf.putInt(n0inv)
        buf.put(toFixedLittleEndian(n, 256))
        buf.put(toFixedLittleEndian(rr, 256))
        buf.putInt(pub.publicExponent.toInt())
        val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        return "$b64 remote@android".toByteArray(Charsets.UTF_8) + byteArrayOf(0)
    }

    private fun signToken(token: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keyPair.private)
        return cipher.doFinal(sha1Prefix + token)
    }

    private fun writePacket(o: DataOutputStream, cmd: Int, arg0: Int, arg1: Int, data: ByteArray) {
        val checksum = data.sumOf { it.toInt() and 0xFF }
        val hdr = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(cmd).putInt(arg0).putInt(arg1).putInt(data.size).putInt(checksum).putInt(cmd xor -1)
            .array()
        o.write(hdr)
        if (data.isNotEmpty()) o.write(data)
        o.flush()
    }

    private fun readPacket(i: DataInputStream): AdbPacket {
        val hdr = ByteArray(24)
        i.readFully(hdr)
        val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = bb.int
        val arg0 = bb.int
        val arg1 = bb.int
        val len = bb.int
        bb.int
        bb.int
        val payload = if (len in 1..65536) ByteArray(len).also { i.readFully(it) } else ByteArray(0)
        return AdbPacket(cmd, arg0, arg1, payload)
    }

    fun connect(ip: String, port: Int = 5555, onWaitingAuth: () -> Unit = {}): Boolean = synchronized(lock) {
        if (socket?.isConnected == true && socket?.isClosed == false && currentIp == ip && currentPort == port) {
            return true
        }
        closeInternal()
        return try {
            val s = Socket()
            s.connect(InetSocketAddress(ip, port), 1800)
            s.soTimeout = 5000
            val o = DataOutputStream(s.getOutputStream())
            val i = DataInputStream(s.getInputStream())
            writePacket(o, CMD_CNXN, 0x01000000, 4096, "host::remote".toByteArray() + byteArrayOf(0))

            var triedSig = false
            var sentPub = false
            for (step in 0 until 8) {
                val pkt = readPacket(i)
                if (pkt.cmd == CMD_CNXN) {
                    socket = s
                    out = o
                    inp = i
                    currentIp = ip
                    currentPort = port
                    return true
                } else if (pkt.cmd == CMD_AUTH && pkt.arg0 == 1) {
                    if (!triedSig) {
                        triedSig = true
                        writePacket(o, CMD_AUTH, 2, 0, signToken(pkt.data))
                    } else if (!sentPub) {
                        sentPub = true
                        s.soTimeout = 22000
                        onWaitingAuth()
                        writePacket(o, CMD_AUTH, 3, 0, adbPubKeyPayload)
                    } else break
                }
            }
            runCatching { s.close() }
            false
        } catch (_: Exception) {
            closeInternal()
            false
        }
    }

    fun execShell(ip: String, port: Int = 5555, command: String, onWaitingAuth: () -> Unit = {}): Boolean = synchronized(lock) {
        if (!connect(ip, port, onWaitingAuth)) return false
        return try {
            val s = socket ?: return false
            val o = out ?: return false
            val i = inp ?: return false
            while (i.available() >= 24) readPacket(i)

            s.soTimeout = 1200
            val localId = nextStreamId++
            writePacket(o, CMD_OPEN, localId, 0, "shell:$command".toByteArray() + byteArrayOf(0))
            for (step in 0 until 5) {
                val pkt = readPacket(i)
                if (pkt.cmd == CMD_OKAY && pkt.arg1 == localId) return true
                if (pkt.cmd == CMD_WRTE && pkt.arg1 == localId) {
                    writePacket(o, CMD_OKAY, localId, pkt.arg0, ByteArray(0))
                    return true
                }
                if (pkt.cmd == CMD_CLSE && pkt.arg1 == localId) return true
            }
            true
        } catch (_: Exception) {
            closeInternal()
            false
        }
    }

    private fun closeInternal() {
        runCatching { socket?.close() }
        socket = null
        out = null
        inp = null
        currentIp = null
    }

    fun close() = synchronized(lock) { closeInternal() }
}

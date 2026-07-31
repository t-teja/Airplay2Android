package com.airplaymonitor.app.protocol

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Minimal binary property list (bplist00) reader/writer for AirPlay SETUP/info.
 * Supports dict, array, string, data, integer, real, boolean, uid.
 */
object BinaryPlist {

    sealed class Value {
        data class Dict(val map: Map<String, Value>) : Value()
        data class Arr(val items: List<Value>) : Value()
        data class Str(val value: String) : Value()
        data class Data(val bytes: ByteArray) : Value() {
            override fun equals(other: Any?) = other is Data && bytes.contentEquals(other.bytes)
            override fun hashCode() = bytes.contentHashCode()
        }
        data class Integer(val value: Long) : Value()
        data class Real(val value: Double) : Value()
        data class Bool(val value: Boolean) : Value()
        object Null : Value()
    }

    fun parse(data: ByteArray): Value? {
        if (data.size < 40) return null
        val magic = String(data, 0, 8, StandardCharsets.US_ASCII)
        if (!magic.startsWith("bplist")) return null

        val trailer = data.copyOfRange(data.size - 32, data.size)
        val offsetSize = trailer[6].toInt() and 0xFF
        val objectRefSize = trailer[7].toInt() and 0xFF
        val numObjects = readLong(trailer, 8, 8)
        val topObject = readLong(trailer, 16, 8)
        val offsetTableOffset = readLong(trailer, 24, 8)

        fun objectOffset(index: Long): Int {
            val base = offsetTableOffset.toInt() + (index * offsetSize).toInt()
            return readLong(data, base, offsetSize).toInt()
        }

        fun parseObject(index: Long, depth: Int = 0): Value {
            if (depth > 32) return Value.Null
            val offset = objectOffset(index)
            val marker = data[offset].toInt() and 0xFF
            val type = marker shr 4
            val info = marker and 0x0F

            fun readLength(inline: Int, start: Int): Pair<Int, Int> {
                if (inline != 0x0F) return inline to start
                val lenMarker = data[start].toInt() and 0xFF
                val lenBytes = 1 shl (lenMarker and 0x0F)
                val len = readLong(data, start + 1, lenBytes).toInt()
                return len to (start + 1 + lenBytes)
            }

            return when (type) {
                0x0 -> when (info) {
                    0x0 -> Value.Null
                    0x8 -> Value.Bool(false)
                    0x9 -> Value.Bool(true)
                    else -> Value.Null
                }
                0x1 -> { // integer
                    val size = 1 shl info
                    Value.Integer(readLong(data, offset + 1, size))
                }
                0x2 -> { // real
                    val size = 1 shl info
                    when (size) {
                        4 -> Value.Real(
                            java.lang.Float.intBitsToFloat(
                                readLong(data, offset + 1, 4).toInt()
                            ).toDouble()
                        )
                        8 -> Value.Real(java.lang.Double.longBitsToDouble(readLong(data, offset + 1, 8)))
                        else -> Value.Real(0.0)
                    }
                }
                0x4 -> { // data
                    val (len, pos) = readLength(info, offset + 1)
                    Value.Data(data.copyOfRange(pos, pos + len))
                }
                0x5 -> { // ASCII string
                    val (len, pos) = readLength(info, offset + 1)
                    Value.Str(String(data, pos, len, StandardCharsets.US_ASCII))
                }
                0x6 -> { // UTF-16 string
                    val (len, pos) = readLength(info, offset + 1)
                    val bytes = data.copyOfRange(pos, pos + len * 2)
                    Value.Str(String(bytes, StandardCharsets.UTF_16BE))
                }
                0xA -> { // array
                    val (len, pos) = readLength(info, offset + 1)
                    val items = (0 until len).map { i ->
                        val ref = readLong(data, pos + i * objectRefSize, objectRefSize)
                        parseObject(ref, depth + 1)
                    }
                    Value.Arr(items)
                }
                0xD -> { // dict
                    val (len, pos) = readLength(info, offset + 1)
                    val keyRefs = (0 until len).map { i ->
                        readLong(data, pos + i * objectRefSize, objectRefSize)
                    }
                    val valStart = pos + len * objectRefSize
                    val valRefs = (0 until len).map { i ->
                        readLong(data, valStart + i * objectRefSize, objectRefSize)
                    }
                    val map = LinkedHashMap<String, Value>()
                    for (i in 0 until len) {
                        val keyVal = parseObject(keyRefs[i], depth + 1)
                        val key = (keyVal as? Value.Str)?.value ?: "key$i"
                        map[key] = parseObject(valRefs[i], depth + 1)
                    }
                    Value.Dict(map)
                }
                else -> Value.Null
            }
        }

        return try {
            parseObject(topObject)
        } catch (e: Exception) {
            null
        }
    }

    fun write(value: Value): ByteArray {
        val objects = ArrayList<Value>()
        val indexMap = HashMap<Value, Int>()

        fun intern(v: Value): Int {
            // For dicts/arrays always unique; for simple values dedupe by content is optional
            val idx = objects.size
            objects.add(v)
            indexMap[v] = idx
            return idx
        }

        fun collect(v: Value): Int {
            return when (v) {
                is Value.Dict -> {
                    val keys = v.map.keys.map { collect(Value.Str(it)) }
                    val vals = v.map.values.map { collect(it) }
                    intern(Value.Dict(v.map.keys.zip(v.map.values).toMap()))
                    // re-store with order preserved via separate lists in encode
                    // We'll encode from original structure; collect returns last index
                    objects.size - 1
                }
                is Value.Arr -> {
                    v.items.forEach { collect(it) }
                    intern(v)
                }
                else -> intern(v)
            }
        }

        // Simpler: flatten into ordered object table with recursive builder
        val table = ArrayList<ByteArray>()
        val refOf = HashMap<Int, Int>() // identity via sequential ids

        fun addObject(bytes: ByteArray): Int {
            val idx = table.size
            table.add(bytes)
            return idx
        }

        fun encode(v: Value): Int {
            return when (v) {
                is Value.Null -> addObject(byteArrayOf(0x00))
                is Value.Bool -> addObject(byteArrayOf(if (v.value) 0x09 else 0x08))
                is Value.Integer -> {
                    val n = v.value
                    when {
                        n in 0..0xFF -> addObject(byteArrayOf(0x10, n.toByte()))
                        n in 0..0xFFFF -> addObject(
                            byteArrayOf(0x11, (n shr 8).toByte(), n.toByte())
                        )
                        n in 0..0xFFFFFFFFL -> {
                            val buf = ByteBuffer.allocate(5).order(ByteOrder.BIG_ENDIAN)
                            buf.put(0x12.toByte())
                            buf.putInt(n.toInt())
                            addObject(buf.array())
                        }
                        else -> {
                            val buf = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
                            buf.put(0x13.toByte())
                            buf.putLong(n)
                            addObject(buf.array())
                        }
                    }
                }
                is Value.Real -> {
                    val buf = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
                    buf.put(0x23.toByte())
                    buf.putDouble(v.value)
                    addObject(buf.array())
                }
                is Value.Str -> {
                    val strBytes = v.value.toByteArray(StandardCharsets.US_ASCII)
                    val header = encodeCountHeader(0x50, strBytes.size)
                    addObject(header + strBytes)
                }
                is Value.Data -> {
                    val header = encodeCountHeader(0x40, v.bytes.size)
                    addObject(header + v.bytes)
                }
                is Value.Arr -> {
                    val refs = v.items.map { encode(it) }
                    val refSize = 1
                    val header = encodeCountHeader(0xA0, refs.size)
                    val body = ByteArrayOutputStream()
                    body.write(header)
                    refs.forEach { body.write(it) }
                    addObject(body.toByteArray())
                }
                is Value.Dict -> {
                    val keyRefs = v.map.keys.map { encode(Value.Str(it)) }
                    val valRefs = v.map.values.map { encode(it) }
                    val header = encodeCountHeader(0xD0, v.map.size)
                    val body = ByteArrayOutputStream()
                    body.write(header)
                    keyRefs.forEach { body.write(it) }
                    valRefs.forEach { body.write(it) }
                    addObject(body.toByteArray())
                }
            }
        }

        val top = encode(value)
        val offsetSize = 2
        val objectRefSize = 1
        val out = ByteArrayOutputStream()
        out.write("bplist00".toByteArray(StandardCharsets.US_ASCII))

        val offsets = IntArray(table.size)
        for (i in table.indices) {
            offsets[i] = out.size()
            out.write(table[i])
        }
        val offsetTableOffset = out.size()
        for (off in offsets) {
            out.write((off shr 8) and 0xFF)
            out.write(off and 0xFF)
        }

        // trailer 32 bytes
        val trailer = ByteArray(32)
        trailer[6] = offsetSize.toByte()
        trailer[7] = objectRefSize.toByte()
        writeLong(trailer, 8, 8, table.size.toLong())
        writeLong(trailer, 16, 8, top.toLong())
        writeLong(trailer, 24, 8, offsetTableOffset.toLong())
        out.write(trailer)
        return out.toByteArray()
    }

    private fun encodeCountHeader(base: Int, count: Int): ByteArray {
        return if (count < 15) {
            byteArrayOf((base or count).toByte())
        } else {
            // 0x0F then int marker + length
            when {
                count <= 0xFF -> byteArrayOf((base or 0x0F).toByte(), 0x10, count.toByte())
                count <= 0xFFFF -> byteArrayOf(
                    (base or 0x0F).toByte(), 0x11,
                    (count shr 8).toByte(), count.toByte()
                )
                else -> {
                    val buf = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
                    buf.put((base or 0x0F).toByte())
                    buf.put(0x12.toByte())
                    buf.putInt(count)
                    buf.array()
                }
            }
        }
    }

    private fun readLong(data: ByteArray, offset: Int, size: Int): Long {
        var result = 0L
        for (i in 0 until size) {
            result = (result shl 8) or (data[offset + i].toLong() and 0xFF)
        }
        return result
    }

    private fun writeLong(data: ByteArray, offset: Int, size: Int, value: Long) {
        for (i in 0 until size) {
            data[offset + size - 1 - i] = ((value shr (8 * i)) and 0xFF).toByte()
        }
    }

    // Helpers for AirPlay
    fun dictOf(vararg pairs: Pair<String, Value>): Value.Dict =
        Value.Dict(linkedMapOf(*pairs))

    fun asDict(v: Value?): Map<String, Value> = (v as? Value.Dict)?.map ?: emptyMap()
    fun asArray(v: Value?): List<Value> = (v as? Value.Arr)?.items ?: emptyList()
    fun asLong(v: Value?): Long? = when (v) {
        is Value.Integer -> v.value
        else -> null
    }
    fun asData(v: Value?): ByteArray? = (v as? Value.Data)?.bytes
    fun asString(v: Value?): String? = (v as? Value.Str)?.value
}

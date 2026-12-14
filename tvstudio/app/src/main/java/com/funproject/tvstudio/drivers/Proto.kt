package com.funproject.tvstudio.drivers

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/** Hand-rolled protobuf (wire types 0 and 2 only) — all the Android TV Remote v2 protocol needs. */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun varint(field: Int, v: Long): ProtoWriter { tag(field, 0); writeVarint(out, v); return this }
    fun bool(field: Int, v: Boolean) = varint(field, if (v) 1 else 0)
    fun string(field: Int, v: String) = bytes(field, v.toByteArray())
    fun bytes(field: Int, v: ByteArray): ProtoWriter { tag(field, 2); writeVarint(out, v.size.toLong()); out.write(v); return this }
    fun message(field: Int, block: ProtoWriter.() -> Unit) = bytes(field, ProtoWriter().apply(block).toByteArray())

    private fun tag(field: Int, wire: Int) = writeVarint(out, ((field shl 3) or wire).toLong())
    fun toByteArray(): ByteArray = out.toByteArray()

    companion object {
        fun writeVarint(out: OutputStream, value: Long) {
            var v = value
            while (true) {
                if (v and 0x7FL.inv() == 0L) { out.write(v.toInt()); return }
                out.write(((v and 0x7F) or 0x80).toInt())
                v = v ushr 7
            }
        }

        fun readVarint(input: InputStream): Long {
            var shift = 0
            var result = 0L
            while (shift < 64) {
                val b = input.read()
                if (b < 0) throw EOFException()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            throw IllegalStateException("varint too long")
        }

        /** Write one length-delimited frame (varint size prefix + body). */
        fun frame(out: OutputStream, body: ByteArray) {
            val buf = ByteArrayOutputStream()
            writeVarint(buf, body.size.toLong())
            buf.write(body)
            out.write(buf.toByteArray())
            out.flush()
        }

        fun readFrame(input: InputStream): ByteArray {
            val len = readVarint(input).toInt()
            require(len in 0..(4 shl 20)) { "bad frame length $len" }
            val buf = ByteArray(len)
            var off = 0
            while (off < len) {
                val n = input.read(buf, off, len - off)
                if (n < 0) throw EOFException()
                off += n
            }
            return buf
        }
    }
}

/** Parsed message: field number → values (Long for varints, ByteArray for length-delimited). */
class ProtoMessage(private val fields: Map<Int, List<Any>>) {
    fun has(f: Int) = fields.containsKey(f)
    fun long(f: Int): Long? = fields[f]?.firstOrNull() as? Long
    fun int(f: Int): Int? = long(f)?.toInt()
    fun bytes(f: Int): ByteArray? = fields[f]?.firstOrNull() as? ByteArray
    fun string(f: Int): String? = bytes(f)?.decodeToString()
    fun msg(f: Int): ProtoMessage? = bytes(f)?.let(::parse)

    companion object {
        fun parse(data: ByteArray): ProtoMessage {
            val map = LinkedHashMap<Int, MutableList<Any>>()
            val inp = data.inputStream()
            while (inp.available() > 0) {
                val tag = ProtoWriter.readVarint(inp)
                val field = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> map.getOrPut(field) { mutableListOf() }.add(ProtoWriter.readVarint(inp))
                    2 -> {
                        val len = ProtoWriter.readVarint(inp).toInt()
                        val b = ByteArray(len)
                        var off = 0
                        while (off < len) { val n = inp.read(b, off, len - off); if (n < 0) throw EOFException(); off += n }
                        map.getOrPut(field) { mutableListOf() }.add(b)
                    }
                    5 -> inp.skip(4)
                    1 -> inp.skip(8)
                    else -> return ProtoMessage(map)
                }
            }
            return ProtoMessage(map)
        }
    }
}

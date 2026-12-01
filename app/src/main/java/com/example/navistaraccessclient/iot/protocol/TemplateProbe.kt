package com.example.navistaraccessclient.iot.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.Locale
import kotlin.math.sqrt

/**
 * Thăm dò định dạng template của server (chỉ để ghi log, KHÔNG dùng để so khớp).
 * Mục đích: đoán template là mảng float32 bao nhiêu chiều, đã chuẩn hoá L2 chưa
 * → mang kết quả hỏi GVHD về "BK engine".
 */
object TemplateProbe {
    fun describe(b64: String): String {
        val bytes = try {
            Base64.getDecoder().decode(b64.trim())
        } catch (e: IllegalArgumentException) {
            return try { Base64.getMimeDecoder().decode(b64).let { "mime ${it.size}B" } } catch (e2: Exception) { "không phải base64 (${b64.length} ký tự)" }
        }
        if (bytes.isEmpty()) return "0B"
        val sb = StringBuilder("${bytes.size}B")
        if (bytes.size % 4 == 0) {
            val n = bytes.size / 4
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var sum = 0.0
            var finite = true
            for (i in 0 until n) {
                val f = buf.getFloat(i * 4)
                if (f.isNaN() || f.isInfinite()) { finite = false; break }
                sum += f.toDouble() * f
            }
            sb.append(", float32LE×$n")
            if (finite) sb.append(", L2=${String.format(Locale.US, "%.3f", sqrt(sum))}") else sb.append(", có NaN/Inf (không phải float32LE thuần?)")
        }
        return sb.toString()
    }

    /** Tóm tắt 1 danh sách template, vd "FaceTemps=1[2048B, float32LE×512, L2=1.000]" */
    fun summary(name: String, list: List<String>): String =
        if (list.isEmpty()) "$name=0" else "$name=${list.size}[${describe(list.first())}]"
}

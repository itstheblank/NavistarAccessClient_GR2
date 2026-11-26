package com.example.navistaraccessclient.utils

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.util.Log
import androidx.camera.core.ImageProxy

object BitmapUtils {
    /**
     * Convert ImageProxy to a Bitmap with the correct rotation applied.
     * Bitmap trung gian (chưa xoay) được recycle ngay để tránh rác bộ nhớ.
     */
    fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap? {
        val bitmap = try { imageProxy.toBitmap() } catch (e: Exception) {
            Log.e("BitmapUtils", "toBitmap failed", e); return null
        }
        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        if (rotationDegrees == 0) return bitmap

        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    /**
     * Khung VUÔNG quanh tâm mặt: cạnh = cạnh lớn nhất của box × (1 + 2·padding), dịch vào trong ảnh.
     * Vuông để resize về 112x112 không làm méo mặt — box ML Kit có thể dọc (ACCURATE) hoặc gần vuông (FAST),
     * nếu cắt theo đúng tỉ lệ box thì ảnh đăng ký và ảnh camera bị méo khác nhau → sim tụt.
     */
    fun squareFaceRect(box: Rect, imgW: Int, imgH: Int, padding: Float = 0.15f): Rect {
        val side = (maxOf(box.width(), box.height()) * (1 + 2 * padding)).toInt()
            .coerceAtMost(minOf(imgW, imgH))
        val left = (box.centerX() - side / 2).coerceIn(0, imgW - side)
        val top = (box.centerY() - side / 2).coerceIn(0, imgH - side)
        return Rect(left, top, left + side, top + side)
    }

    /**
     * Cắt mặt theo khung vuông [squareFaceRect] (15% padding) rồi resize về 112x112 px.
     * Ảnh nguồn KHÔNG bị recycle ở đây — người gọi tự quản lý.
     */
    fun cropFace(srcBitmap: Bitmap, boundingBox: Rect, targetSize: Int = 112): Bitmap? {
        return try {
            val r = squareFaceRect(boundingBox, srcBitmap.width, srcBitmap.height)
            if (r.width() <= 0 || r.height() <= 0) return null

            val cropped = Bitmap.createBitmap(srcBitmap, r.left, r.top, r.width(), r.height())
            val scaled = Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
            if (scaled !== cropped && cropped !== srcBitmap) cropped.recycle()
            scaled
        } catch (e: Exception) {
            Log.e("BitmapUtils", "cropFace failed", e)
            null
        }
    }
}

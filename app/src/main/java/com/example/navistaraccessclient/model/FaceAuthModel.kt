package com.example.navistaraccessclient.model

import android.graphics.Bitmap
import android.graphics.Rect
import com.example.navistaraccessclient.iot.protocol.DaySchedule

/**
 * Face Authentication status
 */
enum class AuthStatus{
    IDLE,           // No face detected or face is not inside the oval
    DETECTED,       // Face detected, processing to recognize
    SUCCESS,        // Auth success
    FAILED,         // Mismatch (stranger)
    MULTIPLE_FACES  // Warning: There are 2 or more people in the frame
}

/**
 * Face Recognition result
 */
data class FaceAuthResult(
    val status: AuthStatus,
    val userId: String? = null,
    val userName: String? = null,
    val confidence: Float = 0f,
    val message: String = ""
)

/**
 * Template sinh trắc do server gửi (push_biometric), lưu nguyên chuỗi base64.
 * Định dạng thuộc engine của Lab → app CHƯA so khớp được với vector MobileFaceNet,
 * nhưng phải lưu lại để: (1) ACK đúng nghĩa "đã lưu", (2) sau này có engine thì dùng ngay.
 */
data class ServerTemplates(
    val faceTemps: List<String> = emptyList(),
    val irFaceTemps: List<String> = emptyList(),
    val bkFaceTemps: List<String> = emptyList(),
    val bkIrFaceTemps: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = faceTemps.isEmpty() && irFaceTemps.isEmpty() && bkFaceTemps.isEmpty() && bkIrFaceTemps.isEmpty()
    val total: Int get() = faceTemps.size + irFaceTemps.size + bkFaceTemps.size + bkIrFaceTemps.size
}

/**
 * Data for users who have registered their faces in the system.
 * [embedding] rỗng = người từ server chưa có mặt cho model của app (chỉ có template của Lab).
 */
data class RegisteredUser(
    val id: String,
    val name: String,
    val embedding: FloatArray,
    val bioId: Long? = null,
    val idNumber: String? = null,
    val lstTimes: List<DaySchedule>? = null,
    val templates: ServerTemplates? = null
) {
    /** Có vector khuôn mặt để app tự nhận diện */
    val hasLocalFace: Boolean get() = embedding.isNotEmpty()

    companion object {
        fun serverId(bioId: Long) = "BIO_$bioId"
    }
}

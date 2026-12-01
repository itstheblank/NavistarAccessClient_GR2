# BÁO CÁO TIẾN ĐỘ – GIAI ĐOẠN 3: TÍCH HỢP IoT QUA MQTT

**Họ và tên:** Trần Sỹ Nguyên
**MSSV:** 20235985
**Dự án:** Hệ thống Kiểm soát Ra vào IoT (Android Client)
**Học phần:** Đồ án môn học 2 (GR2) / Thực tập Công nghiệp
**Thời gian GĐ 3:** 12/11/2026 – 01/12/2026
**Tài liệu giao thức:** *Device MQTT Integration Guide* (`gistfile1.md`) của Lab

---

## 1. TỔNG QUAN

GĐ 3 đưa ứng dụng từ chế độ nhận diện offline (GĐ 0–2) sang **thiết bị IoT thật của hệ thống kiểm soát ra vào của Lab**:

```
Camera → ML Kit → MobileFaceNet (on-device) → AccessEventGate (chống gửi lặp)
   → DeviceAgent → MqttV5Connection ──MQTT v5──► EMQX Broker của Lab ◄──► Server (api-acs)
                         ▲                                                      │
                         └──── push_config / command / push_biometric ◄─────────┘
```

**Kết quả chính (kiểm thử với server thật ngày 01/12/2026):**

* ✅ Lấy token MQTT từ `api-acs`, kết nối broker của Lab, thiết bị hiện **online** trên trang quản trị.
* ✅ `healthcheck` mỗi 30 giây, server nhận đúng trạng thái thiết bị.
* ✅ Gửi bản tin `access` cho mỗi lượt quẹt mặt (thành công / thất bại).
* ✅ Nhận `push_biometric` của 2 người (BioId 5199, 3782), lưu đủ template, gửi ACK `device_received_bio`. **GVHD đã xác nhận trên api-acs là đồng bộ sinh trắc thành công.**

### Stack bổ sung so với GĐ 2

| Thành phần | Thư viện / Ghi chú |
|---|---|
| MQTT | Eclipse Paho **MQTT v5** client 1.2.5 (bỏ bản v3 đã khai báo ở GĐ 2) |
| JSON | `org.json` (Android); `org.json:json:20240303` cho unit test |
| HTTP lấy token | `HttpURLConnection` + SHA-256 / Base64 của JDK |
| Lưu trữ | `AtomicFile` (JSON) + `SharedPreferences` |
| Công cụ test | Mosquitto (broker local) + `tools/mock_lab_server.py` (giả lập server, Python + paho-mqtt) |

---

## 2. THÔNG SỐ KẾT NỐI ĐÃ CHỐT VỚI GVHD

| Hạng mục | Giá trị |
|---|---|
| Lấy token | `POST https://api-acs.soictlab.com/api/devicecomm/getmqtttoken` · body `{ MacAddress, Password }` với `Password = Base64(SHA-256(UTF8(MAC + salt)))` |
| Broker | `140.245.111.199:1883` (TCP, không TLS), EMQX, MQTT 5.0 |
| Xác thực MQTT | ClientId = Username = MAC; Password = token (**lấy token mới trước mỗi lần kết nối lại**) |
| Phiên | `cleanStart = false` + session expiry, keep-alive 60 s, tự kết nối lại (backoff 5 s → 60 s) |
| MAC thiết bị | Cố định `1A:83:FC:29:A1:4C` (dùng chung trong mọi payload) |
| Subscribe | 6 topic `iot/server/<type>/<MAC>` QoS 2 (dự phòng: wildcard `iot/server/+/<MAC>`) |
| Mở cửa vật lý | Chỉ cần **giả lập** (`SimulatedDoorController`) |

---

## 3. KIẾN TRÚC MODULE IoT

Toàn bộ nằm trong package `iot/` (~1.600 dòng Kotlin), tách khỏi phần nhận diện; ViewModel chỉ nối 2 phía.

| File | Vai trò |
|---|---|
| `protocol/Topics.kt` | Bảng topic + QoS theo tài liệu, tách loại bản tin từ topic |
| `protocol/DeviceMessages.kt` | Bản tin thiết bị → server (healthcheck, access, doorstatus, command_resp, device_sync_bio, device_received_bio, setting_changed) |
| `protocol/ServerMessages.kt` | Đọc bản tin server → thiết bị (push_config, command, push_biometric, …). Bỏ qua khoá lạ, chấp nhận khoá thiếu |
| `protocol/AccessSchedule.kt` | Kiểm tra lịch ra vào từ `LstTimes` |
| `protocol/IotTime.kt` | Định dạng thời gian (ISO 8601 UTC cho thiết bị; `yyyy-MM-dd HH:mm:ss` UTC của server) |
| `protocol/TemplateProbe.kt` | Ghi log kích thước / định dạng template để phân tích |
| `TokenClient.kt` | Gọi API lấy token MQTT |
| `MqttV5Connection.kt` | Vòng kết nối: lấy token → connect → subscribe → chờ mất kết nối → lặp lại |
| `DeviceAgent.kt` | "Bộ não" IoT: xử lý bản tin, healthcheck, đồng bộ sinh trắc, quyết định mở cửa, gửi `access`. Chạy trên **1 luồng riêng** nên không cần khoá |
| `DeviceConfig.kt` / `DeviceStateStore.kt` | Cấu hình kết nối và trạng thái (Direction, DoorId, disable / emergency…) lưu qua khởi động lại |
| `OfflineAccessQueue.kt` | Hàng đợi `access` khi mất mạng (tối đa 500, gửi lại với `IsResend = true`, giữ nguyên `AccessTime`) |
| `DoorController.kt` | Cửa mô phỏng (mở theo `LOCKER_TIME_HOLD`, giữ mở khi khẩn cấp) |

Ngoài `iot/`:
* `model/AccessEventGate.kt`: gom các frame liên tiếp thành **1 lượt ra vào**, cùng người chỉ ghi lại sau 10 s → không gửi lặp khi 1 người đứng lâu trước cửa.
* `model/FaceImageEnroller.kt`: trích vector MobileFaceNet từ `FaceImg` base64 (EXIF, thử xoay, lọc khung trùng / khung nhỏ, crop vuông).
* Giao diện: chip trạng thái kết nối, mục **"Kết nối hệ thống Lab"** trong Cài đặt (URL, broker, MAC, salt), overlay debug 2 dòng (sự kiện IoT gần nhất + `push_biometric` gần nhất), danh sách người từ server kèm nút **"Gán mặt"**.

---

## 4. CÁC BẢN TIN ĐÃ TRIỂN KHAI

### 4.1 Thiết bị → server

| Topic | QoS | Khi nào gửi | Trạng thái |
|---|---|---|---|
| `healthcheck` | 0 | Mỗi 30 s, ngay sau khi kết nối, sau khi đổi config / cửa | ✅ Đã chạy với server thật |
| `access` | 2 | Mỗi lượt quẹt mặt (`FACE_NOT_MATCH`, `NO_SCHEDULE`, thiết bị bị disable…) | ✅ Đã chạy với server thật |
| `doorstatus` | 1 | Cửa (mô phỏng) đổi trạng thái | ✅ |
| `command_resp` | 2 | Trả lời **mọi** lệnh (kể cả lệnh trùng / quá hạn / không hiểu) | ✅ (test với giả lập) |
| `device_sync_bio` | 2 | Lúc kết nối + mỗi 30 s khi không đang đồng bộ | ✅ |
| `device_received_bio` | 2 | ACK cho mỗi `push_biometric` đã lưu | ✅ GVHD xác nhận trên api-acs |
| `sync_required_door`, `setting_changed` | 1 | — | ⏸ Ngoài phạm vi GĐ 3 |

### 4.2 Server → thiết bị

| Topic | Xử lý |
|---|---|
| `push_config` (retained) | Chỉ áp các trường có mặt (dạng ngắn và đầy đủ), lưu lại, báo healthcheck ngay để server thấy đã khớp. `IDENTIFY_THRESHOLD` chỉ áp khi bật tuỳ chọn (thang đo của Lab khác MobileFaceNet) |
| `command` | `REMOTE_OPEN`, `EMERGENCY_OPEN`, `CLOSE_DOOR`, `ENABLE_DEVICE`, `DISABLE_DEVICE`; bỏ lệnh quá `CmdTime + CmdTimeout`; chống xử lý trùng `CmdId` (50 lệnh gần nhất); trạng thái lưu qua khởi động lại |
| `push_biometric` | `NEW_BIO` / `DELETE_BIO`, xem mục 5 |
| `push_required_door`, `notify_access_depend`, `update_apk` | Nhận và ghi log, chưa xử lý (anti-passback, cập nhật APK: ngoài phạm vi GĐ 3) |

---

## 5. ĐỒNG BỘ SINH TRẮC (`push_biometric`)

### 5.1 Luồng đồng bộ (mục 6 của tài liệu)

1. Thiết bị gửi `device_sync_bio` với **toàn bộ** `BioId` đang lưu (rỗng khi lần đầu).
2. Nhận `push_biometric` đầu tiên → chuyển sang *đang đồng bộ*, ngừng gửi `device_sync_bio`.
3. Mỗi bản tin: lưu / xoá theo `BioId` (idempotent, nhận trùng QoS 1 không sao) → gửi `device_received_bio`.
4. `SyncEnded = true` → hết vòng, tiếp tục gửi `device_sync_bio` định kỳ.
5. Dự phòng: 2 phút không có bản tin nào khi đang đồng bộ → coi như mất `SyncEnded`.

### 5.2 Thay đổi quan trọng ngày 01/12/2026

Thiết kế ban đầu (17/11) dựa trên `FaceImg`: app tự trích vector từ ảnh, **không có ảnh hợp lệ thì không ACK**. Khi test với server thật, server **không gửi `FaceImg`** nên bản tin bị từ chối.

GVHD làm rõ: server lưu sinh trắc dạng **template base64** trong 4 trường `FaceTemps`, `IrFaceTemps`, `BkFaceTemps`, `BkIrFaceTemps` (2 trường `Bk*` chưa có trong tài liệu); `FaceImg` / `FingerImg` / `IrisImg` null là bình thường và vẫn phải ACK. Đã sửa:

* Đọc đủ 4 trường template (nhận cả mảng, chuỗi đơn hoặc null).
* `NEW_BIO` luôn **lưu người + template rồi ACK**. Có `FaceImg` thì trích thêm vector; chỉ không ACK khi `IsNoTemplate = true`, không có template và ảnh lỗi.
* Subscribe từng topic cụ thể để EMQX hiển thị rõ subscription `push_biometric` (trước đó chỉ có 1 dòng wildcard nên GVHD không thấy).
* Bổ sung `device_sync_bio` (trước đó chưa gửi).
* `verify()` bỏ qua người chưa có vector (tránh lỗi so 2 vector khác số chiều).

### 5.3 Dữ liệu lưu trên thiết bị

File `files/registered_faces.json` (bộ nhớ riêng của app, ghi bằng `AtomicFile`, loại khỏi Auto Backup). Mỗi người:

| Trường | Nguồn |
|---|---|
| `id` | `BIO_<BioId>` (người từ server) hoặc `USER_xxxxxxxx` (đăng ký tại máy) |
| `name` | `FullName` |
| `bioId`, `idNumber` | `BioId`, `IdNumber` |
| `lstTimes` | `LstTimes` (lịch theo ngày) |
| `templates` | `FaceTemps`, `IrFaceTemps`, `BkFaceTemps`, `BkIrFaceTemps` (giữ nguyên base64) |
| `embedding` | Vector MobileFaceNet 192 chiều; **rỗng** nếu người đó chưa có mặt cho app |

`DoorId` (từ `push_biometric`) và `Direction` (từ `push_config`) lưu trong `shared_prefs/device_state.xml`.

---

## 6. KIỂM THỬ

### 6.1 Unit test (JVM, không cần thiết bị)

| File | Số test | Nội dung |
|---|---|---|
| `IotProtocolTest` | 19 | Tạo / đọc mọi bản tin, mật khẩu token, topic, `push_config` 2 dạng, lệnh quá hạn, `push_biometric` (mẫu tài liệu, chỉ có template + ảnh null, template dạng chuỗi), `TemplateProbe` |
| `AccessScheduleTest` | 12 | `LstTimes`, khoảng ngày / giờ, lịch rỗng → từ chối |
| `AccessEventGateTest` | 7 | Gom frame thành lượt, chống gửi lặp 10 s |

### 6.2 Môi trường giả lập (local)

Mosquitto + `mock_lab_server.py` giả lập API token và worker MQTT: gửi `push_config`, các lệnh `command` (kể cả lệnh trùng / quá hạn), `push_biometric` kèm ảnh thật (`bio`, `bionotime`, `delbio`), kiểm tra ACK đang chờ (`pending`). Dùng để test toàn bộ luồng trước khi lên server thật.

### 6.3 Server thật của Lab (01/12/2026)

| Kịch bản | Kết quả |
|---|---|
| Lấy token với MAC + salt | ✅ |
| Kết nối broker, thiết bị online trên api-acs | ✅ |
| `healthcheck` định kỳ (Direction OUT, IsFace = true) | ✅ |
| Người lạ quẹt mặt → `access` `FACE_NOT_MATCH`, `Abnormal = true` | ✅ |
| Server đẩy 2 người → lưu đủ 4 loại template, ACK `device_received_bio` | ✅ GVHD xác nhận trên api-acs |
| Danh sách người hiển thị trong Cài đặt ("template server: 4") | ✅ |

---

## 7. HẠN CHẾ CÒN LẠI

* **Chưa so khớp được template của Lab:** template server là của engine khác (BK engine), không so sánh trực tiếp được với vector MobileFaceNet của app. Người từ server cần **"Gán mặt"** tại máy thì app mới nhận diện được. Đang chờ GVHD cho biết định dạng (model, số chiều, float32, chuẩn hoá L2, ngưỡng) hoặc cấp model.
* Chưa lưu `FromDate`, `ToDate`, `FromTime`, `ToTime`, `ActiveDays` (chỉ dùng `LstTimes`); chưa lưu `FingerTemps`, `IrisTemps`.
* Chưa rõ `LstTimes` là giờ VN hay UTC (tài liệu ghi UTC) → cần GVHD xác nhận.
* Chưa xử lý `push_required_door` / `notify_access_depend` (anti-passback), `update_apk`, `setting_changed`.
* Lọc khung trùng (≥ 0.6) và khung nhỏ (< 0.4) khi đọc `FaceImg` là quyết định tạm, chờ GVHD xác nhận.
* Lưu trữ bằng file JSON, chưa dùng Room (dự kiến GĐ 4).
* Cửa mới ở mức mô phỏng.

## 8. BƯỚC TIẾP THEO – GIAI ĐOẠN 4

* Chuyển `registered_faces.json` và hàng đợi offline sang **Room**; lưu đủ các trường lịch của `push_biometric`.
* Đo RAM / độ ổn định khi kết nối MQTT liên tục ≥ 30 phút và qua đêm; thử mất mạng → gửi lại offline.
* Khi có thông tin từ GVHD: so khớp trực tiếp với `BkFaceTemps` (hoặc nhận `FaceImg` với `IsNoTemplate = true`).
* Xử lý anti-passback (`push_required_door`, `notify_access_depend`) nếu nằm trong phạm vi.

---

## PHỤ LỤC – LỊCH SỬ COMMIT GĐ 3

| Commit    | Ngày | Nội dung |
|-----------|---|---|
| `8d1351e` | 12/11 | (A) Model giao thức MQTT, lấy token, lịch ra vào, 35 unit test |
| `b4f2fd0` | 14/11 | (B) Kết nối MQTT v5 + token, DeviceAgent, hàng đợi offline, cửa mô phỏng |
| `b876ed0` | 14/11 | Sửa hằng số reason code Paho v5 |
| `c64a8a3` | 14/11 | (C) Nối ViewModel + UI: chip trạng thái, mục "Kết nối hệ thống Lab" |
| `75702da` | 14/11 | Giả lập server + cấu hình Mosquitto |
| `4b27805` | 17/11 | (D1) Lưu người từ server: BioId, IdNumber, LstTimes |
| `461bc49` | 18/11 | (D2) Đăng ký mặt từ FaceImg, kiểm tra LstTimes, ACK `device_received_bio` |
| `fef1722` | 18/11 | (D3) Giả lập gửi FaceImg thật và DELETE_BIO |
| `d2b66c1` | 18/11 | (E1) Sửa hướng ảnh FaceImg (EXIF + thử xoay) |
| `c163163` | 18/11 | (E2) Overlay debug giữ kết quả `push_biometric` gần nhất |
| `cc39dc4` | 18/11 | (E3) Bỏ khung trùng / khung nhỏ |
| `780aef6` | 26/11 | (E4) Crop vuông + FAST trước |
| `bcc5c99` | 01/12 | Lưu template server + ACK khi FaceImg null, `device_sync_bio`, subscribe từng topic, nút "Gán mặt" |

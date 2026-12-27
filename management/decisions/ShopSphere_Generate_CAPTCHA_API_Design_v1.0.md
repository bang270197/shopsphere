# ShopSphere -- Generate CAPTCHA API Design

**Version:** 1.0\
**Module:** Identity & Access\
**Status:** Request, Response và Error Contracts đã chốt

------------------------------------------------------------------------

## 1. Tổng quan

Generate CAPTCHA API tạo CAPTCHA challenge để bổ sung lớp bảo vệ cho
Login API, giúp tăng chi phí của automated login, brute-force và
credential-stuffing attacks.

CAPTCHA không thay thế Rate Limiting hoặc Account Lockout.

### 1.1. Phạm vi áp dụng

  Authentication API   Bắt buộc CAPTCHA
  -------------------- ------------------
  Register             Không
  Login                Có
  Logout               Không
  Get Current User     Không
  Change Password      Không
  Generate CAPTCHA     Không

### 1.2. API Specification

  Thuộc tính       Giá trị
  ---------------- -----------------------------
  Method           `POST`
  Endpoint         `/api/v1/auth/captcha`
  Authentication   Public -- không yêu cầu JWT
  Authorization    Không yêu cầu Role
  Content-Type     `application/json`
  Request Body     Không có
  Success Status   `200 OK`

------------------------------------------------------------------------

## 2. Request Contract

API không có Request Body.

``` http
POST /api/v1/auth/captcha
```

Client không được gửi `userId`, `username`, `email` hoặc
`captchaAnswer`. Mỗi request hợp lệ tạo một challenge mới.

------------------------------------------------------------------------

## 3. Response Contract

### 3.1. Success Response

**HTTP Status:** `200 OK`

``` json
{
  "success": true,
  "data": {
    "captchaId": "f8c2d4a1-7b23-4e56-9a12-123456789abc",
    "image": "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAA...",
    "expiresIn": 300
  },
  "timestamp": "2026-12-25T09:00:00Z"
}
```

### 3.2. Response Fields

  -----------------------------------------------------------------------
  Field             Type              Required          Description
  ----------------- ----------------- ----------------- -----------------
  `success`         Boolean           Yes               Trạng thái xử lý

  `data`            Object            Yes               CAPTCHA data

  `captchaId`       String (UUID)     Yes               Định danh CAPTCHA
                                                        challenge

  `image`           String            Yes               Ảnh PNG dạng
                                                        Base64 Data URI

  `expiresIn`       Integer           Yes               Thời gian hết
                                                        hạn, tính bằng
                                                        giây

  `timestamp`       String            Yes               Thời điểm server
                                                        trả response, UTC
                                                        ISO-8601
  -----------------------------------------------------------------------

### 3.3. Quy định `captchaId`

-   Sinh UUID ngẫu nhiên.
-   Mỗi challenge có một ID riêng biệt; không tái sử dụng ID.
-   Client gửi ID này khi gọi Login API.
-   `captchaId` không phải thông tin xác thực độc lập.

### 3.4. Quy định `image`

-   Định dạng PNG.
-   Trả về dưới dạng Base64 Data URI: `data:image/png;base64,...`.
-   Không trả đáp án CAPTCHA.
-   Không đưa đáp án vào URL, HTTP Header hoặc log.

Frontend có thể hiển thị ảnh trực tiếp:

``` tsx
<img src={captcha.image} alt="CAPTCHA" />
```

### 3.5. Quy định `expiresIn`

-   Giá trị: `300` giây (5 phút).
-   Server lưu thời điểm hết hạn thực tế và là nguồn xác định CAPTCHA
    còn hiệu lực hay không.
-   Client chỉ dùng giá trị này để hiển thị thời gian còn lại; không
    quyết định tính hợp lệ dựa trên đồng hồ client.

------------------------------------------------------------------------

## 4. HTTP Response Headers

Response thành công:

``` http
HTTP/1.1 200 OK
Content-Type: application/json
Cache-Control: no-store, no-cache, must-revalidate
Pragma: no-cache
Expires: 0
```

  Header            Mục đích
  ----------------- ------------------------------------------
  `Content-Type`    Xác định JSON response
  `Cache-Control`   Không lưu response vào cache
  `Pragma`          Hỗ trợ HTTP client/proxy cũ
  `Expires`         Không cho phép sử dụng response cache cũ

CDN và Reverse Proxy không được cache response CAPTCHA.

------------------------------------------------------------------------

## 5. Error Contract

### 5.1. Error Response Format

``` json
{
  "success": false,
  "error": {
    "code": "TOO_MANY_REQUESTS",
    "message": "Too many CAPTCHA requests. Please try again later."
  },
  "timestamp": "2026-12-25T09:00:00Z"
}
```

### 5.2. Error Codes

  -------------------------------------------------------------------------------
  HTTP Status       Error Code                Message           Điều kiện
  ----------------- ------------------------- ----------------- -----------------
  400               `INVALID_REQUEST`         Invalid request.  Request không hợp
                                                                lệ hoặc chứa body
                                                                không được hỗ trợ
                                                                theo chính sách
                                                                API

  429               `TOO_MANY_REQUESTS`       Too many CAPTCHA  Client vượt Rate
                                              requests. Please  Limit
                                              try again later.  

  500               `INTERNAL_SERVER_ERROR`   An unexpected     Lỗi nội bộ khi
                                              error occurred.   sinh CAPTCHA hoặc
                                                                render ảnh

  503               `SERVICE_UNAVAILABLE`     CAPTCHA service   CAPTCHA storage
                                              is temporarily    hoặc dịch vụ phụ
                                              unavailable.      thuộc tạm thời
                                              Please try again  không khả dụng
                                              later.            
  -------------------------------------------------------------------------------

### 5.3. Rate Limit Response

Rate Limit áp dụng theo IP. Khi vượt giới hạn, API trả `429` và
`Retry-After`.

``` http
HTTP/1.1 429 Too Many Requests
Retry-After: 60
```

Có thể bổ sung giới hạn theo browser/session trong giai đoạn sau. Chỉ
tin cậy IP từ forwarding headers khi request đi qua trusted proxy.

### 5.4. Nguyên tắc lỗi

-   Không trả stack trace hoặc thông tin nội bộ.
-   Không trả CAPTCHA answer hoặc storage key.
-   Chỉ trả `200 OK` sau khi challenge đã được lưu thành công.
-   Nếu không thể lưu challenge, trả lỗi phù hợp; không trả ảnh mà
    server không thể xác thực sau đó.

------------------------------------------------------------------------

## 6. Business Rules

  STT   Quy tắc            Chính sách
  ----- ------------------ --------------------------------------------
  1     CAPTCHA Type       Image CAPTCHA
  2     Image Format       PNG
  3     Character Length   6 ký tự
  4     Character Set      Chữ cái và chữ số
  5     Case Sensitivity   Không phân biệt hoa/thường
  6     Expiration         5 phút
  7     Usage              Một lần duy nhất
  8     Answer Storage     Không lưu plaintext
  9     Storage            In-memory cho local MVP; Redis khi mở rộng
  10    Rate Limit         Theo IP

### 6.1. Quy tắc sử dụng

-   Mỗi lần Generate tạo challenge mới.
-   Challenge hết hạn không được sử dụng.
-   Challenge đã sử dụng không được sử dụng lại.
-   CAPTCHA answer không bao giờ được trả về client.
-   CAPTCHA answer không được lưu dạng plaintext.
-   Challenge phải được tiêu thụ ngay khi có lần xác thực, dù đáp án
    đúng hay sai.
-   Không cho phép nhiều request đồng thời cùng xác thực thành công một
    challenge.

### 6.2. Storage Strategy

**Local MVP -- In-memory**

Phù hợp với môi trường phát triển một application instance.

Hạn chế: - Dữ liệu mất khi ứng dụng restart. - Không chia sẻ challenge
giữa nhiều instance. - Không phù hợp với horizontal scaling hoặc
production multi-instance.

**Giai đoạn mở rộng -- Redis**

Redis phù hợp khi ShopSphere chạy nhiều instance hoặc chuyển sang kiến
trúc Microservices. Có thể dùng TTL để tự động loại bỏ challenge hết
hạn.

------------------------------------------------------------------------

## 7. Security Design

1.  CAPTCHA answer phải được sinh bằng Secure Random.
2.  Không lưu đáp án dạng plaintext; lưu HMAC của đáp án bằng secret
    phía server.
3.  `captchaId` phải đủ ngẫu nhiên và khó đoán.
4.  CAPTCHA có thời hạn 5 phút.
5.  CAPTCHA chỉ sử dụng được một lần.
6.  Xác thực và tiêu thụ challenge phải atomic.
7.  Không log CAPTCHA answer, secret hoặc dữ liệu nhạy cảm.
8.  Rate Limit API Generate CAPTCHA theo IP.
9.  Không cache response CAPTCHA.
10. CAPTCHA chỉ tăng chi phí của bot, không đảm bảo ngăn chặn hoàn toàn
    automated attacks. Cần kết hợp Rate Limiting, Account Lockout và
    giám sát hành vi bất thường.

### 7.1. Atomic Verify & Consume

Khi triển khai Redis, có thể sử dụng Lua Script để kiểm tra và tiêu thụ
challenge trong một thao tác nguyên tử.

Với In-memory storage, thao tác kiểm tra trạng thái, kiểm tra đáp án và
đánh dấu đã sử dụng phải được đồng bộ để tránh race condition.

------------------------------------------------------------------------

## 8. Processing Flow

``` mermaid
flowchart TD
    A["Frontend"] -->|"POST /api/v1/auth/captcha"| B["CaptchaController"]
    B --> C["Rate Limiter"]
    C --> D["CaptchaService"]
    D --> E["Generate random answer"]
    E --> F["Generate captchaId"]
    F --> G["Render PNG image"]
    G --> H["Calculate HMAC answer"]
    H --> I["Save challenge with TTL 300s"]
    I --> J["Return captchaId + Base64 image"]
    J --> A
```

### Chi tiết xử lý

1.  Frontend gọi Generate CAPTCHA API.
2.  Backend kiểm tra Rate Limit.
3.  CAPTCHA Service sinh đáp án ngẫu nhiên.
4.  Sinh `captchaId`.
5.  Render ảnh PNG.
6.  Tính HMAC từ đáp án bằng secret phía server.
7.  Lưu challenge cùng TTL 300 giây.
8.  Chỉ sau khi lưu thành công, trả `captchaId`, `image`, `expiresIn`.
9.  Frontend hiển thị CAPTCHA.

------------------------------------------------------------------------

## 9. Tích hợp với Login API

Login Request Contract hiện tại cần được cập nhật ở phiên bản tiếp theo
để nhận thêm hai trường CAPTCHA:

``` json
{
  "identifier": "customer01",
  "password": "StrongPass123",
  "captchaId": "f8c2d4a1-7b23-4e56-9a12-123456789abc",
  "captchaAnswer": "A7K9PX"
}
```

Đây là đề xuất cập nhật cho Login Request Contract v2.0; chưa thay thế
hợp đồng Login đã chốt trước đó cho đến khi thiết kế và xác nhận riêng.

### 9.1. Luồng tích hợp dự kiến

``` mermaid
sequenceDiagram
    participant FE as Frontend
    participant API as Authentication API
    participant CS as Captcha Service
    participant AS as Auth Service

    FE->>API: POST /auth/captcha
    API->>CS: Generate challenge
    CS-->>API: captchaId + image
    API-->>FE: CAPTCHA Response

    FE->>API: POST /auth/login + captchaId + captchaAnswer
    API->>CS: Verify and consume challenge
    CS-->>API: CAPTCHA valid/invalid

    alt CAPTCHA invalid
        API-->>FE: CAPTCHA error
    else CAPTCHA valid
        API->>AS: Authenticate identifier + password
        AS-->>API: Authentication result
        API-->>FE: Login Response
    end
```

**Nguyên tắc:** CAPTCHA được tiêu thụ khi thực hiện xác thực, kể cả khi
đáp án sai. Challenge không được tái sử dụng sau lần xác thực đó.

------------------------------------------------------------------------

## 10. Acceptance Criteria

  STT   Test Case                      Expected Result
  ----- ------------------------------ --------------------------------
  1     Generate CAPTCHA thành công    Trả `200 OK`
  2     Kiểm tra `captchaId`           UUID hợp lệ
  3     Kiểm tra image                 PNG Base64 Data URI
  4     Kiểm tra `expiresIn`           300 giây
  5     Kiểm tra answer                Không xuất hiện trong Response
  6     Kiểm tra storage               Không lưu answer plaintext
  7     Kiểm tra TTL                   Challenge hết hạn sau 300 giây
  8     Generate nhiều lần             Mỗi lần có challenge riêng
  9     Vượt Rate Limit                Trả `429` và `Retry-After`
  10    Storage không khả dụng         Trả `503`
  11    Challenge hết hạn              Không được xác thực
  12    Challenge đã sử dụng           Không được xác thực lại
  13    Hai request verify đồng thời   Tối đa một request thành công
  14    Response Headers               Không cache response

------------------------------------------------------------------------

## 11. Implementation Checklist

-   [ ] Tạo CAPTCHA Generator.
-   [ ] Tạo CAPTCHA Image Renderer.
-   [ ] Tạo CAPTCHA Storage Interface.
-   [ ] Implement In-memory CAPTCHA Storage.
-   [ ] Sinh UUID cho CAPTCHA.
-   [ ] Sinh Secure Random Answer.
-   [ ] Implement HMAC Answer Storage.
-   [ ] Implement TTL 300 giây.
-   [ ] Implement Atomic Verify & Consume.
-   [ ] Implement Rate Limiting theo IP.
-   [ ] Implement Controller và Service.
-   [ ] Cấu hình HTTP Cache Headers.
-   [ ] Implement Error Handling.
-   [ ] Viết Unit Test và Integration Test.
-   [ ] Kiểm tra concurrency và race conditions.

------------------------------------------------------------------------

## 12. Trạng thái thiết kế

  Hạng mục                        Trạng thái
  ------------------------------- ------------------------
  Request Contract                Đã chốt
  Response Contract               Đã chốt
  Error Contract                  Đã chốt
  Business Rules                  Baseline đã thống nhất
  Security / Storage Strategy     Baseline đã thống nhất
  Login Request Contract v2.0     Chưa thiết kế
  Login Error Contract cập nhật   Chưa thiết kế
  Implementation                  Chưa triển khai

**Bước tiếp theo:** Cập nhật Login Request Contract v2.0 để tích hợp
`captchaId` và `captchaAnswer`, sau đó cập nhật Login Error Contract cho
các trường hợp CAPTCHA không hợp lệ, hết hạn hoặc đã sử dụng.

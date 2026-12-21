# Hướng dẫn test giao diện ShopSphere (mock data)

Phạm vi: frontend `projects/shopsphere/frontend`, chạy hoàn toàn trên mock data (không cần backend).
Căn cứ: yêu cầu sản phẩm đã thống nhất. Thấy hành vi lệch so với cột "Kết quả mong đợi" thì ghi lại thành bug.

## 1. Chuẩn bị

```bash
git clone https://github.com/bang270197/shopsphere.git
cd shopsphere/frontend
npm install
npm run dev          # mở http://localhost:3000
```

- Node 20 trở lên. Mở bằng `localhost` hoặc https. IP LAN qua http sẽ làm đăng nhập lỗi (`crypto.subtle`).
- Dữ liệu lưu ở `localStorage` của trình duyệt (khóa `shopsphere.mock-db`). **Reset toàn bộ:** DevTools → Application → Clear site data, rồi tải lại trang.
- Nên test cả desktop (~1366px) và mobile (~390px, bật Device Toolbar). Admin ưu tiên desktop, dùng được tới tablet.
- Khách và nhân viên là hai phiên độc lập. Dùng cửa sổ ẩn danh thứ hai nếu muốn đăng nhập song song.
- Mở Console. Mọi lỗi đỏ (đặc biệt hydration) đều đáng ghi lại.

## 2. Tài khoản demo (chỉ dùng cho mock)

**Khách hàng** (`/dang-nhap`)

| Tên | Đăng nhập bằng | Mật khẩu |
|---|---|---|
| Nguyễn Minh Anh | `minhanh@example.vn` hoặc `0901234567` | `matkhau123` |

Có thể tự đăng ký tài khoản mới tại `/dang-ky`.

**Nhân viên** (`/admin/dang-nhap`, chỉ dùng email)

| Vai trò | Email | Mật khẩu | Ghi chú |
|---|---|---|---|
| Admin (Lê Hoàng Nam) | `admin@shopsphere.vn` | `quantri123` | Có mọi quyền |
| Staff (Phạm Thu Hà) | `thuha@shopsphere.vn` | `nhanvien123` | Quyền mặc định của Staff |
| Staff (Đỗ Minh Quân) | `minhquan@shopsphere.vn` | `nhanvien123` | Quyền mặc định của Staff |
| Staff (Vũ Thị Lan) | `thilan@shopsphere.vn` | `nhanvien123` | **Đã vô hiệu hóa**, đăng nhập phải bị từ chối |

Quyền mặc định của Staff: `dashboard.view`, `products.view`, `inventory.view`, `orders.view`, `orders.manage`, `fulfilment.manage`.

## 3. Test case — Storefront (khách hàng)

Quy ước: **Bước** là việc bạn làm, **Mong đợi** là điều phải thấy.

### A. Trang chủ và điều hướng

| ID | Bước | Mong đợi |
|---|---|---|
| SF-01 | Mở `/` | Header, mega-menu danh mục, banner, sản phẩm nổi bật, bán chạy, flash sale hiển thị. Không lỗi Console |
| SF-02 | Rê chuột vào mega-menu (desktop) | Hiện danh mục con, bấm vào đi tới `/danh-muc/<slug>` |
| SF-03 | Thu nhỏ về mobile, mở menu hamburger | Drawer mở, đóng được, bấm danh mục đi đúng trang |
| SF-04 | Mở một URL không tồn tại, ví dụ `/abc` | Trang not-found tiếng Việt, có đường quay về trang chủ |
| SF-05 | Bấm các link footer / header như `/ho-tro/trung-tam-tro-giup`, `/ve-chung-toi`, `/khuyen-mai`, `/hang-moi`, `/flash-sale` | Mỗi trang mở được, không 404 chết. `/hang-moi`, `/khuyen-mai`, `/flash-sale` là trang giữ chỗ: hiện tiêu đề, dòng "Trang đang được xây dựng" và nút "Về trang chủ" (chưa có nội dung thật, không phải lỗi) |

### B. Danh sách, danh mục, tìm kiếm

| ID | Bước | Mong đợi |
|---|---|---|
| SF-10 | Vào `/danh-muc/<slug>` | Có breadcrumb, số kết quả, thẻ sản phẩm (ảnh, tên, giá, trạng thái kho). Mỗi lần hiện 12 sản phẩm |
| SF-11 | Bấm "Xem thêm" | Thêm sản phẩm, "Đang hiển thị X / Y sản phẩm" cập nhật, URL có `trang=` |
| SF-12 | Lọc theo khoảng giá, bật "còn hàng" | Danh sách thu hẹp đúng, có chip bộ lọc đang bật, URL đổi theo (`gia_min`, `gia_max`, `con_hang`) |
| SF-13 | Bấm "Xóa bộ lọc" hoặc xóa chip | Bộ lọc về mặc định |
| SF-14 | Đổi sắp xếp: Phổ biến, Mới nhất, Giá thấp→cao, Giá cao→thấp | Thứ tự đổi đúng, giá tăng/giảm đúng |
| SF-15 | Sau khi lọc, copy URL, mở tab mới | Trạng thái lọc/sắp xếp/trang giữ nguyên |
| SF-16 | Lọc xong bấm Back của trình duyệt | Quay về trạng thái lọc trước đó |
| SF-17 | Mobile: bấm nút "Bộ lọc" | Hiện ngăn lọc dạng bottom sheet, áp dụng được |
| SF-18 | Tìm `/tim-kiem?q=dien thoai` (không dấu) | Tìm được sản phẩm "Điện thoại" (không phân biệt hoa thường và dấu) |
| SF-19 | Tìm từ khóa vô nghĩa, ví dụ `zzzzzz` | Trạng thái "không có kết quả" có gợi ý và lối tắt danh mục |
| SF-20 | Xem sản phẩm hết hàng trong danh sách | Thẻ mờ, ghi "Hết hàng", không có nút thêm vào giỏ |

### C. Chi tiết sản phẩm

| ID | Bước | Mong đợi |
|---|---|---|
| SF-30 | Mở `/san-pham/<slug>` | Có gallery (ảnh chính + thumbnail), tên, mô tả, giá, "Mã SKU", trạng thái kho, bảng thông số, sản phẩm liên quan (6–8) |
| SF-31 | Chuyển ảnh bằng thumbnail / mũi tên (desktop) / vuốt (mobile) | Ảnh chính đổi |
| SF-32 | Sản phẩm đang giảm giá | Giá gốc gạch ngang, có nhãn `-xx%` |
| SF-33 | Sản phẩm có biến thể: chưa chọn biến thể, bấm "Thêm vào giỏ" | Có gợi ý bắt chọn biến thể, **không** thêm vào giỏ |
| SF-34 | Chọn biến thể | Giá, SKU, trạng thái kho, ảnh đổi theo biến thể. Tổ hợp không có hàng bị vô hiệu |
| SF-35 | Dùng bộ chọn số lượng (−, nhập, +) | Tối thiểu 1, tối đa = min(tồn kho, 10), không vượt được tồn kho |
| SF-36 | Bấm "Thêm vào giỏ" | Toast "Đã thêm vào giỏ hàng" có nút "Xem giỏ hàng", số trên icon giỏ ở header tăng ngay |
| SF-37 | Sản phẩm sắp hết hàng | Hiện "Chỉ còn N sản phẩm" |
| SF-38 | Sản phẩm hết hàng | Nút thêm vào giỏ và số lượng bị vô hiệu |
| SF-39 | Mobile | Có thanh dưới cố định chứa giá và nút thêm vào giỏ |

### D. Giỏ hàng (`/gio-hang`)

| ID | Bước | Mong đợi |
|---|---|---|
| SF-40 | Mở giỏ có sản phẩm | Mỗi dòng có ảnh, tên (là link), biến thể, SKU, đơn giá, số lượng, thành tiền, nút xóa. Panel tóm tắt "Tạm tính (N sản phẩm)" |
| SF-41 | Tăng/giảm số lượng | Thành tiền và tạm tính cập nhật. Không giảm xuống dưới 1 |
| SF-42 | Tăng vượt tồn kho | Bị chặn ở mức tồn kho, hiện "Chỉ còn N sản phẩm" |
| SF-43 | Bấm xóa một dòng | Dòng biến mất, toast "Đã xóa … khỏi giỏ hàng" có nút "Hoàn tác". Bấm "Hoàn tác" thì dòng quay lại |
| SF-44 | Xóa hết sản phẩm | Hiện "Giỏ hàng của bạn đang trống", nút "Tiếp tục mua sắm", gợi ý sản phẩm |
| SF-45 | Mở giỏ ở 2 tab, thêm sản phẩm ở tab này | Số trên header của tab kia tự cập nhật |
| SF-46 | Reload trang | Giỏ còn nguyên (lưu `localStorage`) |
| SF-47 | Bấm "Tiếp tục mua sắm" | Về trang chủ hoặc trang danh sách trước đó |
| SF-48 | Bấm "Tiến hành thanh toán" khi chưa đăng nhập | Chuyển sang `/dang-nhap?next=…` |

### E. Tài khoản

| ID | Bước | Mong đợi |
|---|---|---|
| SF-50 | Đăng nhập đúng bằng email | Vào `/tai-khoan` (hoặc trang `next` cùng site). Header hiện tên và menu (Tài khoản, Địa chỉ, Đơn hàng của tôi, Đăng xuất) |
| SF-51 | Đăng xuất rồi đăng nhập bằng số điện thoại `0901234567` | Đăng nhập thành công. Đăng xuất **giữ nguyên giỏ hàng** |
| SF-52 | Đăng nhập sai mật khẩu | Thông báo chung "Email/số điện thoại hoặc mật khẩu không đúng", không tiết lộ sai phần nào |
| SF-53 | Nút hiện/ẩn mật khẩu | Hoạt động |
| SF-54 | Mở `/dang-nhap?next=//evil.com` rồi đăng nhập | Không chuyển ra ngoài site, về `/tai-khoan` |
| SF-55 | Đã đăng nhập, mở `/dang-nhap` hoặc `/dang-ky` | Tự chuyển về `/tai-khoan` |
| SF-56 | Chưa đăng nhập, mở `/tai-khoan` | Chuyển sang `/dang-nhap?next=/tai-khoan` |
| SF-57 | Đăng ký tài khoản mới hợp lệ | Thành công, đăng nhập được. Có thanh đo độ mạnh mật khẩu |
| SF-58 | Đăng ký trùng email `minhanh@example.vn`, rồi trùng SĐT `0901234567` | Báo email đã dùng / SĐT đã dùng |
| SF-59 | Đăng ký với dữ liệu sai (email sai định dạng, SĐT không phải số Việt Nam, mật khẩu yếu, để trống) | Báo lỗi từng trường bằng tiếng Việt, không chỉ dựa vào màu |
| SF-60 | `/tai-khoan/cap-nhat`: sửa họ tên, SĐT, giới tính, ngày sinh | Lưu được, toast thành công. Email chỉ đọc. Sửa dở rồi rời trang thì có cảnh báo chưa lưu |
| SF-61 | `/tai-khoan/dia-chi`: thêm, sửa, xóa, đặt mặc định | Hoạt động đúng, luôn có một địa chỉ mặc định |
| SF-62 | Kiểm tra `localStorage` (khóa `shopsphere.mock-db`) | Không có mật khẩu dạng thô, chỉ có salt và hash |

### F. Thanh toán và đặt hàng (`/thanh-toan`)

Chuẩn bị: đăng nhập `minhanh@example.vn`, có sản phẩm trong giỏ.

| ID | Bước | Mong đợi |
|---|---|---|
| SF-70 | Mở `/thanh-toan` | Hiện địa chỉ đã lưu, danh sách sản phẩm, đơn giá, tổng tiền, chọn phương thức thanh toán (COD hoặc thanh toán trực tuyến mô phỏng) |
| SF-71 | Thêm/sửa/xóa/đặt mặc định địa chỉ ngay trong màn thanh toán | Hoạt động, dùng chung sổ địa chỉ với trang tài khoản |
| SF-72 | Kiểm tra có ô nào cho sửa giá hoặc tổng tiền không | **Không có**. Giá và tổng do hệ thống tính |
| SF-73 | Đặt hàng bằng COD | Chuyển sang `/don-hang/<mã>`, banner "Đặt hàng thành công" kèm "Bạn sẽ thanh toán khi nhận hàng". Giỏ được dọn |
| SF-74 | Đặt hàng bằng thanh toán trực tuyến mô phỏng | Chuyển sang `/don-hang/<mã>` (không vào thẳng cổng): hiện "Đang kiểm tra tồn kho", sau đó banner "Đơn hàng đang chờ thanh toán" kèm đồng hồ giữ hàng và nút "Thanh toán ngay". Bấm "Thanh toán ngay" mới mở cổng mô phỏng `/thanh-toan/cong-thanh-toan/<mã>`, tại đó chọn thành công / thất bại |
| SF-75 | Cổng thanh toán: chọn thất bại | Quay lại đơn với banner "Thanh toán không thành công", có đồng hồ đếm ngược giữ hàng, nút "Thanh toán lại" và "Hủy đơn hàng" |
| SF-76 | Cổng thanh toán: chọn thành công | Đơn chuyển sang đã xác nhận, banner "Thanh toán thành công — cảm ơn bạn" |
| SF-77 | Đặt hàng khi một sản phẩm hết tồn kho thực tế | Đơn bị từ chối, banner "Không thể đặt hàng do không đủ tồn kho", bảng yêu cầu/hiện có từng dòng. **Giỏ hàng không bị xóa** (lỗi đã được sửa) |
| SF-78 | Sửa tay `localStorage` (giỏ hàng) thêm trường `price` thấp | Giá và tổng khi đặt hàng **không đổi** |
| SF-79 | Đặt xong, vào lại trang đơn | Hiển thị đúng giá tại thời điểm đặt (bản chụp), không tính lại |

### G. Đơn hàng của khách

| ID | Bước | Mong đợi |
|---|---|---|
| SF-80 | `/don-hang` khi chưa đăng nhập | Chuyển sang `/dang-nhap?next=/don-hang` |
| SF-81 | `/don-hang` khi đã đăng nhập | 15 đơn mẫu (trải đủ mọi trạng thái đơn và thanh toán), mới nhất trước. Mỗi đơn: mã, ngày, ảnh sản phẩm đầu, "và N sản phẩm khác", tổng tiền, phương thức, **hai huy hiệu riêng** (trạng thái đơn và trạng thái thanh toán), nút "Xem chi tiết" |
| SF-82 | Xem các tab (Tất cả, Chờ thanh toán, Đã xác nhận, Đang xử lý, Đang giao hàng, Đã hoàn thành, Đã hủy) | Mỗi tab có số đếm. Tab chỉ lọc đúng một trạng thái. Đơn "Đang kiểm tra tồn kho", "Đã hết hạn", "Bị từ chối do hết hàng" chỉ có ở tab Tất cả, **không** gộp vào "Đã hủy" |
| SF-83 | Tìm theo mã đơn (một phần, sai hoa thường, có khoảng trắng) | Tìm được |
| SF-84 | Lọc theo trạng thái thanh toán, khoảng ngày (nhanh 7/30/90 ngày và tùy chọn) | Đúng kết quả. Từ ngày lớn hơn đến ngày thì báo lỗi |
| SF-85 | Lọc ra không có kết quả | Trạng thái "không khớp bộ lọc" kèm "Xóa bộ lọc" |
| SF-86 | Nút "Theo dõi đơn hàng" | Có ở các đơn chờ thanh toán, đã xác nhận, đang xử lý, đang giao, hoàn thành, đã hủy, hết hạn. **Không có** ở đơn "Đang kiểm tra tồn kho" và "Bị từ chối do hết hàng" |
| SF-87 | Màn hình có chữ kiểu mã thô (`PENDING_PAYMENT`, `CONFIRMED`…) không | **Không được có**, toàn bộ là tiếng Việt |
| SF-88 | `/don-hang/<mã>` của đơn đã xác nhận | Nhóm thông tin: chung, sản phẩm (SKU, biến thể, đơn giá lúc đặt), giao hàng, thanh toán (tạm tính, phí vận chuyển, tổng), nút Theo dõi / Hủy / Quay lại danh sách |
| SF-89 | Hủy đơn ở trạng thái cho phép (chờ thanh toán, đã xác nhận) | Có hộp thoại xác nhận, chọn lý do, sau đó đơn chuyển "Đã hủy", hiện thông tin hoàn tiền nếu đã thanh toán |
| SF-90 | Đơn đang xử lý / đang giao / hoàn thành | **Không có** nút Hủy |
| SF-91 | Mở `/don-hang/<mã người khác hoặc mã bịa>` | Trang not-found, không tiết lộ đơn có tồn tại hay không |
| SF-92 | `/don-hang/<mã>/theo-doi` của đơn đang xử lý / đang giao / hoàn thành | Có bước tiến trình giao hàng (4 giai đoạn: đã xác nhận, đang chuẩn bị, đang giao, giao thành công), phân biệt hoàn thành / đang diễn ra / chưa diễn ra bằng icon + chữ |
| SF-93 | Theo dõi đơn chờ thanh toán / đã xác nhận / hủy chưa từng xử lý | **Không vẽ** các bước giao hàng. Chỉ có banner trạng thái và danh sách "Lịch sử cập nhật" |
| SF-94 | Theo dõi đơn đang giao | Chỉ hiện hãng vận chuyển / mã vận đơn / ngày dự kiến **nếu nhân viên đã nhập**. Không có thì hiện "Chưa có thông tin vận chuyển…". Nút "Sao chép" mã vận đơn hoạt động |
| SF-95 | Theo dõi đơn COD đang giao | Trạng thái đơn và trạng thái thanh toán tách riêng. Thanh toán vẫn "Chờ thanh toán" |
| SF-96 | Đơn chờ thanh toán: chờ hết hạn giữ hàng | Đồng hồ về 0 thì trang tự chuyển sang "Đơn hàng đã hết hạn", nút thanh toán biến mất |
| SF-97 | Bảng mô phỏng (simulation panel) trên trang đơn, chỉ có ở chế độ dev | Tiến trạng thái đơn, nhập hãng / mã vận đơn khi sang "đang giao", tua nhanh thời gian giữ hàng |
| SF-98 | `/dev/trang-thai-don-hang` (dev) | Thư viện đủ 10 trạng thái đơn. Mỗi trạng thái có tiêu đề, icon, thẻ đơn và thẻ thanh toán riêng |
| SF-99 | Tìm trên toàn storefront nút/chữ về đánh giá, đổi trả, khiếu nại | **Không có** (ngoài phạm vi MVP) |

## 4. Test case — Admin (`/admin`)

### H. Đăng nhập, quyền, vỏ giao diện

| ID | Bước | Mong đợi |
|---|---|---|
| AD-01 | Chưa đăng nhập, mở `/admin` | Chuyển sang `/admin/dang-nhap?next=…` |
| AD-02 | Đăng nhập `admin@shopsphere.vn` / `quantri123` | Vào dashboard. Sidebar đủ 7 mục: Tổng quan, Sản phẩm, Danh mục, Tồn kho, Đơn hàng, Xử lý giao hàng, Nhân viên & phân quyền. Top bar có tên, huy hiệu vai trò, "Xem cửa hàng", "Đăng xuất" |
| AD-03 | Đăng nhập sai mật khẩu | Báo lỗi đăng nhập |
| AD-04 | Đăng nhập `thilan@shopsphere.vn` / `nhanvien123` | Bị từ chối: "Tài khoản đã bị vô hiệu hóa" |
| AD-05 | Đăng nhập `thuha@shopsphere.vn` / `nhanvien123` | Menu chỉ hiện mục được phép. Mở thẳng `/admin/nhan-vien` hoặc `/admin/danh-muc` (nếu thiếu quyền) → trang "Bạn không có quyền truy cập chức năng này" (không phải 404) |
| AD-06 | Đang đăng nhập khách ở tab thường, mở `/admin` | Vẫn phải yêu cầu đăng nhập nhân viên. Phiên khách không mở được admin, phiên nhân viên không mua hàng như khách |
| AD-07 | Đăng xuất | Về trang đăng nhập admin, truy cập lại `/admin` phải đăng nhập lại |

### I. Dashboard (Tổng quan)

| ID | Bước | Mong đợi |
|---|---|---|
| AD-10 | Mở `/admin` | Thẻ: Tổng số đơn hàng, Đơn hàng chờ xử lý (đã xác nhận), Đơn hàng đang giao, Tổng số sản phẩm (kèm "N đang ẩn"), Sản phẩm sắp hết hàng và hết hàng |
| AD-11 | Xem thống kê | Biểu đồ đơn theo trạng thái (nhãn tiếng Việt) và đơn theo ngày trong 14 ngày, có bảng thay thế. **Không có** doanh thu |
| AD-12 | Bấm các thẻ | Dẫn tới màn hình tương ứng (đơn chờ xử lý / đang giao → danh sách đơn đã lọc; hết hàng → tồn kho đã lọc). Số liệu khớp màn đích |

### J. Danh mục (`/admin/danh-muc`)

| ID | Bước | Mong đợi |
|---|---|---|
| AD-20 | Mở danh sách | Cây 2 cấp: tên, slug, số sản phẩm, hiện/ẩn, thứ tự |
| AD-21 | Thêm danh mục có tên trống, tên quá 60 ký tự | Báo lỗi |
| AD-22 | Thêm danh mục mới | Slug tự sinh (bỏ dấu), sửa được. Slug trùng cùng cấp → lỗi trùng slug |
| AD-23 | Thêm danh mục con | Thành công |
| AD-24 | Sắp xếp lên/xuống (cả bằng bàn phím) | Thứ tự đổi, menu storefront đổi theo |
| AD-25 | Ẩn một danh mục (ví dụ Laptop) | Biến mất khỏi mega-menu, lối tắt; `/danh-muc/laptop` báo not-found; sản phẩm của nó không còn được liệt kê. Có toast hoàn tác |
| AD-26 | Xóa danh mục còn sản phẩm hoặc danh mục con | Bị chặn, giải thích lý do, gợi ý ẩn |
| AD-27 | Xóa danh mục rỗng | Có hộp xác nhận, xóa được |
| AD-28 | Nút "Khôi phục dữ liệu mẫu" | Catalog trở về dữ liệu gốc |
| AD-29 | Đăng nhập Staff `thuha@` rồi mở màn danh mục | Chỉ xem (nếu có `products.view`), không có nút ghi |

### K. Sản phẩm (`/admin/san-pham`)

| ID | Bước | Mong đợi |
|---|---|---|
| AD-30 | Mở danh sách | Bảng: ảnh, tên, SKU ("N biến thể"), danh mục, giá, trạng thái kho, hiện/ẩn. Tìm theo tên hoặc SKU. Lọc danh mục / hiển thị / tình trạng kho. Sắp xếp. Trạng thái nằm trong URL |
| AD-31 | Thêm sản phẩm mới (`/admin/san-pham/moi`) | Form có: tên, slug, thương hiệu, danh mục, mô tả ngắn/dài, thông số, ảnh (URL hoặc ảnh mẫu, **không** upload), giá, giá khuyến mãi, SKU, biến thể |
| AD-32 | Nhập giá khuyến mãi ≥ giá gốc, giá âm, SKU trùng, slug trùng | Báo lỗi tiếng Việt từng trường. Giá hiển thị dạng `1.250.000₫` khi nhập |
| AD-33 | Tạo sản phẩm có biến thể (nhóm tùy chọn, sinh tổ hợp) | Mỗi biến thể có SKU, giá, tồn kho riêng |
| AD-34 | Tạo xong, vào storefront | Sản phẩm xuất hiện đúng danh mục, mở được trang chi tiết |
| AD-35 | Sửa sản phẩm (SKU chỉ đọc sau khi tạo) | Lưu được. Sửa dở rồi rời trang có cảnh báo chưa lưu |
| AD-36 | Đổi giá sản phẩm | Giá storefront đổi. **Đơn đã đặt trước đó giữ giá cũ** |
| AD-37 | Ẩn sản phẩm | Hộp xác nhận nêu số hàng đang giữ chỗ. Sau đó không còn trong danh sách / tìm kiếm của storefront, URL chi tiết báo not-found, dòng trong giỏ báo "không còn được bán", **đơn cũ không đổi** |
| AD-38 | Hiện lại sản phẩm đã ẩn | Trở lại storefront |
| AD-39 | Đăng nhập Staff, mở màn sản phẩm | Xem được, không có nút thêm/sửa/ẩn (nếu thiếu `products.manage`) |

### L. Tồn kho (`/admin/ton-kho`)

| ID | Bước | Mong đợi |
|---|---|---|
| AD-40 | Mở danh sách | Theo SKU: Tồn thực tế, Đang giữ chỗ, Có thể bán (= tồn thực tế − giữ chỗ), huy hiệu Còn hàng / Sắp hết hàng / Hết hàng. Dải tóm tắt "N SKU sắp hết hàng", "M hết hàng" khớp dashboard |
| AD-41 | Tìm theo SKU / tên, lọc theo tình trạng và danh mục | Đúng kết quả, URL giữ trạng thái |
| AD-42 | Điều chỉnh tồn kho ở chế độ "Đặt số lượng thực tế" | Cập nhật tồn thực tế. Bắt buộc chọn lý do |
| AD-43 | Điều chỉnh ở chế độ "Nhập thêm / Xuất bớt" | Cộng/trừ đúng |
| AD-44 | Giảm tồn xuống dưới số đang giữ chỗ | Báo "Không thể giảm dưới số lượng đang giữ chỗ (N)" |
| AD-45 | Nhập số âm, số lẻ, để trống lý do | Báo lỗi |
| AD-46 | Mở lịch sử biến động của một SKU | Danh sách mới nhất trước: điều chỉnh, "Khởi tạo", và biến động hệ thống khi đơn bàn giao (kèm mã đơn). Chỉ đọc |
| AD-47 | Tab "Hàng đang giữ chỗ" | Mỗi dòng: mã đơn (link sang đơn admin), số lượng, loại (thanh toán mô phỏng có đếm ngược / COD), từ khi nào, tên khách. Tổng giữ chỗ của SKU bằng tổng các dòng |
| AD-48 | Đặt một đơn thanh toán mô phỏng ở storefront, quay lại màn tồn kho | Có thêm giữ chỗ. Khi hết hạn thì giữ chỗ tự biến mất và "Có thể bán" tăng lại |

### M. Đơn hàng (`/admin/don-hang`)

| ID | Bước | Mong đợi |
|---|---|---|
| AD-50 | Mở danh sách | Mới nhất trước: mã, ngày, khách (tên + SĐT), tóm tắt sản phẩm, tổng, phương thức, **huy hiệu trạng thái đơn và trạng thái thanh toán tách riêng** |
| AD-51 | Tìm theo mã, tên khách, SĐT | Đúng kết quả |
| AD-52 | Lọc theo trạng thái đơn, trạng thái thanh toán, phương thức, khoảng ngày; "Xem thêm" | Đúng kết quả, URL giữ trạng thái. Có cả đơn đang kiểm tra tồn kho, hết hạn, bị từ chối (có nhãn) |
| AD-53 | Mở chi tiết đơn | Có thông tin chung, khách và địa chỉ (bản chụp), dòng sản phẩm, thanh toán (các lần thanh toán, hoàn tiền), lịch sử trạng thái kèm người thực hiện (Hệ thống / Khách hàng / tên nhân viên) |
| AD-54 | Đơn đã xác nhận: bấm "Bắt đầu xử lý" | Đơn sang "Đang xử lý", lịch sử ghi tên nhân viên. Có link "Đi tới xử lý giao hàng" |
| AD-55 | Hủy đơn ở trạng thái chờ thanh toán / đã xác nhận / đang xử lý | Bắt buộc lý do. Hàng giữ chỗ được nhả. Đơn đã thanh toán thì ghi hoàn tiền đầy đủ và thanh toán thành "Đã hoàn tiền" |
| AD-56 | Đơn đang giao / hoàn thành | **Không có** nút Hủy |
| AD-57 | Mở cùng một đơn ở 2 tab, xử lý ở tab này rồi bấm ở tab kia | Tab kia báo trạng thái đã thay đổi và tự làm mới |
| AD-58 | Đăng nhập Staff `thuha@` (có `orders.manage`) | Thấy và dùng được các nút thao tác đơn |

### N. Xử lý giao hàng (`/admin/xu-ly-giao-hang`)

| ID | Bước | Mong đợi |
|---|---|---|
| AD-60 | Mở bảng công việc | 4 tab có số đếm: Cần chuẩn bị, Đang chuẩn bị, Đang giao, Hoàn thành gần đây (7 ngày). Cũ nhất trước, có thời gian chờ, khách, thành phố, phương thức và trạng thái thanh toán tách riêng |
| AD-61 | Tìm đơn thanh toán mô phỏng còn "chờ thanh toán" | **Không có** trong hàng chờ (chưa xác nhận) |
| AD-62 | Đơn Cần chuẩn bị → "Bắt đầu chuẩn bị" | Sang Đang chuẩn bị |
| AD-63 | Đơn Đang chuẩn bị → "Xác nhận bàn giao" | Mở form vận chuyển mô phỏng (có nhãn "Thông tin vận chuyển mô phỏng — không kết nối đơn vị vận chuyển thật"): hãng (danh sách giả + "Khác"), mã vận đơn (**bắt buộc**), ngày dự kiến (không được ở quá khứ), ghi chú |
| AD-64 | Gửi form thiếu mã vận đơn / ngày quá khứ | Báo lỗi |
| AD-65 | Gửi form hợp lệ | Đơn sang Đang giao. **Tồn thực tế giảm** đúng số lượng và có biến động "SHIPPED" kèm mã đơn trong màn tồn kho. Giữ chỗ được chuyển thành xuất kho |
| AD-66 | Đơn đang giao → "Sửa thông tin vận chuyển" | Sửa được, thay đổi ghi vào lịch sử |
| AD-67 | Đơn COD → "Giao hàng thành công" | Bắt buộc tick "Đã thu tiền COD", sau đó thanh toán thành "Thanh toán thành công" |
| AD-68 | Đơn thanh toán mô phỏng → "Giao hàng thành công" | Hoàn thành, không hỏi thu tiền |
| AD-69 | Vào storefront bằng khách chủ đơn, xem theo dõi đơn | Thấy đúng hãng, mã vận đơn, ngày mà nhân viên đã nhập. Không có tên nhân viên, chỉ có "Cửa hàng" |

### O. Nhân viên và phân quyền (`/admin/nhan-vien`)

| ID | Bước | Mong đợi |
|---|---|---|
| AD-70 | Đăng nhập Admin, mở danh sách | Tên, email, SĐT, huy hiệu vai trò, trạng thái (Đang hoạt động / Đã vô hiệu hóa), lần đăng nhập gần nhất. Tìm theo tên/email, lọc vai trò/trạng thái |
| AD-71 | Mở một tài khoản | Xem thông tin, sửa tên và SĐT. Email chỉ đọc |
| AD-72 | Chọn vai trò Admin | Bật mọi quyền và khóa không cho sửa lẻ |
| AD-73 | Chọn lại Staff | Về quyền mặc định của Staff |
| AD-74 | Tùy chỉnh quyền một Staff (ví dụ bật `categories.manage`), rồi đăng nhập lại bằng Staff đó | Menu và quyền thay đổi đúng. Bật quyền "manage" thì tự bật "view" tương ứng |
| AD-75 | Đang đăng nhập Staff A ở một tab, Admin đổi quyền Staff A ở tab khác, Staff A chuyển trang | Quyền mới có hiệu lực ngay, không cần chờ hết phiên |
| AD-76 | Vô hiệu hóa một Staff đang đăng nhập | Phiên của người đó bị vô hiệu ở lần chuyển trang kế tiếp. Họ không đăng nhập lại được |
| AD-77 | Tự vô hiệu hóa chính mình, tự đổi vai trò mình, tự bỏ `staff.manage` | Bị chặn (`CANNOT_MODIFY_SELF`) |
| AD-78 | Vô hiệu hóa hoặc hạ vai trò Admin cuối cùng | Bị chặn (`LAST_ADMIN`), luôn còn ít nhất một Admin đang hoạt động |
| AD-79 | Đăng nhập Staff, mở `/admin/nhan-vien` | Trang không có quyền (nếu thiếu `staff.view`) |

## 5. Kiểm tra chéo (rất nên làm)

| ID | Luồng | Mong đợi |
|---|---|---|
| X-01 | Khách đặt đơn COD → Admin thấy đơn đã xác nhận → "Bắt đầu xử lý" → "Bắt đầu chuẩn bị" → "Xác nhận bàn giao" (nhập mã vận đơn) → "Giao hàng thành công" (tick thu tiền) → khách xem theo dõi đơn | Mỗi bước, trạng thái đơn và trạng thái thanh toán ở storefront khớp với admin. Tồn kho giảm đúng 1 lần ở bước bàn giao |
| X-02 | Khách đặt đơn thanh toán mô phỏng, để thất bại, rồi hết hạn | Admin thấy đơn hết hạn, giữ chỗ biến mất ở tồn kho |
| X-03 | Admin ẩn một sản phẩm đang nằm trong giỏ của khách | Giỏ báo không còn bán, nút thanh toán bị chặn tới khi xóa dòng đó |
| X-04 | Admin đổi giá một sản phẩm, khách đang có nó trong giỏ | Giỏ hiện giá mới. Đơn đặt trước đó giữ giá cũ |
| X-05 | Hủy đơn đã thanh toán (admin) | Khách thấy "Đã hủy", "Cửa hàng đã hủy đơn hàng" và thông tin hoàn tiền |

## 6. Cách ghi nhận kết quả

Với mỗi lỗi, ghi: ID test case, các bước đã làm, kết quả thực tế, kết quả mong đợi, kích thước màn hình / trình duyệt, ảnh chụp, lỗi Console (nếu có). Gửi lại cho người phụ trách để tạo bug và giao sửa.

## 7. Chưa có / ngoài phạm vi (đừng báo là lỗi)

- Không có backend thật, dữ liệu chỉ nằm trong trình duyệt.
- Khách: chưa có quên mật khẩu, đổi mật khẩu, OTP, đăng nhập mạng xã hội, đổi email, voucher, đánh giá, đổi trả, khiếu nại.
- Admin: chưa tạo / xóa tài khoản nhân viên, chưa đặt lại mật khẩu, chưa tải ảnh lên (chỉ URL hoặc ảnh mẫu), chưa có hoàn tiền một phần, chưa có giao hàng thất bại hoặc hủy sau khi bàn giao.
- Khi dùng dữ liệu admin đã chỉnh, URL sản phẩm / danh mục mới tạo trả mã 200 rồi mới hiện not-found ở phía client (đánh đổi đã chấp nhận ở giai đoạn mock).

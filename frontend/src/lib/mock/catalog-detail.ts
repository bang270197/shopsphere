import type { SpecRow } from "../models/catalog";

/** Warranty line shared by every product in a category (categories without a manufacturer warranty have none). */
export const CATEGORY_WARRANTY: Record<string, string> = {
  "dien-thoai-may-tinh-bang": "12 tháng chính hãng",
  laptop: "24 tháng chính hãng",
  "dien-tu-am-thanh": "12 tháng chính hãng",
  "gia-dung": "12 tháng tại nhà",
};

const s = (label: string, value: string): SpecRow => ({ label, value });

/** Product-specific spec rows, by position within each category (same order as the catalog rows). */
export const PRODUCT_SPECS: Record<string, SpecRow[][]> = {
  "dien-thoai-may-tinh-bang": [
    [s("Màn hình", "AMOLED 6,7 inch, 120Hz"), s("Bộ nhớ", "8GB RAM / 256GB"), s("Camera sau", "50MP"), s("Pin", "5.000mAh, sạc 67W")],
    [s("Màn hình", "IPS 6,5 inch"), s("Bộ nhớ", "4GB RAM / 128GB"), s("Pin", "5.000mAh"), s("SIM", "2 nano SIM")],
    [s("Màn hình", "11 inch 2K"), s("Bộ nhớ", "6GB RAM / 128GB"), s("Kết nối", "Wi-Fi 6"), s("Loa", "4 loa stereo")],
    [s("Công suất", "65W"), s("Cổng", "2 x USB-C"), s("Công nghệ", "GaN"), s("Kích thước", "5 x 5 x 3 cm")],
    [s("Chất liệu", "TPU và PC trong suốt"), s("Tương thích", "Novaphone X5"), s("Chống sốc", "Viền 4 góc")],
  ],
  laptop: [
    [s("CPU", "Core i5"), s("RAM", "16GB"), s("Ổ cứng", "SSD 512GB"), s("Màn hình", "OLED 14 inch"), s("Trọng lượng", "1,2 kg")],
    [s("CPU", "Core i7"), s("Card đồ họa", "RTX 4050"), s("RAM", "16GB"), s("Màn hình", "15,6 inch 144Hz")],
    [s("CPU", "Ryzen 5"), s("RAM", "8GB"), s("Ổ cứng", "SSD 256GB"), s("Màn hình", "15,6 inch Full HD")],
    [s("Kết nối", "Bluetooth và USB 2,4GHz"), s("Pin", "AA, dùng đến 12 tháng"), s("DPI", "1.600")],
    [s("Kích thước laptop", "Đến 15,6 inch"), s("Chất liệu", "Vải chống thấm"), s("Dung tích", "22 lít")],
  ],
  "dien-tu-am-thanh": [
    [s("Kết nối", "Bluetooth 5.3"), s("Chống ồn", "ANC chủ động"), s("Thời lượng pin", "40 giờ"), s("Cổng sạc", "USB-C")],
    [s("Công suất", "10W"), s("Chống nước", "IPX7"), s("Thời lượng pin", "14 giờ"), s("Kết nối", "Bluetooth 5.0")],
    [s("Màn hình", "AMOLED 1,4 inch"), s("Chống nước", "5 ATM"), s("Pin", "Đến 10 ngày"), s("Tương thích", "Android và iOS")],
    [s("Độ phân giải", "2K"), s("Kết nối", "Wi-Fi 2,4GHz"), s("Xoay", "360 độ"), s("Lưu trữ", "Thẻ nhớ đến 256GB")],
    [s("Kiểu đeo", "Chụp tai"), s("Dây", "Tháo rời 1,5 m"), s("Jack cắm", "3,5mm")],
  ],
  "gia-dung": [
    [s("Dung tích", "6 lít"), s("Công suất", "1.700W"), s("Chương trình", "8 chế độ"), s("Lòng nồi", "Chống dính")],
    [s("Lực hút", "4.000Pa"), s("Pin", "5.200mAh"), s("Điều khiển", "Ứng dụng điện thoại"), s("Dung tích bụi", "450ml")],
    [s("Dung tích", "1,8 lít"), s("Công suất", "750W"), s("Giữ ấm", "24 giờ"), s("Lòng nồi", "5 lớp")],
    [s("Kích thước cánh", "16 inch"), s("Công suất", "45W"), s("Tốc độ gió", "3 mức"), s("Chiều cao", "Điều chỉnh 90 đến 120 cm")],
    [s("Số món", "5 (3 nồi, 2 chảo)"), s("Chất liệu", "Inox 304, đáy 3 lớp"), s("Bếp dùng được", "Từ, gas, hồng ngoại")],
  ],
  "thoi-trang": [
    [s("Chất liệu", "Cotton 100%"), s("Kiểu dáng", "Cổ tròn, regular"), s("Xuất xứ", "Việt Nam")],
    [s("Chất liệu", "Voan hoa nhí"), s("Kiểu dáng", "Midi xòe"), s("Có lót", "Có")],
    [s("Chất liệu", "Da tổng hợp, đế cao su"), s("Chiều cao đế", "3 cm"), s("Kiểu dáng", "Sneaker thấp cổ")],
    [s("Chất liệu", "Da PU"), s("Kích thước", "22 x 15 x 6 cm"), s("Số ngăn", "2 ngăn, 1 túi phụ")],
    [s("Chất liệu", "Jeans cotton co giãn nhẹ"), s("Kiểu dáng", "Ống suông"), s("Xuất xứ", "Việt Nam")],
  ],
  "me-be": [
    [s("Khối lượng", "900g"), s("Độ tuổi", "1 đến 3 tuổi"), s("Thành phần nổi bật", "DHA, canxi")],
    [s("Số miếng", "54"), s("Dạng", "Quần"), s("Cân nặng phù hợp", "9 đến 14 kg")],
    [s("Dung tích", "240ml"), s("Chất liệu", "Nhựa PPSU"), s("Núm ti", "Silicon mềm")],
    [s("Số chi tiết", "100"), s("Chất liệu", "Gỗ tự nhiên sơn an toàn"), s("Độ tuổi", "Từ 3 tuổi")],
    [s("Trọng lượng xe", "5,5 kg"), s("Tải trọng", "Đến 15 kg"), s("Gấp", "Một tay")],
  ],
  "suc-khoe-lam-dep": [
    [s("Dung tích", "50ml"), s("Chỉ số chống nắng", "SPF50+ PA++++"), s("Loại da", "Mọi loại da")],
    [s("Dung tích", "30ml"), s("Hoạt chất", "Vitamin C 15%"), s("Loại da", "Da nhạy cảm")],
    [s("Kiểu đo", "Bắp tay"), s("Bộ nhớ", "2 x 60 lần đo"), s("Nguồn", "4 pin AAA")],
    [s("Số viên", "60 viên"), s("Cách dùng", "1 viên mỗi ngày"), s("Hạn dùng", "24 tháng")],
    [s("Khối lượng", "3g"), s("Kết cấu", "Kem lì"), s("Độ bền màu", "Đến 8 giờ")],
  ],
  "sach-van-phong-pham": [
    [s("Số trang", "320"), s("Khổ sách", "13 x 20,5 cm"), s("Bìa", "Mềm")],
    [s("Khổ giấy", "A5"), s("Số trang", "200"), s("Định lượng giấy", "100gsm")],
    [s("Số lượng", "12 bút"), s("Ngòi", "0,5mm"), s("Màu mực", "Đen")],
    [s("Số trang", "228"), s("Khổ sách", "13 x 20,5 cm"), s("Bìa", "Mềm")],
    [s("Công suất", "9W"), s("Mức sáng", "3 mức"), s("Sạc không dây", "10W")],
  ],
};

/** [options, price delta over the base price, stock, imageIndex?] */
export type VariantDef = [options: Record<string, string>, delta: number, stock: number, imageIndex?: number];

const color = (c: string) => ({ "Màu sắc": c });
const size = (v: string) => ({ "Kích cỡ": v });

/**
 * Variants for some products only, keyed by product id. The first entry must have delta 0:
 * the product's own price is the cheapest variant's price.
 */
export const VARIANT_DEFS: Record<string, VariantDef[]> = {
  p001: [
    [{ "Màu sắc": "Xanh đen", "Dung lượng": "256GB" }, 0, 40, 0],
    [{ "Màu sắc": "Xanh đen", "Dung lượng": "512GB" }, 1500000, 25, 0],
    [{ "Màu sắc": "Bạc", "Dung lượng": "256GB" }, 0, 35, 1],
    [{ "Màu sắc": "Bạc", "Dung lượng": "512GB" }, 1500000, 20, 1],
  ],
  p002: [[color("Đen"), 0, 150, 0], [color("Xanh lá"), 0, 120, 1], [color("Tím"), 0, 70, 2]],
  p003: [[{ "Dung lượng": "128GB" }, 0, 55], [{ "Dung lượng": "256GB" }, 1200000, 30]],
  p005: [[color("Trong suốt"), 0, 0, 0], [color("Đen khói"), 0, 0, 1]],
  p006: [[{ "Cấu hình": "16GB / 512GB" }, 0, 25], [{ "Cấu hình": "16GB / 1TB" }, 2000000, 15]],
  p011: [[color("Đen"), 0, 140, 0], [color("Trắng"), 0, 90, 1], [color("Xanh navy"), 0, 30, 2]],
  p012: [[color("Đen"), 0, 3, 0], [color("Xanh rêu"), 0, 0, 1]],
  p021: [
    [{ "Màu sắc": "Trắng", "Kích cỡ": "S" }, 0, 400, 0],
    [{ "Màu sắc": "Trắng", "Kích cỡ": "M" }, 0, 600, 0],
    [{ "Màu sắc": "Trắng", "Kích cỡ": "L" }, 0, 500, 0],
    [{ "Màu sắc": "Đen", "Kích cỡ": "S" }, 0, 300, 1],
    [{ "Màu sắc": "Đen", "Kích cỡ": "M" }, 0, 450, 1],
    [{ "Màu sắc": "Đen", "Kích cỡ": "L" }, 0, 450, 1],
    [{ "Màu sắc": "Đen", "Kích cỡ": "XL" }, 0, 300, 1],
  ],
  p022: [[size("S"), 0, 1, 0], [size("M"), 0, 2, 0], [size("L"), 0, 1, 0], [size("XL"), 0, 0, 0]],
  p023: [[size("36"), 0, 80], [size("37"), 0, 120], [size("38"), 0, 150], [size("39"), 0, 100], [size("40"), 0, 70]],
  p025: [[size("29"), 0, 150], [size("30"), 0, 200], [size("31"), 0, 220], [size("32"), 0, 190]],
  p027: [[size("M"), 0, 600], [size("L"), 0, 700], [size("XL"), 20000, 500]],
  p035: [[color("Đỏ gạch"), 0, 700, 0], [color("Hồng đất"), 0, 650, 1], [color("Cam cháy"), 0, 550, 2]],
};

import type { Category, Product } from "../models/catalog";
import { slugify } from "../slug";
import { CATEGORY_WARRANTY, PRODUCT_SPECS, VARIANT_DEFS } from "./catalog-detail";
import type { ProductVariant } from "../models/catalog";

export const CATEGORIES: Category[] = [
  {
    slug: "dien-thoai-may-tinh-bang",
    name: "Điện thoại & máy tính bảng",
    tone: "sky",
    icon: "phone",
    children: [
      { slug: "dien-thoai", name: "Điện thoại thông minh" },
      { slug: "may-tinh-bang", name: "Máy tính bảng" },
      { slug: "sac-cap", name: "Sạc & cáp" },
      { slug: "op-lung-bao-da", name: "Ốp lưng & bao da" },
    ],
  },
  {
    slug: "laptop",
    name: "Laptop",
    tone: "indigo",
    icon: "laptop",
    children: [
      { slug: "laptop-van-phong", name: "Laptop văn phòng" },
      { slug: "laptop-gaming", name: "Laptop gaming" },
      { slug: "phu-kien-laptop", name: "Phụ kiện laptop" },
    ],
  },
  {
    slug: "dien-tu-am-thanh",
    name: "Điện tử & âm thanh",
    tone: "teal",
    icon: "audio",
    children: [
      { slug: "tai-nghe", name: "Tai nghe" },
      { slug: "loa", name: "Loa bluetooth" },
      { slug: "dong-ho-thong-minh", name: "Đồng hồ thông minh" },
      { slug: "camera-an-ninh", name: "Camera an ninh" },
    ],
  },
  {
    slug: "gia-dung",
    name: "Gia dụng",
    tone: "amber",
    icon: "home",
    children: [
      { slug: "do-bep", name: "Đồ dùng nhà bếp" },
      { slug: "may-hut-bui", name: "Máy hút bụi" },
      { slug: "quat-dieu-hoa", name: "Quạt & làm mát" },
    ],
  },
  {
    slug: "thoi-trang",
    name: "Thời trang",
    tone: "rose",
    icon: "fashion",
    children: [
      { slug: "thoi-trang-nam", name: "Thời trang nam" },
      { slug: "thoi-trang-nu", name: "Thời trang nữ" },
      { slug: "giay-dep", name: "Giày dép" },
      { slug: "tui-xach", name: "Túi xách & balo" },
    ],
  },
  {
    slug: "me-be",
    name: "Mẹ & bé",
    tone: "peach",
    icon: "baby",
    children: [
      { slug: "sua-bot", name: "Sữa & bột ăn dặm" },
      { slug: "ta-bim", name: "Tã & bỉm" },
      { slug: "do-choi", name: "Đồ chơi trẻ em" },
    ],
  },
  {
    slug: "suc-khoe-lam-dep",
    name: "Sức khỏe & làm đẹp",
    tone: "green",
    icon: "health",
    children: [
      { slug: "cham-soc-da", name: "Chăm sóc da" },
      { slug: "my-pham", name: "Trang điểm" },
      { slug: "thiet-bi-y-te", name: "Thiết bị y tế" },
      { slug: "thuc-pham-chuc-nang", name: "Thực phẩm chức năng" },
    ],
  },
  {
    slug: "sach-van-phong-pham",
    name: "Sách & văn phòng phẩm",
    tone: "slate",
    icon: "book",
    children: [
      { slug: "sach-van-hoc", name: "Sách văn học" },
      { slug: "sach-ky-nang", name: "Sách kỹ năng" },
      { slug: "van-phong-pham", name: "Văn phòng phẩm" },
    ],
  },
];

/**
 * Compact source rows. Brands are fictional on purpose (no trademarks in sample data).
 * name, brand, price, salePrice (0 = none), sold, stock, flash quota (0 = none),
 * flash sold, description.
 */
type Row = [
  name: string,
  brand: string,
  price: number,
  salePrice: number,
  sold: number,
  stock: number,
  flashQuota: number,
  flashSold: number,
  description: string,
];

const ROWS: Record<string, Row[]> = {
  "dien-thoai-may-tinh-bang": [
    ["Điện thoại Novaphone X5 8GB/256GB", "Novaphone", 8990000, 7490000, 15400, 120, 60, 47, "Màn hình AMOLED 6,7 inch 120Hz, camera 50MP, pin 5.000mAh sạc nhanh 67W."],
    ["Điện thoại Lumio A12 4GB/128GB", "Lumio", 3290000, 2790000, 9800, 340, 0, 0, "Pin 5.000mAh dùng trọn ngày, màn hình 6,5 inch, hai SIM."],
    ["Máy tính bảng Tabby Pro 11 inch Wi-Fi 128GB", "Tabby", 7490000, 0, 3200, 85, 0, 0, "Màn hình 11 inch 2K, bốn loa, phù hợp học online và giải trí."],
    ["Sạc nhanh Voltix 65W GaN 2 cổng", "Voltix", 590000, 449000, 21300, 900, 120, 96, "Sạc nhỏ gọn cho điện thoại và laptop, bảo vệ quá nhiệt."],
    ["Ốp lưng chống sốc trong suốt Novaphone X5", "Shieldy", 129000, 0, 6100, 1500, 0, 0, "Viền chống sốc bốn góc, không ố vàng, ôm khít nút bấm."],
  ],
  laptop: [
    ["Laptop Zenbook S14 Core i5 16GB/512GB", "Zenora", 18990000, 16490000, 2100, 40, 20, 14, "Mỏng nhẹ 1,2 kg, màn hình OLED 14 inch, pin dùng cả ngày làm việc."],
    ["Laptop gaming Vortex G15 RTX 4050", "Vortex", 24990000, 22990000, 980, 25, 0, 0, "Màn hình 144Hz, tản nhiệt kép, bàn phím LED RGB."],
    ["Laptop văn phòng Eliteo 15 Ryzen 5 8GB/256GB", "Eliteo", 11490000, 0, 3600, 70, 0, 0, "Bền bỉ, bàn phím full-size, phù hợp học tập và văn phòng."],
    ["Chuột không dây Glide M3 yên tĩnh", "Glide", 249000, 189000, 32000, 2200, 150, 131, "Bấm êm, pin 12 tháng, kết nối Bluetooth và USB."],
    ["Balo laptop chống nước Urbanpack 15,6 inch", "Urbanpack", 459000, 359000, 8900, 600, 0, 0, "Ngăn đệm chống sốc, cổng sạc USB ngoài, vải chống thấm."],
  ],
  "dien-tu-am-thanh": [
    ["Tai nghe Bluetooth chống ồn Sonique ANC 5", "Sonique", 1890000, 1390000, 12600, 260, 80, 68, "Chống ồn chủ động, 40 giờ nghe nhạc, đàm thoại rõ ràng."],
    ["Loa Bluetooth Boomy Mini chống nước IPX7", "Boomy", 790000, 590000, 11200, 410, 0, 0, "Âm bass dày, nổi trên mặt nước, pin 14 giờ."],
    ["Đồng hồ thông minh Fitra Watch 3", "Fitra", 1590000, 1290000, 7400, 180, 0, 0, "Theo dõi nhịp tim, giấc ngủ, hơn 100 chế độ thể thao."],
    ["Camera an ninh Wi-Fi Guardeye 2K xoay 360°", "Guardeye", 690000, 0, 26500, 520, 0, 0, "Đàm thoại hai chiều, báo động chuyển động, lưu thẻ nhớ hoặc đám mây."],
    ["Tai nghe chụp tai Studio Beat có dây", "Sonique", 520000, 0, 1500, 130, 0, 0, "Âm thanh cân bằng, đệm tai êm, dây tháo rời."],
  ],
  "gia-dung": [
    ["Nồi chiên không dầu Airfry 6L", "Cookwell", 1990000, 1490000, 38700, 300, 90, 77, "Dung tích 6 lít, 8 chương trình nấu, lòng nồi chống dính dễ rửa."],
    ["Robot hút bụi lau nhà Cleanbot S7", "Cleanbot", 6990000, 5490000, 4300, 55, 0, 0, "Lực hút 4.000Pa, tự tránh vật cản, điều khiển bằng điện thoại."],
    ["Nồi cơm điện tử Gạo Ngon 1,8L", "Cookwell", 1290000, 0, 19800, 410, 0, 0, "Nấu cơm dẻo thơm, giữ ấm 24 giờ, lòng nồi dày 5 lớp."],
    ["Quạt đứng tiết kiệm điện Breezy 16 inch", "Breezy", 690000, 549000, 9100, 380, 0, 0, "Ba tốc độ gió, chạy êm, tiêu thụ chỉ 45W."],
    ["Bộ nồi inox 3 đáy Chefline 5 món", "Chefline", 1590000, 1190000, 10400, 210, 0, 0, "Dùng được trên mọi loại bếp, nắp kính chịu nhiệt."],
  ],
  "thoi-trang": [
    ["Áo thun nam cotton cổ tròn Basico", "Basico", 199000, 149000, 52000, 3000, 200, 164, "Cotton 100% thoáng mát, co giãn, bền màu sau nhiều lần giặt."],
    ["Váy midi hoa nhí Lavie", "Lavie", 459000, 339000, 9700, 450, 0, 0, "Chất voan mềm, dáng xòe nhẹ, phù hợp đi làm và dạo phố."],
    ["Giày sneaker nữ đế êm Walkly", "Walkly", 690000, 0, 14100, 520, 0, 0, "Đế cao su êm chân, dễ phối đồ, nhiều màu."],
    ["Túi đeo chéo da PU Minimal", "Minimal", 389000, 289000, 6200, 340, 0, 0, "Thiết kế gọn nhẹ, hai ngăn, khóa kéo chắc chắn."],
    ["Quần jeans nam ống suông Denimo", "Denimo", 499000, 399000, 17600, 760, 0, 0, "Vải jeans dày vừa, form suông thoải mái, không phai màu."],
  ],
  "me-be": [
    ["Sữa bột công thức Growmore số 3 900g", "Growmore", 549000, 489000, 28900, 800, 0, 0, "Bổ sung DHA và canxi cho bé từ 1 đến 3 tuổi."],
    ["Bỉm quần Softybaby size L 54 miếng", "Softybaby", 359000, 299000, 61000, 1800, 300, 262, "Thấm hút nhanh, bề mặt mềm mại, thoáng khí cả đêm."],
    ["Bình sữa cổ rộng chống sặc Babysip 240ml", "Babysip", 189000, 0, 8800, 900, 0, 0, "Nhựa PPSU an toàn, núm ti silicon mềm, dễ vệ sinh."],
    ["Bộ xếp hình gỗ thông minh Bloxy 100 chi tiết", "Bloxy", 259000, 199000, 5400, 420, 0, 0, "Gỗ tự nhiên sơn an toàn, phát triển tư duy và sự khéo tay."],
    ["Xe đẩy gấp gọn Roller Lite cho bé", "Roller", 1990000, 1690000, 1900, 60, 0, 0, "Gấp một tay, nặng 5,5 kg, mui che nắng rộng."],
  ],
  "suc-khoe-lam-dep": [
    ["Kem chống nắng Suncare SPF50+ PA++++ 50ml", "Suncare", 289000, 219000, 74000, 2500, 250, 231, "Kết cấu nhẹ, không bết dính, không để lại vệt trắng."],
    ["Serum vitamin C Glowlab 30ml", "Glowlab", 359000, 279000, 21500, 900, 0, 0, "Làm sáng da, mờ thâm, phù hợp da nhạy cảm."],
    ["Máy đo huyết áp bắp tay Heartly H2", "Heartly", 790000, 0, 6900, 230, 0, 0, "Màn hình lớn dễ đọc, lưu 2 x 60 lần đo, báo nhịp tim bất thường."],
    ["Viên uống bổ sung vitamin tổng hợp Vitaplus (60 viên)", "Vitaplus", 329000, 259000, 11800, 700, 0, 0, "Bổ sung vitamin và khoáng chất cho người ít thời gian ăn uống đủ chất."],
    ["Son kem lì Velvet Kiss 3g", "Velvet", 199000, 159000, 40300, 1900, 0, 0, "Lên màu chuẩn, mềm môi, giữ màu đến 8 giờ."],
  ],
  "sach-van-phong-pham": [
    ["Sách Đắc nhân tâm (bìa mềm, bản mới)", "NXB Tổng hợp", 108000, 79000, 98000, 4000, 400, 352, "Cuốn sách kinh điển về nghệ thuật giao tiếp và ứng xử."],
    ["Sổ tay lò xo A5 giấy kem 200 trang", "Notebook Co.", 69000, 0, 18200, 3200, 0, 0, "Giấy kem dày 100gsm, viết mực không lem, gáy lò xo xoay 360°."],
    ["Bộ 12 bút gel mực đen 0,5mm", "Penline", 59000, 45000, 36100, 5000, 0, 0, "Ngòi 0,5mm, mực ra đều, khô nhanh."],
    ["Sách Nhà giả kim (bản dịch trọn vẹn)", "NXB Văn học", 99000, 72000, 67400, 2600, 0, 0, "Hành trình theo đuổi ước mơ qua trang văn nhẹ nhàng, sâu sắc."],
    ["Đèn bàn LED chống cận Brightly có sạc không dây", "Brightly", 459000, 369000, 6300, 280, 0, 0, "Ba mức sáng, bảo vệ mắt, đế sạc không dây 10W."],
  ],
};

/** Subcategory of each row, by position within its category. */
const SUBCATEGORIES: Record<string, string[]> = {
  "dien-thoai-may-tinh-bang": ["dien-thoai", "dien-thoai", "may-tinh-bang", "sac-cap", "op-lung-bao-da"],
  laptop: ["laptop-van-phong", "laptop-gaming", "laptop-van-phong", "phu-kien-laptop", "phu-kien-laptop"],
  "dien-tu-am-thanh": ["tai-nghe", "loa", "dong-ho-thong-minh", "camera-an-ninh", "tai-nghe"],
  "gia-dung": ["do-bep", "may-hut-bui", "do-bep", "quat-dieu-hoa", "do-bep"],
  "thoi-trang": ["thoi-trang-nam", "thoi-trang-nu", "giay-dep", "tui-xach", "thoi-trang-nam"],
  "me-be": ["sua-bot", "ta-bim", "sua-bot", "do-choi", "do-choi"],
  "suc-khoe-lam-dep": ["cham-soc-da", "cham-soc-da", "thiet-bi-y-te", "thuc-pham-chuc-nang", "my-pham"],
  "sach-van-phong-pham": ["sach-ky-nang", "van-phong-pham", "van-phong-pham", "sach-van-hoc", "van-phong-pham"],
};

/** Stock overrides by product id: 0 is out of stock, 1 to 4 is low stock. Everything else is well stocked. */
const STOCK_OVERRIDES: Record<string, number> = {
  p005: 0, p007: 0, p010: 4, p012: 3, p017: 0, p022: 4, p029: 0, p030: 2, p033: 3, p037: 0,
};

/** Deterministic listing date: spreads products over the last ~200 days before 2026-12-12. */
const CATALOG_EPOCH = Date.UTC(2026, 11, 12);
function createdAtFor(n: number): string {
  const daysAgo = 2 + ((n * 37) % 200);
  return new Date(CATALOG_EPOCH - daysAgo * 86_400_000).toISOString().slice(0, 10);
}

let seq = 0;
function toProducts(categorySlug: string, rows: Row[]): Product[] {
  return rows.map(([name, brand, price, salePrice, soldCount, stock, quota, fSold, description], index) => {
    seq += 1;
    const id = `p${String(seq).padStart(3, "0")}`;
    const sku = `${slugify(brand).replace(/-/g, "").slice(0, 3).toUpperCase()}-${String(seq).padStart(5, "0")}`;
    const variants: ProductVariant[] | undefined = VARIANT_DEFS[id]?.map(([options, delta, vStock, imageIndex], i) => ({
      sku: `${sku}-${String(i + 1).padStart(2, "0")}`,
      options,
      price: price + delta,
      ...(salePrice > 0 ? { salePrice: salePrice + delta } : {}),
      stock: vStock,
      ...(imageIndex !== undefined ? { imageIndex } : {}),
    }));
    return {
      id,
      sku,
      slug: slugify(name),
      name,
      brand,
      categorySlug,
      subcategorySlug: SUBCATEGORIES[categorySlug][index],
      createdAt: createdAtFor(seq),
      images: [1, 2, 3].map((n) => ({ alt: `${name}, ảnh ${n}` })),
      description,
      specs: [
        { label: "Thương hiệu", value: brand },
        ...PRODUCT_SPECS[categorySlug][index],
        ...(CATEGORY_WARRANTY[categorySlug] ? [{ label: "Bảo hành", value: CATEGORY_WARRANTY[categorySlug] }] : []),
      ],
      ...(variants ? { variants } : {}),
      price,
      ...(salePrice > 0 ? { salePrice } : {}),
      soldCount,
      stock: variants ? variants.reduce((sum, v) => sum + v.stock, 0) : (STOCK_OVERRIDES[id] ?? stock),
      // First and fourth product of each category are hand-picked as featured.
      ...(index === 0 || index === 3 ? { featured: true } : {}),
      ...(quota > 0 ? { flashSale: { quota, sold: fSold } } : {}),
    };
  });
}

export const PRODUCTS: Product[] = Object.entries(ROWS).flatMap(([slug, rows]) => toProducts(slug, rows));

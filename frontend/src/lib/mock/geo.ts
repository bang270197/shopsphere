import type { GeoProvince } from "../models/identity";

/** Small static administrative dataset: five cities, a few districts and wards each (mock). */
export const GEO: GeoProvince[] = [
  {
    code: "ha-noi",
    name: "Hà Nội",
    districts: [
      { code: "ba-dinh", name: "Quận Ba Đình", wards: [{ code: "phuc-xa", name: "Phường Phúc Xá" }, { code: "lieu-giai", name: "Phường Liễu Giai" }, { code: "kim-ma", name: "Phường Kim Mã" }] },
      { code: "cau-giay", name: "Quận Cầu Giấy", wards: [{ code: "dich-vong", name: "Phường Dịch Vọng" }, { code: "nghia-do", name: "Phường Nghĩa Đô" }, { code: "yen-hoa", name: "Phường Yên Hòa" }] },
      { code: "dong-da", name: "Quận Đống Đa", wards: [{ code: "lang-thuong", name: "Phường Láng Thượng" }, { code: "o-cho-dua", name: "Phường Ô Chợ Dừa" }] },
    ],
  },
  {
    code: "ho-chi-minh",
    name: "TP. Hồ Chí Minh",
    districts: [
      { code: "quan-1", name: "Quận 1", wards: [{ code: "ben-nghe", name: "Phường Bến Nghé" }, { code: "da-kao", name: "Phường Đa Kao" }, { code: "tan-dinh", name: "Phường Tân Định" }] },
      { code: "quan-3", name: "Quận 3", wards: [{ code: "vo-thi-sau", name: "Phường Võ Thị Sáu" }, { code: "phuong-9", name: "Phường 9" }] },
      { code: "binh-thanh", name: "Quận Bình Thạnh", wards: [{ code: "phuong-25", name: "Phường 25" }, { code: "phuong-22", name: "Phường 22" }, { code: "phuong-14", name: "Phường 14" }] },
    ],
  },
  {
    code: "da-nang",
    name: "Đà Nẵng",
    districts: [
      { code: "hai-chau", name: "Quận Hải Châu", wards: [{ code: "thach-thang", name: "Phường Thạch Thang" }, { code: "hai-chau-1", name: "Phường Hải Châu I" }] },
      { code: "son-tra", name: "Quận Sơn Trà", wards: [{ code: "an-hai-bac", name: "Phường An Hải Bắc" }, { code: "man-thai", name: "Phường Mân Thái" }] },
    ],
  },
  {
    code: "can-tho",
    name: "Cần Thơ",
    districts: [
      { code: "ninh-kieu", name: "Quận Ninh Kiều", wards: [{ code: "tan-an", name: "Phường Tân An" }, { code: "xuan-khanh", name: "Phường Xuân Khánh" }] },
      { code: "binh-thuy", name: "Quận Bình Thủy", wards: [{ code: "an-thoi", name: "Phường An Thới" }, { code: "long-hoa", name: "Phường Long Hòa" }] },
    ],
  },
  {
    code: "hai-phong",
    name: "Hải Phòng",
    districts: [
      { code: "hong-bang", name: "Quận Hồng Bàng", wards: [{ code: "quan-toan", name: "Phường Quán Toan" }, { code: "hung-vuong", name: "Phường Hùng Vương" }] },
      { code: "le-chan", name: "Quận Lê Chân", wards: [{ code: "an-bien", name: "Phường An Biên" }, { code: "cat-dai", name: "Phường Cát Dài" }] },
    ],
  },
];

export function findProvince(code: string) {
  return GEO.find((p) => p.code === code);
}
export function findDistrict(provinceCode: string, code: string) {
  return findProvince(provinceCode)?.districts.find((d) => d.code === code);
}
export function findWard(provinceCode: string, districtCode: string, code: string) {
  return findDistrict(provinceCode, districtCode)?.wards.find((w) => w.code === code);
}

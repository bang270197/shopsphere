import type { Address, User } from "../models/identity";

/** An account as the mock database keeps it: the public profile plus a salted digest, never the password. */
export interface StoredUser extends User {
  passwordSalt: string;
  passwordHash: string;
}

/** The seeded demo account. DEMO ONLY (see the frontend README): the mock has no real accounts. */
export const DEMO_USER: User = {
  id: "u001",
  name: "Nguyễn Minh Anh",
  email: "minhanh@example.vn",
  phone: "0901234567",
  role: "CUSTOMER",
  createdAt: "2026-11-02T08:00:00.000Z",
};
/** Demo credentials for manual testing and tests. Only the salted digest below is ever stored. */
export const DEMO_PASSWORD = "matkhau123";

export const DEMO_STORED_USER: StoredUser = {
  ...DEMO_USER,
  passwordSalt: "5e1d0c9a7b3f4a2e8d6c4b2a19073f55",
  passwordHash: "d6078ff273ded05f5cc2b11a4e5e8f0c6ba9cf364db74509036719f37b391080",
};

export const DEMO_ADDRESSES: Address[] = [
  {
    id: "addr-seed-1",
    label: "Nhà riêng",
    recipient: "Nguyễn Minh Anh",
    phone: "0901234567",
    provinceCode: "ha-noi",
    districtCode: "cau-giay",
    wardCode: "dich-vong",
    province: "Hà Nội",
    district: "Quận Cầu Giấy",
    ward: "Phường Dịch Vọng",
    street: "Số 12 ngõ 68 Trần Thái Tông",
    isDefault: true,
    createdAt: "2026-11-02T08:00:00.000Z",
  },
  {
    id: "addr-seed-2",
    label: "Văn phòng",
    recipient: "Nguyễn Minh Anh",
    phone: "0987654321",
    provinceCode: "ho-chi-minh",
    districtCode: "quan-1",
    wardCode: "ben-nghe",
    province: "TP. Hồ Chí Minh",
    district: "Quận 1",
    ward: "Phường Bến Nghé",
    street: "Tầng 7, 45 Lê Thánh Tôn",
    isDefault: false,
    createdAt: "2026-11-20T08:00:00.000Z",
  },
];

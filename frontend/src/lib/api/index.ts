export { apiFetch, getApiBaseUrl, DEFAULT_API_BASE_URL } from "./client";
export type { RequestOptions } from "./client";
export { ApiError, isApiErrorBody } from "./errors";
export type { ApiErrorBody } from "./errors";
export {
  getCategoryBySlug,
  getProductBySlug,
  getProductsByIds,
  getProductFacets,
  listCategories,
  listProducts,
  listRelatedProducts,
  listBestSellers,
  listFeaturedProducts,
} from "./catalog";
export { getAvailableUnits, withAvailability } from "./availability";
export { commerceError, isCommerceError } from "./commerceErrors";
export { getSession, getProfile, signUp, signIn, signOut, updateProfile, listAddresses, createAddress, updateAddress, deleteAddress, setDefaultAddress } from "./identity";
export { quoteOrder, placeOrder, getOrder, listOrders, claimCartClear, reportPaymentResult, switchToCod, cancelOrder, advanceOrder, markCodPaid, refundOrder, fastForward } from "./orders";
export { listCategoriesAdmin, createCategory, updateCategory, reorderCategories, setCategoryVisibility, deleteCategory, resetCatalogToSeed } from "./catalogAdmin";
export { staffSignIn, staffSignOut, getStaffSession, getDashboardStats, requireStaffCan } from "./staff";
export { listStaff, getStaff, updateStaffProfile, setStaffRole, setStaffPermissions, setStaffActive, listStaffChanges } from "./staffAdmin";
export { listOrdersAdmin, getOrderAdmin, startOrderProcessing, cancelOrderAsStaff } from "./orderAdmin";
export { getFulfilmentBoard, startPreparing, confirmHandover, completeDelivery, updateShippingInfo } from "./fulfilment";
export { listInventory, adjustStock, listStockMovements, listReservations } from "./inventoryAdmin";
export { listProductsAdmin, getProductAdmin, createProduct, updateProduct, setProductVisibility, suggestProductSku } from "./productAdmin";

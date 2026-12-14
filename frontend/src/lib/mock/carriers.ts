/**
 * The carriers staff can choose at handover (ticket 0022). All FICTIONAL and labelled as simulated: the shop is not
 * connected to any real carrier. Edit this list to change the choices; the stored value is exactly the label.
 * "Khác" lets staff type any name (free text).
 */
export const SIMULATED_CARRIERS: readonly string[] = ["SS Express (mô phỏng)", "Vận chuyển Nhanh (mô phỏng)", "Chuyển phát Sao Mai (mô phỏng)"];

/** The select value that switches the carrier to a free-text field. */
export const OTHER_CARRIER = "__other__";
export const OTHER_CARRIER_LABEL = "Khác";

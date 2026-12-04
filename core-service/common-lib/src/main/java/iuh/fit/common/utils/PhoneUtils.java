package iuh.fit.common.utils;

public final class PhoneUtils {

    private PhoneUtils() {
    }

    /**
     * Chuẩn hóa số điện thoại Việt Nam về định dạng bắt đầu bằng 0 (VD: +84901234567 hoặc 84901234567 -> 0901234567).
     */
    public static String normalize(String phone) {
        if (phone == null) {
            return null;
        }
        String cleaned = phone.trim().replaceAll("[^0-9+]", "");
        if (cleaned.startsWith("+84")) {
            cleaned = "0" + cleaned.substring(3);
        } else if (cleaned.startsWith("84") && cleaned.length() == 11) {
            cleaned = "0" + cleaned.substring(2);
        }
        return cleaned;
    }
}

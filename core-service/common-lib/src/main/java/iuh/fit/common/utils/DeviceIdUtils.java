package iuh.fit.common.utils;

public final class DeviceIdUtils {

    public static final int MAX_DEVICE_ID_LENGTH = 128;

    private DeviceIdUtils() {
    }

    /**
     * Chuẩn hóa X-Device-Id: bỏ khoảng trắng thừa, trả về null nếu rỗng và giới hạn tối đa 128 ký tự.
     */
    public static String normalize(String rawDeviceId) {
        if (rawDeviceId == null) {
            return null;
        }
        String trimmed = rawDeviceId.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > MAX_DEVICE_ID_LENGTH
                ? trimmed.substring(0, MAX_DEVICE_ID_LENGTH)
                : trimmed;
    }
}

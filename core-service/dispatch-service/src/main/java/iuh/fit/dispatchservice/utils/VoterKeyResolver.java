package iuh.fit.dispatchservice.utils;

import iuh.fit.common.utils.DeviceIdUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Trích xuất và chuẩn hóa khóa định danh người dùng/thiết bị (voterKey) từ HTTP request
 * phục vụ các thao tác công khai có chống trùng lặp (vd: vote hết nguy hiểm).
 */
@Component
public class VoterKeyResolver {

    public String resolve(Jwt jwt, String deviceId, HttpServletRequest httpRequest) {
        if (jwt != null) {
            String idClaim = jwt.getClaimAsString("id");
            if (idClaim != null && !idClaim.isBlank()) {
                return "USER:" + UUID.fromString(idClaim.trim());
            }
        }

        String normalizedDeviceId = DeviceIdUtils.normalize(deviceId);
        if (normalizedDeviceId != null) {
            return "DEVICE:" + sha256Hex(normalizedDeviceId);
        }

        String clientIp = extractClientIp(httpRequest);
        String userAgent = httpRequest != null ? httpRequest.getHeader("User-Agent") : null;
        String fallback = (clientIp != null && !clientIp.isBlank() ? clientIp.trim() : "unknown")
                + "|"
                + (userAgent != null && !userAgent.isBlank() ? userAgent.trim() : "unknown");
        return "ANON:" + sha256Hex(fallback);
    }

    private String extractClientIp(HttpServletRequest httpRequest) {
        if (httpRequest == null) {
            return null;
        }
        String forwardedFor = httpRequest.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return httpRequest.getRemoteAddr();
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}

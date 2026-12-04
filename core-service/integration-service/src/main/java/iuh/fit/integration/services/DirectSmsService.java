package iuh.fit.integration.services;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.common.exception.ErrorCode;
import iuh.fit.common.kafka.dto.SOSRequest;
import iuh.fit.common.utils.PhoneUtils;
import iuh.fit.integration.dtos.request.DirectSmsRequest;
import iuh.fit.integration.kafka.producer.SmsEventProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DirectSmsService {
    private final GeocodingService geocodingService;
    private final SmsEventProducer smsEventProducer;

    public void receive(DirectSmsRequest request) {
        String phone = PhoneUtils.normalize(request.senderPhone());
        if (phone == null || !phone.matches("0[35789][0-9]{8}")) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Số điện thoại người gửi SMS không hợp lệ");
        }
        String raw = request.rawMessage();
        if (raw == null || raw.length() > 900) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "SMS không được trống hoặc vượt quá 900 ký tự");
        }
        // Only the first two separators delimit fields; keep later hyphens in the description.
        String[] parts = raw.strip().split("\\s+-\\s+", 3);
        if (parts.length != 3 || !parts[0].strip().equalsIgnoreCase("SOS")
                || parts[1].isBlank() || parts[2].isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "Cú pháp: SOS - Địa chỉ - Nội dung cần cứu hộ (dấu - có khoảng trắng hai bên)");
        }
        String address = parts[1].strip();
        var coordinates = geocodingService.findCoordinates(address);
        // Preserve the caller's address for dispatchers; geocoding is not device GPS.
        SOSRequest event = SOSRequest.builder()
                .reporterPhone(phone)
                .content("[SMS trực tiếp; vị trí tra theo địa chỉ] " + address + " - " + parts[2].strip())
                .latitude(coordinates.lat())
                .longitude(coordinates.lng())
                .build();
        smsEventProducer.publishSmsEventAndWait(event);
    }
}

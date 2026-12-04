package iuh.fit.integration.controller;

import iuh.fit.common.response.ApiResponse;
import iuh.fit.integration.dtos.request.DirectSmsRequest;
import iuh.fit.integration.services.DirectSmsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/sms/direct")
public class DirectSmsController {
    private final DirectSmsService directSmsService;

    @PostMapping
    public ResponseEntity<ApiResponse<Void>> receive(@Valid @RequestBody DirectSmsRequest request) {
        directSmsService.receive(request);
        return ResponseEntity.accepted().body(ApiResponse.success(null,
                "Đã gửi yêu cầu SMS vào Kafka, đang chờ dispatch-service xử lý"));
    }
}

package iuh.fit.dispatchservice.dtos.request;

import iuh.fit.dispatchservice.enums.HazardStatus;
import iuh.fit.dispatchservice.enums.HazardType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class UpdateHazardReportRequest {
    private UUID id;

    private HazardType hazardType;

    private String description;

    private HazardStatus status;

    @Min(value = 10, message = "Bán kính ảnh hưởng tối thiểu là 10m")
    @Max(value = 1000, message = "Bán kính ảnh hưởng tối đa là 1000m")
    private Integer radiusMeters;

    private List<String> imageUrls;

    private List<MultipartFile> images;
}

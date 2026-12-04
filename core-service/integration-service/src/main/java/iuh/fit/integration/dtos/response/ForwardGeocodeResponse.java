package iuh.fit.integration.dtos.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ForwardGeocodeResponse(String status, List<Result> results) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Result(String formatted_address, Geometry geometry) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Geometry(Coordinates location) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Coordinates(Double lat, Double lng) {}
}

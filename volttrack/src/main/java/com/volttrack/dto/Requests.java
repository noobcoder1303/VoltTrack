package com.volttrack.dto;

import com.volttrack.entity.Station;
import jakarta.validation.constraints.*;

/** Request DTOs (server-side validation; the frontend validation is only a convenience). */
public final class Requests {
    private Requests() {}

    public record StationRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9-]{3,20}$", message = "3-20 letters, digits or dashes") String stationCode,
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 150) String location,
            @NotNull Station.Connector connectorType,
            @NotNull @DecimalMin(value = "1.0", message = "must be at least 1 kW") @DecimalMax("1000") Double maxCapacityKw,
            Station.Status status) {}

    public record VehicleRequest(
            @NotBlank @Size(max = 20) String registrationNumber,
            @NotBlank @Size(max = 100) String model,
            @NotNull @DecimalMin(value = "1.0", message = "must be at least 1 kWh") @DecimalMax("300") Double batteryCapacityKwh,
            @NotBlank @Size(max = 100) String ownerName,
            @NotNull Station.Connector connectorType) {}

    public record StartSessionRequest(@NotNull Long vehicleId, @NotNull Long stationId) {}

    public record EnergyRequest(@NotNull @DecimalMin(value = "0.1", message = "must be at least 0.1 kWh") @DecimalMax("100") Double kwh) {}

    public record TariffRequest(
            @NotNull @DecimalMin(value = "0.01", message = "must be positive") @DecimalMax("1000") Double ratePerKwh,
            @DecimalMin("0.01") @DecimalMax("1000") Double peakRate,
            @DecimalMin("0.01") @DecimalMax("1000") Double offPeakRate,
            @Min(0) @Max(23) Integer peakStartHour, @Min(0) @Max(23) Integer peakEndHour,
            @Min(0) @Max(23) Integer offPeakStartHour, @Min(0) @Max(23) Integer offPeakEndHour,
            @NotNull @DecimalMin("0") @DecimalMax("30") Double serviceFeePercent) {}
}

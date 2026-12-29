package com.lazzariniingenieria.clubmanagementapi.dto;

import java.time.LocalTime;
import java.util.List;

public record CourtAvailabilityResponse(Long courtId, String name, String type, LocalTime openingTime, LocalTime closingTime,
        List<OccupiedSlotResponse> occupiedSlots) {
}

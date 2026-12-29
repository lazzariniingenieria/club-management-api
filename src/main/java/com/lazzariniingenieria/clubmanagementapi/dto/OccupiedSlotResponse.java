package com.lazzariniingenieria.clubmanagementapi.dto;

import java.time.LocalTime;

public record OccupiedSlotResponse(LocalTime startTime, LocalTime endTime) {
}

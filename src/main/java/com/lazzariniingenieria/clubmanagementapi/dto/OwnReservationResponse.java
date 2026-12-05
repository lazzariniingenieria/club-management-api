package com.lazzariniingenieria.clubmanagementapi.dto;

import com.lazzariniingenieria.clubmanagementapi.entity.ReservationSource;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationStatus;
import java.time.LocalDate;
import java.time.LocalTime;

public record OwnReservationResponse(Long id, Long courtId, String courtName, ReservationSource source, LocalDate date,
        LocalTime startTime, LocalTime endTime, ReservationStatus status) {
}

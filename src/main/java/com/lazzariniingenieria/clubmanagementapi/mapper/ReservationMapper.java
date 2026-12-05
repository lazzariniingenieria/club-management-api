package com.lazzariniingenieria.clubmanagementapi.mapper;

import com.lazzariniingenieria.clubmanagementapi.dto.OwnReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.entity.Reservation;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ReservationMapper {

    ReservationResponse toResponse(Reservation reservation, String description);

    OwnReservationResponse toOwnResponse(Reservation reservation, String courtName);

    OwnReservationResponse toOwnResponse(ReservationResponse reservation, String courtName);
}

package com.lazzariniingenieria.clubmanagementapi.service;

import com.lazzariniingenieria.clubmanagementapi.dto.CreateOwnReservationRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.CreateReservationRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationCreatedResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.entity.Reservation;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationSource;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationStatus;
import com.lazzariniingenieria.clubmanagementapi.exception.InvalidReservationException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationAlreadyCancelledException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.mapper.ReservationMapper;
import com.lazzariniingenieria.clubmanagementapi.repository.ReservationRepository;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OwnReservationService {

    private final ReservationService reservationService;
    private final ReservationRepository reservationRepository;
    private final CourtBookingRules courtBookingRules;
    private final LinkedMemberResolver linkedMemberResolver;
    private final ReservationMapper reservationMapper;
    private final Clock clubClock;

    public List<OwnReservationResponse> listOwnReservations(AuthenticatedUser currentUser) {
        Long memberId = linkedMemberResolver.linkedMemberIdOf(currentUser);
        courtBookingRules.validateCourtsEnabled(currentUser.clubId());
        LocalDate today = LocalDate.now(clubClock);
        List<Reservation> fromToday = reservationRepository.findByMemberIdAndDateGreaterThanEqualOrderByDateAscStartTimeAsc(memberId,
                today);

        return reservationMapper.toOwnResponseList(fromToday);
    }

    @Transactional
    public OwnReservationResponse createOwnReservation(AuthenticatedUser currentUser, CreateOwnReservationRequest request) {
        Long memberId = linkedMemberResolver.linkedMemberIdOf(currentUser);
        CreateReservationRequest reservation = new CreateReservationRequest(request.courtId(), memberId, request.date(),
                request.startTime(), request.endTime());
        ReservationCreatedResponse created = reservationService.createReservation(currentUser, reservation);

        return reservationMapper.toOwnResponse(created.reservation());
    }

    @Transactional
    public OwnReservationResponse cancelOwnReservation(AuthenticatedUser currentUser, Long reservationId) {
        Long memberId = linkedMemberResolver.linkedMemberIdOf(currentUser);
        courtBookingRules.validateCourtsEnabled(currentUser.clubId());
        Reservation reservation = reservationRepository.findByIdAndMemberId(reservationId, memberId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));
        validateCancellableByTheMember(reservation);
        ReservationResponse cancelled = reservationService.cancelReservation(currentUser, reservationId);

        return reservationMapper.toOwnResponse(cancelled);
    }

    private void validateCancellableByTheMember(Reservation reservation) {
        if (reservation.getStatus() == ReservationStatus.CANCELLED) {
            throw new ReservationAlreadyCancelledException(reservation.getId());
        }

        if (reservation.getSource() != ReservationSource.MEMBER) {
            String message = "reservation " + reservation.getId() + " belongs to a recurring slot: ask the club to cancel it";
            throw new InvalidReservationException(message);
        }

        LocalDateTime start = LocalDateTime.of(reservation.getDate(), reservation.getStartTime());
        boolean alreadyStarted = !start.isAfter(LocalDateTime.now(clubClock));

        if (alreadyStarted) {
            throw new InvalidReservationException("reservation " + reservation.getId() + " has already started");
        }
    }
}

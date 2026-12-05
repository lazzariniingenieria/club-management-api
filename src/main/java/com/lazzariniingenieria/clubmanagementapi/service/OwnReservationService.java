package com.lazzariniingenieria.clubmanagementapi.service;

import com.lazzariniingenieria.clubmanagementapi.dto.CreateOwnReservationRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.CreateReservationRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationCreatedResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.entity.Court;
import com.lazzariniingenieria.clubmanagementapi.entity.Reservation;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationSource;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationStatus;
import com.lazzariniingenieria.clubmanagementapi.exception.CourtNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.exception.InvalidReservationException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationAlreadyCancelledException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.mapper.ReservationMapper;
import com.lazzariniingenieria.clubmanagementapi.repository.CourtRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.ReservationRepository;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OwnReservationService {

    private static final int SLOT_STEP_MINUTES = 30;
    private static final List<Long> ALLOWED_DURATIONS_IN_MINUTES = List.of(60L, 90L, 120L);

    private final ReservationService reservationService;
    private final ReservationRepository reservationRepository;
    private final CourtRepository courtRepository;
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
        Map<Long, String> courtNamesById = courtNamesOf(fromToday);
        List<OwnReservationResponse> responses = new ArrayList<>();

        for (Reservation reservation : fromToday) {
            String courtName = courtNamesById.get(reservation.getCourtId());
            responses.add(reservationMapper.toOwnResponse(reservation, courtName));
        }

        return responses;
    }

    @Transactional
    public OwnReservationResponse createOwnReservation(AuthenticatedUser currentUser, CreateOwnReservationRequest request) {
        Long memberId = linkedMemberResolver.linkedMemberIdOf(currentUser);
        validateFitsTheSlotGrid(request);
        CreateReservationRequest reservation = new CreateReservationRequest(request.courtId(), memberId, request.date(),
                request.startTime(), request.endTime());
        ReservationCreatedResponse created = reservationService.requestReservation(currentUser, reservation);

        return reservationMapper.toOwnResponse(created.reservation(), courtNameOf(request.courtId()));
    }

    @Transactional
    public OwnReservationResponse cancelOwnReservation(AuthenticatedUser currentUser, Long reservationId) {
        Long memberId = linkedMemberResolver.linkedMemberIdOf(currentUser);
        courtBookingRules.validateCourtsEnabled(currentUser.clubId());
        Reservation reservation = reservationRepository.findByIdAndMemberId(reservationId, memberId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));
        validateCancellableByTheMember(reservation);
        ReservationResponse cancelled = reservationService.cancelReservation(currentUser, reservationId);

        return reservationMapper.toOwnResponse(cancelled, courtNameOf(reservation.getCourtId()));
    }

    private Map<Long, String> courtNamesOf(List<Reservation> reservations) {
        Set<Long> courtIds = new HashSet<>();

        for (Reservation reservation : reservations) {
            courtIds.add(reservation.getCourtId());
        }

        Map<Long, String> courtNamesById = new HashMap<>();

        for (Court court : courtRepository.findAllById(courtIds)) {
            courtNamesById.put(court.getId(), court.getName());
        }

        return courtNamesById;
    }

    private String courtNameOf(Long courtId) {
        Court court = courtRepository.findById(courtId).orElseThrow(() -> new CourtNotFoundException(courtId));

        return court.getName();
    }

    private void validateFitsTheSlotGrid(CreateOwnReservationRequest request) {
        boolean onTheGrid = isOnTheGrid(request.startTime()) && isOnTheGrid(request.endTime());

        if (!onTheGrid) {
            throw new InvalidReservationException("reservation must start and end on a 30-minute mark");
        }

        long durationInMinutes = Duration.between(request.startTime(), request.endTime()).toMinutes();

        if (!ALLOWED_DURATIONS_IN_MINUTES.contains(durationInMinutes)) {
            throw new InvalidReservationException("reservation must last 60, 90 or 120 minutes");
        }
    }

    private boolean isOnTheGrid(LocalTime time) {
        boolean wholeMinute = time.getSecond() == 0 && time.getNano() == 0;

        return wholeMinute && time.getMinute() % SLOT_STEP_MINUTES == 0;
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

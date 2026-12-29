package com.lazzariniingenieria.clubmanagementapi.service;

import com.lazzariniingenieria.clubmanagementapi.dto.CreateCourtBlockRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.CreateReservationRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationCreatedResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationSearchRequest;
import com.lazzariniingenieria.clubmanagementapi.entity.Court;
import com.lazzariniingenieria.clubmanagementapi.entity.CourtBlock;
import com.lazzariniingenieria.clubmanagementapi.entity.Member;
import com.lazzariniingenieria.clubmanagementapi.entity.RecurringSlot;
import com.lazzariniingenieria.clubmanagementapi.entity.Reservation;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationSource;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationStatus;
import com.lazzariniingenieria.clubmanagementapi.exception.CourtBlockAffectsUnseenReservationsException;
import com.lazzariniingenieria.clubmanagementapi.exception.CourtNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.exception.InvalidReservationException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationAlreadyCancelledException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationSlotTakenException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationStatusConflictException;
import com.lazzariniingenieria.clubmanagementapi.mapper.ReservationMapper;
import com.lazzariniingenieria.clubmanagementapi.repository.CourtBlockRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.CourtRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.RecurringSlotRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.ReservationRepository;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReservationService {

    private final ReservationRepository reservationRepository;
    private final CourtRepository courtRepository;
    private final CourtBlockRepository courtBlockRepository;
    private final RecurringSlotRepository recurringSlotRepository;
    private final CourtBookingRules courtBookingRules;
    private final ReservationMapper reservationMapper;
    private final MemberDelinquencyCalculator memberDelinquencyCalculator;
    private final Clock clubClock;

    @Transactional
    public ReservationCreatedResponse createReservation(AuthenticatedUser currentUser, CreateReservationRequest request) {
        return saveNewReservation(currentUser, request, ReservationStatus.CONFIRMED);
    }

    @Transactional
    public ReservationCreatedResponse requestReservation(AuthenticatedUser currentUser, CreateReservationRequest request) {
        return saveNewReservation(currentUser, request, ReservationStatus.PENDING);
    }

    @Transactional
    public ReservationCreatedResponse approveReservation(AuthenticatedUser currentUser, Long reservationId) {
        Reservation reservation = findPendingReservationOrThrow(currentUser.clubId(), reservationId);
        Member member = validateCanBeConfirmed(currentUser.clubId(), requestOf(reservation));
        markReviewed(currentUser, reservation, ReservationStatus.CONFIRMED);
        Reservation savedReservation = reservationRepository.save(reservation);
        long memberDaysOverdue = memberDelinquencyCalculator.daysOverdue(member);
        log.info("Approved reservationId={} for memberId={} ({} days overdue) in clubId={} by userAccountId={}", reservationId,
                reservation.getMemberId(), memberDaysOverdue, currentUser.clubId(), currentUser.userAccountId());

        return new ReservationCreatedResponse(toResponse(savedReservation), memberDaysOverdue);
    }

    @Transactional
    public ReservationResponse rejectReservation(AuthenticatedUser currentUser, Long reservationId) {
        Reservation reservation = findPendingReservationOrThrow(currentUser.clubId(), reservationId);
        markReviewed(currentUser, reservation, ReservationStatus.REJECTED);
        Reservation savedReservation = reservationRepository.save(reservation);
        log.info("Rejected reservationId={} in clubId={} by userAccountId={}", reservationId, currentUser.clubId(),
                currentUser.userAccountId());

        return toResponse(savedReservation);
    }

    public List<ReservationResponse> listPendingReservations(Long clubId) {
        List<Long> courtIds = courtIdsToSearch(clubId, null);

        if (courtIds.isEmpty()) {
            return List.of();
        }

        List<Reservation> pending = reservationRepository.findByCourtIdInAndStatusAndDateGreaterThanEqualOrderByDateAscStartTimeAsc(
                courtIds, ReservationStatus.PENDING, LocalDate.now(clubClock));

        return toResponses(pending);
    }

    public List<ReservationResponse> listReservations(Long clubId, ReservationSearchRequest filter) {
        List<Long> courtIds = courtIdsToSearch(clubId, filter.courtId());

        if (courtIds.isEmpty()) {
            return List.of();
        }

        List<Reservation> reservations = reservationRepository.findByCourtIdInAndDateAndStatusOrderByStartTimeAsc(courtIds,
                filter.date(), ReservationStatus.CONFIRMED);

        return toResponses(reservations);
    }

    public List<ReservationResponse> listReservationsAffectedByBlock(Long courtId, LocalDateTime startsAt, LocalDateTime endsAt) {
        List<Reservation> affected = upcomingReservationsOverlapping(courtId, startsAt, endsAt);

        return toResponses(affected);
    }

    public int cancelReservationsAffectedByBlock(AuthenticatedUser currentUser, Long courtId, CreateCourtBlockRequest request) {
        List<Reservation> affected = upcomingReservationsOverlapping(courtId, request.startsAt(), request.endsAt());
        validateEveryAffectedReservationWasShown(affected, request.reservationIdsToCancel());
        markCancelled(currentUser, affected);
        reservationRepository.saveAll(affected);
        log.info("Cancelled {} reservation(s) of courtId={} overlapping a block from {} to {} in clubId={} by userAccountId={}",
                affected.size(), courtId, request.startsAt(), request.endsAt(), currentUser.clubId(), currentUser.userAccountId());

        return affected.size();
    }

    public int cancelUpcomingReservationsOfCourt(AuthenticatedUser currentUser, Long courtId) {
        List<Reservation> fromToday = reservationRepository.findByCourtIdAndStatusAndDateGreaterThanEqualOrderByDateAscStartTimeAsc(
                courtId, ReservationStatus.CONFIRMED, LocalDate.now(clubClock));
        int cancelledCount = cancelNotYetStarted(currentUser, fromToday);
        log.info("Cancelled {} upcoming reservation(s) of courtId={} in clubId={} by userAccountId={}", cancelledCount, courtId,
                currentUser.clubId(), currentUser.userAccountId());

        return cancelledCount;
    }

    public int cancelUpcomingReservationsOfMember(AuthenticatedUser currentUser, Long memberId) {
        List<Reservation> fromToday = reservationRepository.findByMemberIdAndStatusAndDateGreaterThanEqual(memberId,
                ReservationStatus.CONFIRMED, LocalDate.now(clubClock));
        int cancelledCount = cancelNotYetStarted(currentUser, fromToday);
        log.info("Cancelled {} upcoming reservation(s) of memberId={} in clubId={} by userAccountId={}", cancelledCount, memberId,
                currentUser.clubId(), currentUser.userAccountId());

        return cancelledCount;
    }

    public int rejectPendingReservationsOfCourt(AuthenticatedUser currentUser, Long courtId) {
        List<Reservation> pending = reservationRepository.findByCourtIdAndStatusAndDateGreaterThanEqualOrderByDateAscStartTimeAsc(
                courtId, ReservationStatus.PENDING, LocalDate.now(clubClock));
        rejectAll(currentUser, pending);
        log.info("Rejected {} pending reservation(s) of courtId={} in clubId={} by userAccountId={}", pending.size(), courtId,
                currentUser.clubId(), currentUser.userAccountId());

        return pending.size();
    }

    public int rejectPendingReservationsOfMember(AuthenticatedUser currentUser, Long memberId) {
        List<Reservation> pending = reservationRepository.findByMemberIdAndStatusAndDateGreaterThanEqual(memberId,
                ReservationStatus.PENDING, LocalDate.now(clubClock));
        rejectAll(currentUser, pending);
        log.info("Rejected {} pending reservation(s) of memberId={} in clubId={} by userAccountId={}", pending.size(), memberId,
                currentUser.clubId(), currentUser.userAccountId());

        return pending.size();
    }

    public int cancelUpcomingReservationsOfRecurringSlot(AuthenticatedUser currentUser, Long recurringSlotId) {
        List<Reservation> fromToday = reservationRepository.findByRecurringSlotIdAndStatusAndDateGreaterThanEqual(recurringSlotId,
                ReservationStatus.CONFIRMED, LocalDate.now(clubClock));
        int cancelledCount = cancelNotYetStarted(currentUser, fromToday);
        log.info("Cancelled {} upcoming reservation(s) of recurringSlotId={} in clubId={} by userAccountId={}", cancelledCount,
                recurringSlotId, currentUser.clubId(), currentUser.userAccountId());

        return cancelledCount;
    }

    public ReservationResponse cancelReservation(AuthenticatedUser currentUser, Long reservationId) {
        Reservation reservation = findReservationOrThrow(currentUser.clubId(), reservationId);
        boolean alreadyCancelled = reservation.getStatus() == ReservationStatus.CANCELLED;
        boolean rejected = reservation.getStatus() == ReservationStatus.REJECTED;

        if (alreadyCancelled) {
            throw new ReservationAlreadyCancelledException(reservationId);
        }

        if (rejected) {
            throw new ReservationStatusConflictException("Reservation " + reservationId + " was rejected");
        }

        reservation.setStatus(ReservationStatus.CANCELLED);
        reservation.setCancelledAt(Instant.now(clubClock));
        reservation.setCancelledByUserId(currentUser.userAccountId());
        Reservation savedReservation = reservationRepository.save(reservation);
        log.info("Cancelled reservationId={} in clubId={} by userAccountId={}", reservationId, currentUser.clubId(),
                currentUser.userAccountId());

        return toResponse(savedReservation);
    }

    private ReservationCreatedResponse saveNewReservation(AuthenticatedUser currentUser, CreateReservationRequest request,
                                                          ReservationStatus status) {
        Member member = validateCanBeConfirmed(currentUser.clubId(), request);
        Reservation savedReservation = reservationRepository.save(newReservation(currentUser, request, status));
        long memberDaysOverdue = memberDelinquencyCalculator.daysOverdue(member);
        log.info("Saved {} reservationId={} of courtId={} on {} from {} to {} for memberId={} ({} days overdue) in clubId={}", status,
                savedReservation.getId(), request.courtId(), request.date(), request.startTime(), request.endTime(), request.memberId(),
                memberDaysOverdue, currentUser.clubId());

        return new ReservationCreatedResponse(toResponse(savedReservation), memberDaysOverdue);
    }

    private Member validateCanBeConfirmed(Long clubId, CreateReservationRequest request) {
        courtBookingRules.validateCourtsEnabled(clubId);
        Court court = courtBookingRules.lockActiveCourtOrThrow(clubId, request.courtId());
        Member member = courtBookingRules.lockActiveMember(clubId, request.memberId());
        courtBookingRules.validateFitsCourtHours(court, request.startTime(), request.endTime());
        validateStartsInTheFuture(request);
        validateCourtIsNotBlocked(court.getId(), request);
        validateSlotIsNotReserved(court.getId(), request);

        return member;
    }

    private Reservation findPendingReservationOrThrow(Long clubId, Long reservationId) {
        Reservation reservation = findReservationOrThrow(clubId, reservationId);

        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw new ReservationStatusConflictException("Reservation " + reservationId + " is not pending");
        }

        return reservation;
    }

    private void markReviewed(AuthenticatedUser currentUser, Reservation reservation, ReservationStatus status) {
        reservation.setStatus(status);
        reservation.setReviewedAt(Instant.now(clubClock));
        reservation.setReviewedByUserId(currentUser.userAccountId());
    }

    private CreateReservationRequest requestOf(Reservation reservation) {
        return new CreateReservationRequest(reservation.getCourtId(), reservation.getMemberId(), reservation.getDate(),
                reservation.getStartTime(), reservation.getEndTime());
    }

    private void validateStartsInTheFuture(CreateReservationRequest request) {
        boolean startsInThePast = startOf(request).isBefore(LocalDateTime.now(clubClock));

        if (startsInThePast) {
            throw new InvalidReservationException("reservation cannot start in the past");
        }
    }

    private void validateCourtIsNotBlocked(Long courtId, CreateReservationRequest request) {
        List<CourtBlock> overlappingBlocks = courtBlockRepository.findByCourtIdAndStartsAtLessThanAndEndsAtGreaterThan(courtId,
                endOf(request), startOf(request));

        if (!overlappingBlocks.isEmpty()) {
            throw new ReservationSlotTakenException("court " + courtId + " is blocked at that time");
        }
    }

    private void validateSlotIsNotReserved(Long courtId, CreateReservationRequest request) {
        List<Reservation> reservationsOfTheDay = reservationRepository.findByCourtIdAndDateAndStatus(courtId, request.date(),
                ReservationStatus.CONFIRMED);

        for (Reservation reservation : reservationsOfTheDay) {
            boolean startsBeforeRequestEnds = reservation.getStartTime().isBefore(request.endTime());
            boolean endsAfterRequestStarts = reservation.getEndTime().isAfter(request.startTime());

            if (startsBeforeRequestEnds && endsAfterRequestStarts) {
                throw new ReservationSlotTakenException("court " + courtId + " is already reserved at that time");
            }
        }
    }

    private int cancelNotYetStarted(AuthenticatedUser currentUser, List<Reservation> fromToday) {
        LocalDateTime now = LocalDateTime.now(clubClock);
        List<Reservation> upcoming = new ArrayList<>();

        for (Reservation reservation : fromToday) {
            if (startOf(reservation).isAfter(now)) {
                upcoming.add(reservation);
            }
        }

        markCancelled(currentUser, upcoming);
        reservationRepository.saveAll(upcoming);

        return upcoming.size();
    }

    private void rejectAll(AuthenticatedUser currentUser, List<Reservation> pending) {
        for (Reservation reservation : pending) {
            markReviewed(currentUser, reservation, ReservationStatus.REJECTED);
        }

        reservationRepository.saveAll(pending);
    }

    private List<Reservation> upcomingReservationsOverlapping(Long courtId, LocalDateTime startsAt, LocalDateTime endsAt) {
        LocalDateTime now = LocalDateTime.now(clubClock);
        List<Reservation> sameDays = reservationRepository.findByCourtIdAndStatusAndDateBetweenOrderByDateAscStartTimeAsc(courtId,
                ReservationStatus.CONFIRMED, startsAt.toLocalDate(), endsAt.toLocalDate());
        List<Reservation> affected = new ArrayList<>();

        for (Reservation reservation : sameDays) {
            boolean overlaps = startOf(reservation).isBefore(endsAt) && endOf(reservation).isAfter(startsAt);
            boolean startsLater = startOf(reservation).isAfter(now);

            if (overlaps && startsLater) {
                affected.add(reservation);
            }
        }

        return affected;
    }

    private void validateEveryAffectedReservationWasShown(List<Reservation> affected, List<Long> reservationIdsToCancel) {
        Set<Long> shownIds = new HashSet<>();
        List<String> unseen = new ArrayList<>();

        if (reservationIdsToCancel != null) {
            shownIds.addAll(reservationIdsToCancel);
        }

        for (Reservation reservation : affected) {
            if (!shownIds.contains(reservation.getId())) {
                unseen.add("reservation " + reservation.getId() + " on " + reservation.getDate() + " " + reservation.getStartTime() + "-"
                        + reservation.getEndTime());
            }
        }

        if (!unseen.isEmpty()) {
            throw new CourtBlockAffectsUnseenReservationsException(unseen);
        }
    }

    private void markCancelled(AuthenticatedUser currentUser, List<Reservation> reservations) {
        Instant cancelledAt = Instant.now(clubClock);

        for (Reservation reservation : reservations) {
            reservation.setStatus(ReservationStatus.CANCELLED);
            reservation.setCancelledAt(cancelledAt);
            reservation.setCancelledByUserId(currentUser.userAccountId());
        }
    }

    private List<Long> courtIdsToSearch(Long clubId, Long courtId) {
        if (courtId != null) {
            validateCourtExists(clubId, courtId);

            return List.of(courtId);
        }

        List<Long> courtIds = new ArrayList<>();

        for (Court court : courtRepository.findByClubIdOrderByNameAsc(clubId)) {
            courtIds.add(court.getId());
        }

        return courtIds;
    }

    private void validateCourtExists(Long clubId, Long courtId) {
        boolean courtExists = courtRepository.existsByIdAndClubId(courtId, clubId);

        if (!courtExists) {
            throw new CourtNotFoundException(courtId);
        }
    }

    private Reservation findReservationOrThrow(Long clubId, Long reservationId) {
        Reservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));
        boolean belongsToClub = courtRepository.existsByIdAndClubId(reservation.getCourtId(), clubId);

        if (!belongsToClub) {
            throw new ReservationNotFoundException(reservationId);
        }

        return reservation;
    }

    private Reservation newReservation(AuthenticatedUser currentUser, CreateReservationRequest request, ReservationStatus status) {
        return Reservation.builder()
                .courtId(request.courtId())
                .memberId(request.memberId())
                .source(ReservationSource.MEMBER)
                .date(request.date())
                .startTime(request.startTime())
                .endTime(request.endTime())
                .status(status)
                .createdAt(Instant.now(clubClock))
                .createdByUserId(currentUser.userAccountId())
                .build();
    }

    private ReservationResponse toResponse(Reservation reservation) {
        List<ReservationResponse> responses = toResponses(List.of(reservation));

        return responses.getFirst();
    }

    private List<ReservationResponse> toResponses(List<Reservation> reservations) {
        Map<Long, String> descriptionsByRecurringSlotId = descriptionsOfRecurringSlots(reservations);
        List<ReservationResponse> responses = new ArrayList<>();

        for (Reservation reservation : reservations) {
            String description = descriptionsByRecurringSlotId.get(reservation.getRecurringSlotId());
            responses.add(reservationMapper.toResponse(reservation, description));
        }

        return responses;
    }

    private Map<Long, String> descriptionsOfRecurringSlots(List<Reservation> reservations) {
        Set<Long> recurringSlotIds = new HashSet<>();

        for (Reservation reservation : reservations) {
            if (reservation.getRecurringSlotId() != null) {
                recurringSlotIds.add(reservation.getRecurringSlotId());
            }
        }

        Map<Long, String> descriptionsByRecurringSlotId = new HashMap<>();

        if (recurringSlotIds.isEmpty()) {
            return descriptionsByRecurringSlotId;
        }

        for (RecurringSlot recurringSlot : recurringSlotRepository.findAllById(recurringSlotIds)) {
            descriptionsByRecurringSlotId.put(recurringSlot.getId(), recurringSlot.getDescription());
        }

        return descriptionsByRecurringSlotId;
    }

    private LocalDateTime startOf(Reservation reservation) {
        return LocalDateTime.of(reservation.getDate(), reservation.getStartTime());
    }

    private LocalDateTime endOf(Reservation reservation) {
        return LocalDateTime.of(reservation.getDate(), reservation.getEndTime());
    }

    private LocalDateTime startOf(CreateReservationRequest request) {
        return LocalDateTime.of(request.date(), request.startTime());
    }

    private LocalDateTime endOf(CreateReservationRequest request) {
        return LocalDateTime.of(request.date(), request.endTime());
    }
}

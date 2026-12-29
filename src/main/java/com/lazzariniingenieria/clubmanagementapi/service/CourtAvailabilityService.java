package com.lazzariniingenieria.clubmanagementapi.service;

import com.lazzariniingenieria.clubmanagementapi.dto.CourtAvailabilityResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OccupiedSlotResponse;
import com.lazzariniingenieria.clubmanagementapi.entity.Court;
import com.lazzariniingenieria.clubmanagementapi.entity.CourtBlock;
import com.lazzariniingenieria.clubmanagementapi.entity.Reservation;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationStatus;
import com.lazzariniingenieria.clubmanagementapi.repository.CourtBlockRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.CourtRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.ReservationRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CourtAvailabilityService {

    private final CourtRepository courtRepository;
    private final ReservationRepository reservationRepository;
    private final CourtBlockRepository courtBlockRepository;
    private final CourtBookingRules courtBookingRules;

    public List<CourtAvailabilityResponse> getAvailability(Long clubId, LocalDate date) {
        courtBookingRules.validateCourtsEnabled(clubId);
        List<Court> activeCourts = courtRepository.findByClubIdAndActiveTrueOrderByNameAsc(clubId);

        if (activeCourts.isEmpty()) {
            return List.of();
        }

        DayOccupancy occupancy = occupancyOf(courtIdsOf(activeCourts), date);
        List<CourtAvailabilityResponse> availability = new ArrayList<>();

        for (Court court : activeCourts) {
            availability.add(availabilityOf(court, occupancy));
        }

        return availability;
    }

    private DayOccupancy occupancyOf(List<Long> courtIds, LocalDate date) {
        List<Reservation> reservations = reservationRepository.findByCourtIdInAndDateAndStatusOrderByStartTimeAsc(courtIds, date,
                ReservationStatus.CONFIRMED);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime nextDayStart = dayStart.plusDays(1);
        List<CourtBlock> blocks = courtBlockRepository.findByCourtIdInAndStartsAtLessThanAndEndsAtGreaterThan(courtIds, nextDayStart,
                dayStart);

        return new DayOccupancy(dayStart, reservations, blocks);
    }

    private CourtAvailabilityResponse availabilityOf(Court court, DayOccupancy occupancy) {
        List<OccupiedSlotResponse> occupiedSlots = new ArrayList<>();

        for (Reservation reservation : occupancy.reservations()) {
            if (reservation.getCourtId().equals(court.getId())) {
                OccupiedSlotResponse reservedPart = new OccupiedSlotResponse(reservation.getStartTime(), reservation.getEndTime());
                addPartWithinOpeningHours(occupiedSlots, court, reservedPart);
            }
        }

        for (CourtBlock block : occupancy.blocks()) {
            if (block.getCourtId().equals(court.getId())) {
                addPartWithinOpeningHours(occupiedSlots, court, blockedPartOfTheDay(block, occupancy.dayStart()));
            }
        }

        occupiedSlots.sort(Comparator.comparing(OccupiedSlotResponse::startTime));

        return new CourtAvailabilityResponse(court.getId(), court.getName(), court.getType(), court.getOpeningTime(),
                court.getClosingTime(), occupiedSlots);
    }

    private OccupiedSlotResponse blockedPartOfTheDay(CourtBlock block, LocalDateTime dayStart) {
        boolean startsBeforeTheDay = block.getStartsAt().isBefore(dayStart);
        boolean endsAfterTheDay = !block.getEndsAt().isBefore(dayStart.plusDays(1));
        LocalTime startTime = startsBeforeTheDay ? LocalTime.MIN : block.getStartsAt().toLocalTime();
        LocalTime endTime = endsAfterTheDay ? LocalTime.MAX : block.getEndsAt().toLocalTime();

        return new OccupiedSlotResponse(startTime, endTime);
    }

    private void addPartWithinOpeningHours(List<OccupiedSlotResponse> occupiedSlots, Court court, OccupiedSlotResponse occupiedPart) {
        LocalTime startTime = latest(occupiedPart.startTime(), court.getOpeningTime());
        LocalTime endTime = earliest(occupiedPart.endTime(), court.getClosingTime());

        if (startTime.isBefore(endTime)) {
            occupiedSlots.add(new OccupiedSlotResponse(startTime, endTime));
        }
    }

    private List<Long> courtIdsOf(List<Court> courts) {
        List<Long> courtIds = new ArrayList<>();

        for (Court court : courts) {
            courtIds.add(court.getId());
        }

        return courtIds;
    }

    private LocalTime latest(LocalTime first, LocalTime second) {
        return first.isAfter(second) ? first : second;
    }

    private LocalTime earliest(LocalTime first, LocalTime second) {
        return first.isBefore(second) ? first : second;
    }

    private record DayOccupancy(LocalDateTime dayStart, List<Reservation> reservations, List<CourtBlock> blocks) {
    }
}

package com.lazzariniingenieria.clubmanagementapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lazzariniingenieria.clubmanagementapi.dto.CourtAvailabilityResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OccupiedSlotResponse;
import com.lazzariniingenieria.clubmanagementapi.entity.Court;
import com.lazzariniingenieria.clubmanagementapi.entity.CourtBlock;
import com.lazzariniingenieria.clubmanagementapi.entity.Reservation;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationStatus;
import com.lazzariniingenieria.clubmanagementapi.exception.InvalidReservationException;
import com.lazzariniingenieria.clubmanagementapi.repository.CourtBlockRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.CourtRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.ReservationRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CourtAvailabilityServiceTest {

    private static final Long CLUB_ID = 1L;
    private static final Long PADEL_COURT_ID = 3L;
    private static final Long TENNIS_COURT_ID = 4L;
    private static final LocalDate DAY = LocalDate.parse("2026-11-10");
    private static final LocalDateTime DAY_START = LocalDateTime.parse("2026-11-10T00:00:00");
    private static final LocalDateTime NEXT_DAY_START = LocalDateTime.parse("2026-11-11T00:00:00");

    @Mock
    private CourtRepository courtRepository;

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private CourtBlockRepository courtBlockRepository;

    @Mock
    private CourtBookingRules courtBookingRules;

    private CourtAvailabilityService courtAvailabilityService;

    @BeforeEach
    void setUp() {
        courtAvailabilityService = new CourtAvailabilityService(courtRepository, reservationRepository, courtBlockRepository,
                courtBookingRules);
    }

    @Test
    void shouldListEveryActiveCourtWithItsOpeningHours() {
        stubDay(List.of(padelCourt(), tennisCourt()), List.of(), List.of());

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        CourtAvailabilityResponse padel = new CourtAvailabilityResponse(PADEL_COURT_ID, "Padel 1", "Padel", LocalTime.parse("08:00"),
                LocalTime.parse("23:00"), List.of());
        CourtAvailabilityResponse tennis = new CourtAvailabilityResponse(TENNIS_COURT_ID, "Tenis 1", null, LocalTime.parse("09:00"),
                LocalTime.parse("21:00"), List.of());
        assertThat(availability).containsExactly(padel, tennis);
    }

    @Test
    void shouldMarkTheReservationsOfEachCourtAsOccupiedWithoutSayingWhose() {
        stubDay(List.of(padelCourt(), tennisCourt()), List.of(reservation(TENNIS_COURT_ID, "18:00", "19:00")), List.of());

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        assertThat(availability.get(0).occupiedSlots()).isEmpty();
        assertThat(availability.get(1).occupiedSlots()).containsExactly(slot("18:00", "19:00"));
    }

    @Test
    void shouldMarkABlockWithinTheDayAsOccupied() {
        CourtBlock block = block(LocalDateTime.parse("2026-11-10T10:00:00"), LocalDateTime.parse("2026-11-10T12:00:00"));
        stubDay(List.of(padelCourt()), List.of(), List.of(block));

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        assertThat(availability.get(0).occupiedSlots()).containsExactly(slot("10:00", "12:00"));
    }

    @Test
    void shouldCoverTheWholeOpeningHoursWhenABlockSpansTheEntireDay() {
        CourtBlock block = block(LocalDateTime.parse("2026-11-09T08:00:00"), LocalDateTime.parse("2026-11-12T23:59:00"));
        stubDay(List.of(padelCourt()), List.of(), List.of(block));

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        assertThat(availability.get(0).occupiedSlots()).containsExactly(slot("08:00", "23:00"));
    }

    @Test
    void shouldCutABlockThatStartsTheDayBeforeAtTheOpeningTime() {
        CourtBlock block = block(LocalDateTime.parse("2026-11-09T20:00:00"), LocalDateTime.parse("2026-11-10T11:00:00"));
        stubDay(List.of(padelCourt()), List.of(), List.of(block));

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        assertThat(availability.get(0).occupiedSlots()).containsExactly(slot("08:00", "11:00"));
    }

    @Test
    void shouldIgnoreTheBlockedPartOutsideTheOpeningHours() {
        CourtBlock block = block(LocalDateTime.parse("2026-11-10T02:00:00"), LocalDateTime.parse("2026-11-10T07:00:00"));
        stubDay(List.of(padelCourt()), List.of(), List.of(block));

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        assertThat(availability.get(0).occupiedSlots()).isEmpty();
    }

    @Test
    void shouldCutAReservationToTheOpeningHoursOfTheCourt() {
        stubDay(List.of(padelCourt()), List.of(reservation(PADEL_COURT_ID, "07:00", "09:00")), List.of());

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        assertThat(availability.get(0).occupiedSlots()).containsExactly(slot("08:00", "09:00"));
    }

    @Test
    void shouldIgnoreAReservationEntirelyOutsideTheOpeningHours() {
        stubDay(List.of(padelCourt()), List.of(reservation(PADEL_COURT_ID, "07:00", "08:00")), List.of());

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        assertThat(availability.get(0).occupiedSlots()).isEmpty();
    }

    @Test
    void shouldKeepAReservationThatStartedBeforeABlockThatCoversIt() {
        CourtBlock block = block(LocalDateTime.parse("2026-11-10T09:00:00"), LocalDateTime.parse("2026-11-10T20:00:00"));
        stubDay(List.of(padelCourt()), List.of(reservation(PADEL_COURT_ID, "10:00", "11:00")), List.of(block));

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        assertThat(availability.get(0).occupiedSlots()).containsExactly(slot("09:00", "20:00"), slot("10:00", "11:00"));
    }

    @Test
    void shouldSortReservationsAndBlocksByStartTime() {
        CourtBlock block = block(LocalDateTime.parse("2026-11-10T10:00:00"), LocalDateTime.parse("2026-11-10T12:00:00"));
        Reservation morning = reservation(PADEL_COURT_ID, "09:00", "10:00");
        Reservation evening = reservation(PADEL_COURT_ID, "18:00", "19:00");
        List<Reservation> reservations = List.of(morning, evening);
        stubDay(List.of(padelCourt()), reservations, List.of(block));

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        List<OccupiedSlotResponse> occupiedSlots = availability.get(0).occupiedSlots();
        assertThat(occupiedSlots).containsExactly(slot("09:00", "10:00"), slot("10:00", "12:00"), slot("18:00", "19:00"));
    }

    @Test
    void shouldReturnNoCourtsWithoutQueryingBookingsWhenTheClubHasNoActiveCourt() {
        when(courtRepository.findByClubIdAndActiveTrueOrderByNameAsc(CLUB_ID)).thenReturn(List.of());

        List<CourtAvailabilityResponse> availability = courtAvailabilityService.getAvailability(CLUB_ID, DAY);

        assertThat(availability).isEmpty();
        verifyNoInteractions(reservationRepository, courtBlockRepository);
    }

    @Test
    void shouldRejectTheAvailabilityWhenCourtsAreDisabled() {
        InvalidReservationException courtsDisabled = new InvalidReservationException("courts are not enabled for club 1");
        doThrow(courtsDisabled).when(courtBookingRules).validateCourtsEnabled(CLUB_ID);

        assertThatThrownBy(() -> courtAvailabilityService.getAvailability(CLUB_ID, DAY)).isInstanceOf(InvalidReservationException.class);

        verifyNoInteractions(courtRepository);
    }

    private void stubDay(List<Court> courts, List<Reservation> reservations, List<CourtBlock> blocks) {
        List<Long> courtIds = new ArrayList<>();

        for (Court court : courts) {
            courtIds.add(court.getId());
        }

        when(courtRepository.findByClubIdAndActiveTrueOrderByNameAsc(CLUB_ID)).thenReturn(courts);
        when(reservationRepository.findByCourtIdInAndDateAndStatusOrderByStartTimeAsc(courtIds, DAY, ReservationStatus.CONFIRMED))
                .thenReturn(reservations);
        when(courtBlockRepository.findByCourtIdInAndStartsAtLessThanAndEndsAtGreaterThan(courtIds, NEXT_DAY_START, DAY_START))
                .thenReturn(blocks);
    }

    private Court padelCourt() {
        return Court.builder()
                .id(PADEL_COURT_ID)
                .clubId(CLUB_ID)
                .name("Padel 1")
                .type("Padel")
                .openingTime(LocalTime.parse("08:00"))
                .closingTime(LocalTime.parse("23:00"))
                .build();
    }

    private Court tennisCourt() {
        return Court.builder()
                .id(TENNIS_COURT_ID)
                .clubId(CLUB_ID)
                .name("Tenis 1")
                .openingTime(LocalTime.parse("09:00"))
                .closingTime(LocalTime.parse("21:00"))
                .build();
    }

    private Reservation reservation(Long courtId, String startTime, String endTime) {
        return Reservation.builder()
                .courtId(courtId)
                .memberId(7L)
                .date(DAY)
                .startTime(LocalTime.parse(startTime))
                .endTime(LocalTime.parse(endTime))
                .status(ReservationStatus.CONFIRMED)
                .build();
    }

    private CourtBlock block(LocalDateTime startsAt, LocalDateTime endsAt) {
        return CourtBlock.builder()
                .courtId(PADEL_COURT_ID)
                .startsAt(startsAt)
                .endsAt(endsAt)
                .build();
    }

    private OccupiedSlotResponse slot(String startTime, String endTime) {
        return new OccupiedSlotResponse(LocalTime.parse(startTime), LocalTime.parse(endTime));
    }
}

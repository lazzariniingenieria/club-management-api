package com.lazzariniingenieria.clubmanagementapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lazzariniingenieria.clubmanagementapi.dto.CreateOwnReservationRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.CreateReservationRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationCreatedResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.ReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.entity.Court;
import com.lazzariniingenieria.clubmanagementapi.entity.Reservation;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationSource;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationStatus;
import com.lazzariniingenieria.clubmanagementapi.entity.UserRole;
import com.lazzariniingenieria.clubmanagementapi.exception.AccountNotLinkedToMemberException;
import com.lazzariniingenieria.clubmanagementapi.exception.InvalidReservationException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationAlreadyCancelledException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.mapper.ReservationMapper;
import com.lazzariniingenieria.clubmanagementapi.mapper.ReservationMapperImpl;
import com.lazzariniingenieria.clubmanagementapi.repository.CourtRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.ReservationRepository;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OwnReservationServiceTest {

    private static final Long CLUB_ID = 1L;
    private static final Long MEMBER_ID = 7L;
    private static final Long COURT_ID = 3L;
    private static final Long DEACTIVATED_COURT_ID = 4L;
    private static final String COURT_NAME = "Padel 1";
    private static final Long RESERVATION_ID = 20L;
    private static final LocalDate TODAY = LocalDate.parse("2026-11-09");
    private static final LocalDate TOMORROW = LocalDate.parse("2026-11-10");
    private static final Instant NOW = Instant.parse("2026-11-09T21:30:00Z");
    private static final Clock CLUB_CLOCK = Clock.fixed(NOW, ZoneId.of("America/Argentina/Buenos_Aires"));
    private static final AuthenticatedUser MEMBER_USER = new AuthenticatedUser(3L, CLUB_ID, UserRole.MEMBER, MEMBER_ID);
    private static final AuthenticatedUser SUPER_ADMIN_USER = new AuthenticatedUser(1L, CLUB_ID, UserRole.SUPER_ADMIN, null);
    private static final CreateOwnReservationRequest CREATE_REQUEST = new CreateOwnReservationRequest(COURT_ID, TOMORROW,
            LocalTime.parse("18:00"), LocalTime.parse("19:00"));

    @Mock
    private ReservationService reservationService;

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private CourtRepository courtRepository;

    @Mock
    private CourtBookingRules courtBookingRules;

    private final ReservationMapper reservationMapper = new ReservationMapperImpl();

    private OwnReservationService ownReservationService;

    @BeforeEach
    void setUp() {
        ownReservationService = new OwnReservationService(reservationService, reservationRepository, courtRepository, courtBookingRules,
                new LinkedMemberResolver(), reservationMapper, CLUB_CLOCK);
    }

    @Test
    void shouldListTheOwnReservationsFromTodayOnTheClubCalendar() {
        Reservation reservation = reservation(ReservationSource.MEMBER, TOMORROW, "18:00");
        when(reservationRepository.findByMemberIdAndDateGreaterThanEqualOrderByDateAscStartTimeAsc(MEMBER_ID, TODAY))
                .thenReturn(List.of(reservation));
        when(courtRepository.findAllById(Set.of(COURT_ID))).thenReturn(List.of(court(COURT_ID, COURT_NAME)));

        List<OwnReservationResponse> response = ownReservationService.listOwnReservations(MEMBER_USER);

        assertThat(response).containsExactly(new OwnReservationResponse(RESERVATION_ID, COURT_ID, COURT_NAME, ReservationSource.MEMBER,
                TOMORROW, LocalTime.parse("18:00"), LocalTime.parse("19:00"), ReservationStatus.CONFIRMED));
    }

    @Test
    void shouldNameTheCourtOfEachOwnReservationIncludingADeactivatedOne() {
        Reservation onActiveCourt = reservation(ReservationSource.MEMBER, TOMORROW, "18:00");
        Reservation onDeactivatedCourt = reservation(ReservationSource.MEMBER, TOMORROW, "20:00");
        onDeactivatedCourt.setCourtId(DEACTIVATED_COURT_ID);
        onDeactivatedCourt.setStatus(ReservationStatus.CANCELLED);
        Court deactivatedCourt = court(DEACTIVATED_COURT_ID, "Tenis 1");
        deactivatedCourt.setActive(false);
        when(reservationRepository.findByMemberIdAndDateGreaterThanEqualOrderByDateAscStartTimeAsc(MEMBER_ID, TODAY))
                .thenReturn(List.of(onActiveCourt, onDeactivatedCourt));
        when(courtRepository.findAllById(Set.of(COURT_ID, DEACTIVATED_COURT_ID)))
                .thenReturn(List.of(court(COURT_ID, COURT_NAME), deactivatedCourt));

        List<OwnReservationResponse> response = ownReservationService.listOwnReservations(MEMBER_USER);

        assertThat(response).extracting(OwnReservationResponse::courtName).containsExactly(COURT_NAME, "Tenis 1");
    }

    @Test
    void shouldReturnTheCourtNameOfTheRequestedReservation() {
        when(reservationService.requestReservation(any(), any())).thenReturn(requestedResponse());
        stubCourt();

        OwnReservationResponse response = ownReservationService.createOwnReservation(MEMBER_USER, CREATE_REQUEST);

        assertThat(response.courtName()).isEqualTo(COURT_NAME);
    }

    @Test
    void shouldReturnTheCourtNameOfTheCancelledReservation() {
        stubOwnReservation(reservation(ReservationSource.MEMBER, TOMORROW, "18:00"));
        when(reservationService.cancelReservation(MEMBER_USER, RESERVATION_ID)).thenReturn(cancelledResponse());
        stubCourt();

        OwnReservationResponse response = ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID);

        assertThat(response.courtName()).isEqualTo(COURT_NAME);
    }

    @Test
    void shouldRejectListingOwnReservationsWhenCourtsAreDisabled() {
        stubCourtsDisabled();

        assertThatThrownBy(() -> ownReservationService.listOwnReservations(MEMBER_USER)).isInstanceOf(InvalidReservationException.class);

        verifyNoInteractions(reservationRepository);
    }

    @Test
    void shouldRejectOwnReservationsWhenTheAccountIsNotLinkedToAMember() {
        assertThatThrownBy(() -> ownReservationService.listOwnReservations(SUPER_ADMIN_USER))
                .isInstanceOf(AccountNotLinkedToMemberException.class);

        verifyNoInteractions(courtBookingRules, reservationRepository);
    }

    @Test
    void shouldRequestTheReservationInTheNameOfTheMemberOfTheToken() {
        when(reservationService.requestReservation(any(), any())).thenReturn(requestedResponse());
        stubCourt();

        ownReservationService.createOwnReservation(MEMBER_USER, CREATE_REQUEST);

        ArgumentCaptor<CreateReservationRequest> requestCaptor = ArgumentCaptor.forClass(CreateReservationRequest.class);
        verify(reservationService).requestReservation(any(), requestCaptor.capture());
        assertThat(requestCaptor.getValue()).isEqualTo(new CreateReservationRequest(COURT_ID, MEMBER_ID, TOMORROW,
                LocalTime.parse("18:00"), LocalTime.parse("19:00")));
        verify(reservationService, never()).createReservation(any(), any());
    }

    @Test
    void shouldReturnThePendingReservationWithoutTheAuditOfWhoCreatedIt() {
        when(reservationService.requestReservation(any(), any())).thenReturn(requestedResponse());
        stubCourt();

        OwnReservationResponse response = ownReservationService.createOwnReservation(MEMBER_USER, CREATE_REQUEST);

        assertThat(response).isEqualTo(new OwnReservationResponse(RESERVATION_ID, COURT_ID, COURT_NAME, ReservationSource.MEMBER, TOMORROW,
                LocalTime.parse("18:00"), LocalTime.parse("19:00"), ReservationStatus.PENDING));
    }

    @ParameterizedTest
    @ValueSource(strings = {"18:00-19:00", "18:00-19:30", "18:30-20:30"})
    void shouldAcceptEveryAllowedDurationOnTheHalfHourGrid(String range) {
        when(reservationService.requestReservation(any(), any())).thenReturn(requestedResponse());
        stubCourt();

        ownReservationService.createOwnReservation(MEMBER_USER, ownRequest(range));

        verify(reservationService).requestReservation(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"18:15-19:15", "18:00-19:10", "18:00:30-19:00:30"})
    void shouldRejectAReservationOffTheHalfHourGrid(String range) {
        assertThatThrownBy(() -> ownReservationService.createOwnReservation(MEMBER_USER, ownRequest(range)))
                .isInstanceOf(InvalidReservationException.class)
                .hasMessage("reservation must start and end on a 30-minute mark");

        verifyNoInteractions(reservationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"18:00-18:30", "18:00-20:30", "19:00-18:00"})
    void shouldRejectADurationOtherThanOneHourOneAndAHalfOrTwo(String range) {
        assertThatThrownBy(() -> ownReservationService.createOwnReservation(MEMBER_USER, ownRequest(range)))
                .isInstanceOf(InvalidReservationException.class)
                .hasMessage("reservation must last 60, 90 or 120 minutes");

        verifyNoInteractions(reservationService);
    }

    @Test
    void shouldRejectBookingWhenTheAccountIsNotLinkedToAMember() {
        assertThatThrownBy(() -> ownReservationService.createOwnReservation(SUPER_ADMIN_USER, CREATE_REQUEST))
                .isInstanceOf(AccountNotLinkedToMemberException.class);

        verifyNoInteractions(reservationService);
    }

    @Test
    void shouldCancelAnOwnOneOffReservationThatHasNotStarted() {
        stubOwnReservation(reservation(ReservationSource.MEMBER, TOMORROW, "18:00"));
        when(reservationService.cancelReservation(MEMBER_USER, RESERVATION_ID)).thenReturn(cancelledResponse());
        stubCourt();

        OwnReservationResponse response = ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID);

        assertThat(response.status()).isEqualTo(ReservationStatus.CANCELLED);
    }

    @Test
    void shouldAnswerNotFoundWhenCancellingAReservationOfAnotherMember() {
        when(reservationRepository.findByIdAndMemberId(RESERVATION_ID, MEMBER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID))
                .isInstanceOf(ReservationNotFoundException.class);

        verify(reservationService, never()).cancelReservation(any(), any());
    }

    @Test
    void shouldRejectCancellingAnOccurrenceOfARecurringSlot() {
        stubOwnReservation(reservation(ReservationSource.RECURRING, TOMORROW, "18:00"));

        assertThatThrownBy(() -> ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID))
                .isInstanceOf(InvalidReservationException.class)
                .hasMessage("reservation 20 belongs to a recurring slot: ask the club to cancel it");

        verify(reservationService, never()).cancelReservation(any(), any());
    }

    @Test
    void shouldRejectCancellingAReservationThatAlreadyStarted() {
        stubOwnReservation(reservation(ReservationSource.MEMBER, TODAY, "18:00"));

        assertThatThrownBy(() -> ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID))
                .isInstanceOf(InvalidReservationException.class)
                .hasMessage("reservation 20 has already started");

        verify(reservationService, never()).cancelReservation(any(), any());
    }

    @Test
    void shouldRejectCancellingAReservationThatStartsRightNow() {
        stubOwnReservation(reservation(ReservationSource.MEMBER, TODAY, "18:30"));

        assertThatThrownBy(() -> ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID))
                .isInstanceOf(InvalidReservationException.class)
                .hasMessage("reservation 20 has already started");

        verify(reservationService, never()).cancelReservation(any(), any());
    }

    @Test
    void shouldAllowCancellingAReservationThatStartsLaterToday() {
        stubOwnReservation(reservation(ReservationSource.MEMBER, TODAY, "19:00"));
        when(reservationService.cancelReservation(MEMBER_USER, RESERVATION_ID)).thenReturn(cancelledResponse());
        stubCourt();

        ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID);

        verify(reservationService).cancelReservation(MEMBER_USER, RESERVATION_ID);
    }

    @Test
    void shouldLetTheMemberWithdrawAPendingReservation() {
        Reservation pending = reservation(ReservationSource.MEMBER, TOMORROW, "18:00");
        pending.setStatus(ReservationStatus.PENDING);
        stubOwnReservation(pending);
        when(reservationService.cancelReservation(MEMBER_USER, RESERVATION_ID)).thenReturn(cancelledResponse());
        stubCourt();

        OwnReservationResponse response = ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID);

        assertThat(response.status()).isEqualTo(ReservationStatus.CANCELLED);
    }

    @Test
    void shouldReportAnAlreadyCancelledReservationBeforeItsStart() {
        Reservation cancelled = reservation(ReservationSource.MEMBER, TODAY, "08:00");
        cancelled.setStatus(ReservationStatus.CANCELLED);
        stubOwnReservation(cancelled);

        assertThatThrownBy(() -> ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID))
                .isInstanceOf(ReservationAlreadyCancelledException.class);
    }

    @Test
    void shouldRejectCancellingWhenCourtsAreDisabled() {
        stubCourtsDisabled();

        assertThatThrownBy(() -> ownReservationService.cancelOwnReservation(MEMBER_USER, RESERVATION_ID))
                .isInstanceOf(InvalidReservationException.class);

        verifyNoInteractions(reservationRepository, reservationService);
    }

    private void stubCourtsDisabled() {
        InvalidReservationException courtsDisabled = new InvalidReservationException("courts are not enabled for club 1");
        doThrow(courtsDisabled).when(courtBookingRules).validateCourtsEnabled(CLUB_ID);
    }

    private void stubCourt() {
        when(courtRepository.findById(COURT_ID)).thenReturn(Optional.of(court(COURT_ID, COURT_NAME)));
    }

    private Court court(Long courtId, String name) {
        return Court.builder()
                .id(courtId)
                .clubId(CLUB_ID)
                .name(name)
                .active(true)
                .build();
    }

    private void stubOwnReservation(Reservation reservation) {
        when(reservationRepository.findByIdAndMemberId(RESERVATION_ID, MEMBER_ID)).thenReturn(Optional.of(reservation));
    }

    private Reservation reservation(ReservationSource source, LocalDate date, String startTime) {
        LocalTime start = LocalTime.parse(startTime);

        return Reservation.builder()
                .id(RESERVATION_ID)
                .courtId(COURT_ID)
                .memberId(MEMBER_ID)
                .source(source)
                .date(date)
                .startTime(start)
                .endTime(start.plusHours(1))
                .status(ReservationStatus.CONFIRMED)
                .build();
    }

    private CreateOwnReservationRequest ownRequest(String range) {
        String[] startAndEnd = range.split("-");
        LocalTime startTime = LocalTime.parse(startAndEnd[0]);
        LocalTime endTime = LocalTime.parse(startAndEnd[1]);

        return new CreateOwnReservationRequest(COURT_ID, TOMORROW, startTime, endTime);
    }

    private ReservationCreatedResponse requestedResponse() {
        ReservationResponse reservation = reservationResponse(ReservationStatus.PENDING);

        return new ReservationCreatedResponse(reservation, 0);
    }

    private ReservationResponse cancelledResponse() {
        return reservationResponse(ReservationStatus.CANCELLED);
    }

    private ReservationResponse reservationResponse(ReservationStatus status) {
        return new ReservationResponse(RESERVATION_ID, COURT_ID, MEMBER_ID, ReservationSource.MEMBER, null, null, TOMORROW,
                LocalTime.parse("18:00"), LocalTime.parse("19:00"), status, Instant.parse("2026-11-09T12:00:00Z"), 3L, null, null, null,
                null);
    }
}

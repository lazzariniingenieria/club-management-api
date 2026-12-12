package com.lazzariniingenieria.clubmanagementapi.controller;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lazzariniingenieria.clubmanagementapi.config.SecurityConfig;
import com.lazzariniingenieria.clubmanagementapi.dto.CourtAvailabilityResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.CreateOwnReservationRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.FamilyMemberResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OccupiedSlotResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnPaymentResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnPaymentsResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnProfileResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.entity.PaymentMethod;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationSource;
import com.lazzariniingenieria.clubmanagementapi.entity.ReservationStatus;
import com.lazzariniingenieria.clubmanagementapi.entity.UserRole;
import com.lazzariniingenieria.clubmanagementapi.exception.AccountNotLinkedToMemberException;
import com.lazzariniingenieria.clubmanagementapi.exception.InvalidReservationException;
import com.lazzariniingenieria.clubmanagementapi.exception.ReservationNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import com.lazzariniingenieria.clubmanagementapi.security.JwtService;
import com.lazzariniingenieria.clubmanagementapi.service.AccountSessionService;
import com.lazzariniingenieria.clubmanagementapi.service.CourtAvailabilityService;
import com.lazzariniingenieria.clubmanagementapi.service.MemberService;
import com.lazzariniingenieria.clubmanagementapi.service.OwnReservationService;
import com.lazzariniingenieria.clubmanagementapi.service.PaymentService;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(MeController.class)
@Import(SecurityConfig.class)
class MeControllerTest {

    private static final Long CLUB_ID = 1L;
    private static final Long MEMBER_ID = 7L;
    private static final String FIXTURES_PATH = "fixtures/own-reservation/";
    private static final AuthenticatedUser MEMBER_USER = new AuthenticatedUser(3L, CLUB_ID, UserRole.MEMBER, MEMBER_ID);
    private static final AuthenticatedUser ADMIN_MEMBER_USER = new AuthenticatedUser(5L, CLUB_ID, UserRole.ADMIN, MEMBER_ID);
    private static final AuthenticatedUser SUPER_ADMIN_USER = new AuthenticatedUser(1L, CLUB_ID, UserRole.SUPER_ADMIN, null);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;

    @MockitoBean
    private OwnReservationService ownReservationService;

    @MockitoBean
    private CourtAvailabilityService courtAvailabilityService;

    @MockitoBean
    private MemberService memberService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private AccountSessionService accountSessionService;

    @Test
    void shouldReturnTheOwnProfileWithTheFamilyGroupWhenRequesterIsAMember() throws Exception {
        OwnProfileResponse profile = new OwnProfileResponse(MEMBER_ID, "Marcos", "Gomez", "30111222", 4L, "Familia Gomez",
                List.of(new FamilyMemberResponse(8L, "Lucía", "Gomez")));
        when(memberService.getOwnProfile(MEMBER_USER)).thenReturn(profile);

        mockMvc.perform(get("/api/me").with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId", is(7)))
                .andExpect(jsonPath("$.firstName", is("Marcos")))
                .andExpect(jsonPath("$.lastName", is("Gomez")))
                .andExpect(jsonPath("$.dni", is("30111222")))
                .andExpect(jsonPath("$.familyGroupId", is(4)))
                .andExpect(jsonPath("$.familyGroupName", is("Familia Gomez")))
                .andExpect(jsonPath("$.familyMembers.length()", is(1)))
                .andExpect(jsonPath("$.familyMembers[0].memberId", is(8)))
                .andExpect(jsonPath("$.familyMembers[0].firstName", is("Lucía")))
                .andExpect(jsonPath("$.familyMembers[0].lastName", is("Gomez")));
    }

    @Test
    void shouldReturnTheOwnProfileWithoutFamilyGroupWhenTheMemberHasNone() throws Exception {
        OwnProfileResponse profile = new OwnProfileResponse(MEMBER_ID, "Marcos", "Gomez", null, null, null, List.of());
        when(memberService.getOwnProfile(ADMIN_MEMBER_USER)).thenReturn(profile);

        mockMvc.perform(get("/api/me").with(authenticatedAs(ADMIN_MEMBER_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dni", nullValue()))
                .andExpect(jsonPath("$.familyGroupId", nullValue()))
                .andExpect(jsonPath("$.familyGroupName", nullValue()))
                .andExpect(jsonPath("$.familyMembers.length()", is(0)));
    }

    @Test
    void shouldReturnNotFoundForTheOwnProfileWhenTheAccountIsNotLinkedToAMember() throws Exception {
        when(memberService.getOwnProfile(SUPER_ADMIN_USER)).thenThrow(new AccountNotLinkedToMemberException(1L));

        mockMvc.perform(get("/api/me").with(authenticatedAs(SUPER_ADMIN_USER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message", is("account 1 is not linked to a member")));
    }

    @Test
    void shouldReturnUnauthorizedWhenReadingTheOwnProfileWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized());

        verify(memberService, never()).getOwnProfile(any());
    }

    @Test
    void shouldReturnTheOwnPaymentsAndAccountStatusWhenRequesterIsAMember() throws Exception {
        when(paymentService.getOwnPayments(MEMBER_USER)).thenReturn(ownPaymentsResponse());

        mockMvc.perform(get("/api/me/payments").with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastPeriodCovered", is("2026-07-01")))
                .andExpect(jsonPath("$.daysOverdue", is(12)))
                .andExpect(jsonPath("$.unpaidPeriods.length()", is(1)))
                .andExpect(jsonPath("$.unpaidPeriods[0]", is("2026-08-01")))
                .andExpect(jsonPath("$.payments.length()", is(1)))
                .andExpect(jsonPath("$.payments[0].id", is(10)))
                .andExpect(jsonPath("$.payments[0].amount", is(15000.00)))
                .andExpect(jsonPath("$.payments[0].paidAt", is("2026-07-03T14:00:00Z")))
                .andExpect(jsonPath("$.payments[0].periodCovered", is("2026-07-01")))
                .andExpect(jsonPath("$.payments[0].paymentMethod", is("CASH")));
    }

    @Test
    void shouldNotExposeWhoRecordedOrVoidedThePaymentToTheMember() throws Exception {
        when(paymentService.getOwnPayments(MEMBER_USER)).thenReturn(ownPaymentsResponse());

        mockMvc.perform(get("/api/me/payments").with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payments[0].recordedByUserId").doesNotExist())
                .andExpect(jsonPath("$.payments[0].voidedByUserId").doesNotExist())
                .andExpect(jsonPath("$.payments[0].voidReason").doesNotExist());
    }

    @Test
    void shouldReturnTheOwnPaymentsWhenRequesterIsAnAdminWhoIsAlsoAMember() throws Exception {
        when(paymentService.getOwnPayments(ADMIN_MEMBER_USER)).thenReturn(ownPaymentsResponse());

        mockMvc.perform(get("/api/me/payments").with(authenticatedAs(ADMIN_MEMBER_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payments.length()", is(1)));
    }

    @Test
    void shouldReturnNotFoundWhenTheAccountIsNotLinkedToAMember() throws Exception {
        when(paymentService.getOwnPayments(SUPER_ADMIN_USER)).thenThrow(new AccountNotLinkedToMemberException(1L));

        mockMvc.perform(get("/api/me/payments").with(authenticatedAs(SUPER_ADMIN_USER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message", is("account 1 is not linked to a member")));
    }

    @Test
    void shouldReturnUnauthorizedWhenListingOwnPaymentsWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/me/payments"))
                .andExpect(status().isUnauthorized());

        verify(paymentService, never()).getOwnPayments(any());
    }

    @Test
    void shouldListTheOwnReservationsOfTheMember() throws Exception {
        when(ownReservationService.listOwnReservations(MEMBER_USER)).thenReturn(List.of(ownReservation(ReservationStatus.CONFIRMED)));

        mockMvc.perform(get("/api/me/reservations").with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id", is(20)))
                .andExpect(jsonPath("$[0].courtId", is(3)))
                .andExpect(jsonPath("$[0].courtName", is("Padel 1")))
                .andExpect(jsonPath("$[0].source", is("MEMBER")))
                .andExpect(jsonPath("$[0].date", is("2026-11-10")))
                .andExpect(jsonPath("$[0].startTime", is("18:00:00")))
                .andExpect(jsonPath("$[0].endTime", is("19:00:00")))
                .andExpect(jsonPath("$[0].status", is("CONFIRMED")))
                .andExpect(jsonPath("$[0].createdByUserId").doesNotExist())
                .andExpect(jsonPath("$[0].memberId").doesNotExist());
    }

    @Test
    void shouldCreateAnOwnReservation() throws Exception {
        String requestBody = readFixture("create-own-reservation-request-valid.json");
        CreateOwnReservationRequest expectedRequest = new CreateOwnReservationRequest(3L, LocalDate.parse("2026-11-10"),
                LocalTime.parse("18:00"), LocalTime.parse("19:00"));
        OwnReservationResponse created = ownReservation(ReservationStatus.CONFIRMED);
        when(ownReservationService.createOwnReservation(MEMBER_USER, expectedRequest)).thenReturn(created);

        mockMvc.perform(post("/api/me/reservations")
                        .with(authenticatedAs(MEMBER_USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(20)));
    }

    @Test
    void shouldRejectAnOwnReservationWithoutCourt() throws Exception {
        String requestBody = readFixture("create-own-reservation-request-missing-court.json");

        mockMvc.perform(post("/api/me/reservations")
                        .with(authenticatedAs(MEMBER_USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0]", is("courtId: courtId is required")));

        verify(ownReservationService, never()).createOwnReservation(any(), any());
    }

    @Test
    void shouldCancelAnOwnReservation() throws Exception {
        when(ownReservationService.cancelOwnReservation(MEMBER_USER, 20L)).thenReturn(ownReservation(ReservationStatus.CANCELLED));

        mockMvc.perform(patch("/api/me/reservations/{reservationId}/cancel", 20L).with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CANCELLED")));
    }

    @Test
    void shouldAnswerNotFoundWhenCancellingAReservationThatIsNotOwn() throws Exception {
        when(ownReservationService.cancelOwnReservation(MEMBER_USER, 20L)).thenThrow(new ReservationNotFoundException(20L));

        mockMvc.perform(patch("/api/me/reservations/{reservationId}/cancel", 20L).with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldAnswerBadRequestWhenCancellingAnOccurrenceOfARecurringSlot() throws Exception {
        String message = "reservation 20 belongs to a recurring slot: ask the club to cancel it";
        when(ownReservationService.cancelOwnReservation(MEMBER_USER, 20L)).thenThrow(new InvalidReservationException(message));

        mockMvc.perform(patch("/api/me/reservations/{reservationId}/cancel", 20L).with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is(message)));
    }

    @Test
    void shouldReturnTheCourtAvailabilityOfTheDay() throws Exception {
        CourtAvailabilityResponse court = new CourtAvailabilityResponse(3L, "Padel 1", "Padel", LocalTime.parse("08:00"),
                LocalTime.parse("23:00"), List.of(new OccupiedSlotResponse(LocalTime.parse("18:00"), LocalTime.parse("19:00"))));
        when(courtAvailabilityService.getAvailability(CLUB_ID, LocalDate.parse("2026-11-10"))).thenReturn(List.of(court));

        mockMvc.perform(get("/api/me/courts/availability").param("date", "2026-11-10").with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].courtId", is(3)))
                .andExpect(jsonPath("$[0].name", is("Padel 1")))
                .andExpect(jsonPath("$[0].openingTime", is("08:00:00")))
                .andExpect(jsonPath("$[0].closingTime", is("23:00:00")))
                .andExpect(jsonPath("$[0].occupiedSlots[0].startTime", is("18:00:00")))
                .andExpect(jsonPath("$[0].occupiedSlots[0].endTime", is("19:00:00")));
    }

    @Test
    void shouldRejectTheCourtAvailabilityWithoutDate() throws Exception {
        mockMvc.perform(get("/api/me/courts/availability").with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0]", is("date: date is required")));

        verify(courtAvailabilityService, never()).getAvailability(any(), any());
    }

    @Test
    void shouldRejectTheCourtAvailabilityWithAMalformedDate() throws Exception {
        mockMvc.perform(get("/api/me/courts/availability").param("date", "10/11/2026").with(authenticatedAs(MEMBER_USER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0]", is("date: invalid value")));

        verify(courtAvailabilityService, never()).getAvailability(any(), any());
    }

    @Test
    void shouldReturnUnauthorizedWhenBookingWithoutAuthentication() throws Exception {
        String requestBody = readFixture("create-own-reservation-request-valid.json");

        mockMvc.perform(post("/api/me/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isUnauthorized());

        verify(ownReservationService, never()).createOwnReservation(any(), any());
    }

    private OwnReservationResponse ownReservation(ReservationStatus status) {
        return new OwnReservationResponse(20L, 3L, "Padel 1", ReservationSource.MEMBER, LocalDate.parse("2026-11-10"),
                LocalTime.parse("18:00"), LocalTime.parse("19:00"), status);
    }

    private String readFixture(String fileName) throws IOException {
        String resourcePath = FIXTURES_PATH + fileName;

        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
            byte[] fileBytes = inputStream.readAllBytes();

            return new String(fileBytes, StandardCharsets.UTF_8);
        }
    }

    private OwnPaymentsResponse ownPaymentsResponse() {
        OwnPaymentResponse payment = new OwnPaymentResponse(10L, new BigDecimal("15000.00"), Instant.parse("2026-07-03T14:00:00Z"),
                LocalDate.parse("2026-07-01"), PaymentMethod.CASH);

        return new OwnPaymentsResponse(LocalDate.parse("2026-07-01"), 12, List.of(LocalDate.parse("2026-08-01")), List.of(payment));
    }

    private RequestPostProcessor authenticatedAs(AuthenticatedUser principal) {
        String roleAuthority = "ROLE_" + principal.role().name();

        return authentication(new UsernamePasswordAuthenticationToken(principal, null, List.of(new SimpleGrantedAuthority(roleAuthority))));
    }
}

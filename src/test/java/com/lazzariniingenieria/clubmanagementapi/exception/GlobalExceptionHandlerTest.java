package com.lazzariniingenieria.clubmanagementapi.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lazzariniingenieria.clubmanagementapi.dto.ApiErrorDto;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler globalExceptionHandler;

    @BeforeEach
    void setUp() {
        globalExceptionHandler = new GlobalExceptionHandler();
    }

    @Test
    void shouldReturnUnauthorizedWithExceptionMessageWhenCredentialsAreInvalid() {
        InvalidCredentialsException exception = new InvalidCredentialsException();

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleInvalidCredentials(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(body.status()).isEqualTo(401);
        assertThat(body.error()).isEqualTo("Unauthorized");
        assertThat(body.message()).isEqualTo("Invalid dni or password");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnUnauthorizedWithExceptionMessageWhenRefreshTokenIsInvalid() {
        InvalidRefreshTokenException exception = new InvalidRefreshTokenException();

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleInvalidRefreshToken(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(body.status()).isEqualTo(401);
        assertThat(body.message()).isEqualTo("Invalid or expired refresh token");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnBadRequestWhenRequestBodyIsMalformed() {
        HttpMessageNotReadableException exception = new HttpMessageNotReadableException("JSON parse error", mock(HttpInputMessage.class));

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleMalformedRequestBody(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.status()).isEqualTo(400);
        assertThat(body.message()).isEqualTo("Malformed request body");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnBadRequestWithFieldDetailsWhenValidationFails() {
        FieldError dniError = new FieldError("loginRequest", "dni", "must not be blank");
        FieldError clubIdError = new FieldError("loginRequest", "clubId", "must not be null");
        BindingResult bindingResult = mock(BindingResult.class);
        when(bindingResult.getFieldErrors()).thenReturn(List.of(dniError, clubIdError));
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(mock(MethodParameter.class), bindingResult);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleValidation(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.message()).isEqualTo("Validation failed");
        assertThat(body.details()).containsExactly("dni: must not be blank", "clubId: must not be null");
    }

    @Test
    void shouldHideConversionInternalsWhenAFieldFailsToBind() {
        FieldError bindingFailure = new FieldError("paymentSearchRequest", "paymentMethod", "CHEQUE", true, null, null,
                "Failed to convert value of type 'java.lang.String' to required type 'com.example.PaymentMethod'");
        BindingResult bindingResult = mock(BindingResult.class);
        when(bindingResult.getFieldErrors()).thenReturn(List.of(bindingFailure));
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(mock(MethodParameter.class), bindingResult);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleValidation(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().details()).containsExactly("paymentMethod: invalid value");
    }

    @Test
    void shouldReturnEmptyDetailsWhenValidationFailsWithNoFieldErrors() {
        BindingResult bindingResult = mock(BindingResult.class);
        when(bindingResult.getFieldErrors()).thenReturn(List.of());
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(mock(MethodParameter.class), bindingResult);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleValidation(exception);

        assertThat(response.getBody().details()).isEmpty();
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenDniIsDuplicated() {
        DuplicateDniException exception = new DuplicateDniException("30111222");

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleDuplicateDni(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.message()).isEqualTo("dni 30111222 is already in use in this club");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenMemberNameIsDuplicated() {
        DuplicateMemberNameException exception = new DuplicateMemberNameException("Marcos", "Gomez");

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleDuplicateMemberName(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.message()).isEqualTo("a member named Marcos Gomez already exists in this club");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnNotFoundWithExceptionMessageWhenAdminDoesNotExist() {
        AdminNotFoundException exception = new AdminNotFoundException(42L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleAdminNotFound(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.status()).isEqualTo(404);
        assertThat(body.message()).isEqualTo("Admin 42 not found");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnNotFoundWithExceptionMessageWhenMemberDoesNotExist() {
        MemberNotFoundException exception = new MemberNotFoundException(42L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleMemberNotFound(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.status()).isEqualTo(404);
        assertThat(body.message()).isEqualTo("Member 42 not found");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnNotFoundWithExceptionMessageWhenMemberHasNoMemberAccount() {
        MemberAccountNotFoundException exception = new MemberAccountNotFoundException(34L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleMemberAccountNotFound(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.status()).isEqualTo(404);
        assertThat(body.error()).isEqualTo("Not Found");
        assertThat(body.message()).isEqualTo("member 34 has no member account");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnBadRequestWithExceptionMessageWhenMemberAccountCannotBeCreated() {
        InvalidMemberAccountException exception = new InvalidMemberAccountException("member 34 has no dni");

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleInvalidMemberAccount(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.status()).isEqualTo(400);
        assertThat(body.error()).isEqualTo("Bad Request");
        assertThat(body.message()).isEqualTo("member 34 has no dni");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenMemberAlreadyHasAnAccount() {
        MemberAlreadyHasAccountException exception = new MemberAlreadyHasAccountException(34L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleMemberAlreadyHasAccount(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.error()).isEqualTo("Conflict");
        assertThat(body.message()).isEqualTo("member 34 already has an account");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenTheMemberAccountMustBePromoted() {
        MemberAccountMustBePromotedException exception = new MemberAccountMustBePromotedException(34L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleMemberAccountMustBePromoted(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.message()).isEqualTo("member 34 already has a member account: promote it to admin instead of creating a new one");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnNotFoundWithExceptionMessageWhenFamilyGroupDoesNotExist() {
        FamilyGroupNotFoundException exception = new FamilyGroupNotFoundException(42L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleFamilyGroupNotFound(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.status()).isEqualTo(404);
        assertThat(body.message()).isEqualTo("Family group 42 not found");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnBadRequestWithExceptionMessageWhenPaidByMemberIsNotInFamilyGroup() {
        PaidByMemberNotInFamilyGroupException exception = new PaidByMemberNotInFamilyGroupException(2L, 1L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handlePaidByMemberNotInFamilyGroup(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.status()).isEqualTo(400);
        assertThat(body.message()).isEqualTo("Member 2 is not in the same family group as member 1");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnBadRequestWithExceptionMessageWhenPeriodsCoveredAreDuplicated() {
        DuplicatePeriodCoveredException exception = new DuplicatePeriodCoveredException(7L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleDuplicatePeriodCovered(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.status()).isEqualTo(400);
        assertThat(body.message()).isEqualTo("periodsCovered of memberId 7 must not contain duplicate dates");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnNotFoundWithExceptionMessageWhenPaymentDoesNotExist() {
        PaymentNotFoundException exception = new PaymentNotFoundException(42L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handlePaymentNotFound(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.message()).isEqualTo("Payment 42 not found");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenAMemberAlreadyBelongsToAFamilyGroup() {
        MemberAlreadyInFamilyGroupException exception = new MemberAlreadyInFamilyGroupException(List.of(10L, 11L));

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleMemberAlreadyInFamilyGroup(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(body.message()).isEqualTo("Member(s) [10, 11] already belong to a family group");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenPeriodIsAlreadyPaid() {
        PeriodAlreadyPaidException exception = new PeriodAlreadyPaidException(42L, List.of(LocalDate.parse("2026-07-01")));

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handlePeriodAlreadyPaid(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.message()).isEqualTo("memberId 42 already has a payment for period(s): [2026-07-01]");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenPaymentIsAlreadyVoided() {
        PaymentAlreadyVoidedException exception = new PaymentAlreadyVoidedException(42L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handlePaymentAlreadyVoided(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.message()).isEqualTo("Payment 42 is already voided");
    }

    @Test
    void shouldReturnNotFoundWithExceptionMessageWhenClubDoesNotExist() {
        ClubNotFoundException exception = new ClubNotFoundException(1L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleClubNotFound(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.message()).isEqualTo("Club 1 not found");
    }

    @Test
    void shouldReturnNotFoundWithExceptionMessageWhenCourtDoesNotExist() {
        CourtNotFoundException exception = new CourtNotFoundException(42L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleCourtNotFound(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.message()).isEqualTo("Court 42 not found");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnNotFoundWithExceptionMessageWhenReservationDoesNotExist() {
        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleReservationNotFound(new ReservationNotFoundException(20L));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().message()).isEqualTo("Reservation 20 not found");
    }

    @Test
    void shouldReturnBadRequestWithExceptionMessageWhenReservationIsInvalid() {
        InvalidReservationException exception = new InvalidReservationException("reservation cannot start in the past");

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleInvalidReservation(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().message()).isEqualTo("reservation cannot start in the past");
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenReservationSlotIsTaken() {
        ReservationSlotTakenException exception = new ReservationSlotTakenException("court 3 is blocked at that time");

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleReservationSlotTaken(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().message()).isEqualTo("court 3 is blocked at that time");
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenReservationIsAlreadyCancelled() {
        ReservationAlreadyCancelledException exception = new ReservationAlreadyCancelledException(20L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleReservationAlreadyCancelled(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().message()).isEqualTo("Reservation 20 is already cancelled");
    }

    @Test
    void shouldReturnNotFoundWithExceptionMessageWhenCourtBlockDoesNotExist() {
        CourtBlockNotFoundException exception = new CourtBlockNotFoundException(8L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleCourtBlockNotFound(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.message()).isEqualTo("Court block 8 not found");
    }

    @Test
    void shouldReturnConflictWithExceptionMessageWhenCourtNameIsDuplicated() {
        DuplicateCourtNameException exception = new DuplicateCourtNameException("Cancha 1");

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleDuplicateCourtName(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(body.message()).isEqualTo("court name Cancha 1 is already in use in this club");
    }

    @Test
    void shouldReturnBadRequestWithExceptionMessageWhenCourtHoursAreInverted() {
        InvalidCourtHoursException exception = new InvalidCourtHoursException(LocalTime.of(23, 0), LocalTime.of(8, 0));

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleInvalidCourtHours(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.message()).isEqualTo("closingTime 08:00 must be after openingTime 23:00");
    }

    @Test
    void shouldReturnBadRequestWithExceptionMessageWhenDateRangeIsInverted() {
        InvalidDateRangeException exception = new InvalidDateRangeException(LocalDate.parse("2026-07-01"), LocalDate.parse("2026-06-01"));

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleInvalidDateRange(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.message()).isEqualTo("from 2026-07-01 must not be after to 2026-06-01");
    }

    @Test
    void shouldReturnBadRequestNamingTheParameterWhenItCannotBeParsed() {
        MethodArgumentTypeMismatchException exception = new MethodArgumentTypeMismatchException("abc", Long.class, "paymentId",
                mock(MethodParameter.class), new NumberFormatException("abc"));

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleArgumentTypeMismatch(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.message()).isEqualTo("Invalid value for parameter paymentId");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnNotFoundWhenThePathDoesNotExist() {
        NoResourceFoundException exception = new NoResourceFoundException(HttpMethod.GET, "/api/clubs/nope", "api/clubs/nope");

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleUnknownPath(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.status()).isEqualTo(404);
        assertThat(body.message()).isEqualTo("Resource not found");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnMethodNotAllowedNamingTheMethodWhenThePathDoesNotSupportIt() {
        HttpRequestMethodNotSupportedException exception = new HttpRequestMethodNotSupportedException("DELETE", List.of("GET", "PUT"));

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleUnsupportedMethod(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(body.status()).isEqualTo(405);
        assertThat(body.message()).isEqualTo("Method DELETE is not supported for this path");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnUnsupportedMediaTypeWhenTheBodyIsNotJson() {
        HttpMediaTypeNotSupportedException exception = new HttpMediaTypeNotSupportedException(MediaType.TEXT_PLAIN,
                List.of(MediaType.APPLICATION_JSON));

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleUnsupportedMediaType(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(body.status()).isEqualTo(415);
        assertThat(body.message()).isEqualTo("Unsupported content type");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnConflictWithGenericMessageWhenDatabaseConstraintIsViolated() {
        DataIntegrityViolationException exception = new DataIntegrityViolationException("constraint violated");

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleDataIntegrityViolation(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.message()).isEqualTo("Request violates a database constraint");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnInternalServerErrorWithGenericMessageWhenExceptionIsUnexpected() {
        RuntimeException exception = new RuntimeException("boom");

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleUnexpectedError(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(body.status()).isEqualTo(500);
        assertThat(body.message()).isEqualTo("Unexpected error");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnNotFoundWhenTheAccountIsNotLinkedToAMember() {
        AccountNotLinkedToMemberException exception = new AccountNotLinkedToMemberException(1L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleAccountNotLinkedToMember(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.status()).isEqualTo(404);
        assertThat(body.message()).isEqualTo("account 1 is not linked to a member");
        assertThat(body.details()).isEmpty();
    }

    @Test
    void shouldReturnBadRequestWhenLinkingAMemberToAnInactiveAdmin() {
        InactiveAdminCannotBeLinkedException exception = new InactiveAdminCannotBeLinkedException(10L);

        ResponseEntity<ApiErrorDto> response = globalExceptionHandler.handleInactiveAdminCannotBeLinked(exception);
        ApiErrorDto body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.status()).isEqualTo(400);
        assertThat(body.message()).isEqualTo("admin 10 is inactive: reactivate it before linking it to a member");
        assertThat(body.details()).isEmpty();
    }
}

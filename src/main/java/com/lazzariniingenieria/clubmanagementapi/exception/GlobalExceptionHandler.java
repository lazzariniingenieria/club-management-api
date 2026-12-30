package com.lazzariniingenieria.clubmanagementapi.exception;

import com.lazzariniingenieria.clubmanagementapi.dto.ApiErrorDto;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    private static final String INVALID_VALUE_MESSAGE = "invalid value";

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ApiErrorDto> handleInvalidCredentials(InvalidCredentialsException exception) {
        log.warn("Login attempt rejected: {}", exception.getMessage());

        return buildResponse(HttpStatus.UNAUTHORIZED, exception.getMessage(), List.of());
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ApiErrorDto> handleInvalidRefreshToken(InvalidRefreshTokenException exception) {
        log.warn("Refresh attempt rejected: {}", exception.getMessage());

        return buildResponse(HttpStatus.UNAUTHORIZED, exception.getMessage(), List.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorDto> handleMalformedRequestBody(HttpMessageNotReadableException exception) {
        log.warn("Rejected request with a malformed body: {}", exception.getMessage());

        return buildResponse(HttpStatus.BAD_REQUEST, "Malformed request body", List.of());
    }

    @ExceptionHandler(DuplicateDniException.class)
    public ResponseEntity<ApiErrorDto> handleDuplicateDni(DuplicateDniException exception) {
        log.warn("Rejected request due to duplicate dni: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(DuplicateMemberNameException.class)
    public ResponseEntity<ApiErrorDto> handleDuplicateMemberName(DuplicateMemberNameException exception) {
        log.warn("Rejected request due to duplicate member name: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(AdminNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handleAdminNotFound(AdminNotFoundException exception) {
        log.warn("Admin lookup failed: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(InactiveAdminCannotBeLinkedException.class)
    public ResponseEntity<ApiErrorDto> handleInactiveAdminCannotBeLinked(InactiveAdminCannotBeLinkedException exception) {
        log.warn("Rejected linking a member to an inactive admin: {}", exception.getMessage());

        return buildResponse(HttpStatus.BAD_REQUEST, exception.getMessage(), List.of());
    }

    @ExceptionHandler(MemberNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handleMemberNotFound(MemberNotFoundException exception) {
        log.warn("Member lookup failed: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(MemberAccountNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handleMemberAccountNotFound(MemberAccountNotFoundException exception) {
        log.warn("Member account lookup failed: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(InvalidMemberAccountException.class)
    public ResponseEntity<ApiErrorDto> handleInvalidMemberAccount(InvalidMemberAccountException exception) {
        log.warn("Rejected member account operation: {}", exception.getMessage());

        return buildResponse(HttpStatus.BAD_REQUEST, exception.getMessage(), List.of());
    }

    @ExceptionHandler(MemberAlreadyHasAccountException.class)
    public ResponseEntity<ApiErrorDto> handleMemberAlreadyHasAccount(MemberAlreadyHasAccountException exception) {
        log.warn("Rejected member account creation for a member that already has one: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(MemberAccountMustBePromotedException.class)
    public ResponseEntity<ApiErrorDto> handleMemberAccountMustBePromoted(MemberAccountMustBePromotedException exception) {
        log.warn("Rejected admin creation for a member that already has a member account: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(FamilyGroupNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handleFamilyGroupNotFound(FamilyGroupNotFoundException exception) {
        log.warn("Family group lookup failed: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(MemberAlreadyInFamilyGroupException.class)
    public ResponseEntity<ApiErrorDto> handleMemberAlreadyInFamilyGroup(MemberAlreadyInFamilyGroupException exception) {
        log.warn("Rejected family group creation with already grouped member(s): {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(PaidByMemberNotInFamilyGroupException.class)
    public ResponseEntity<ApiErrorDto> handlePaidByMemberNotInFamilyGroup(PaidByMemberNotInFamilyGroupException exception) {
        log.warn("Rejected payment due to family group mismatch: {}", exception.getMessage());

        return buildResponse(HttpStatus.BAD_REQUEST, exception.getMessage(), List.of());
    }

    @ExceptionHandler(DuplicatePeriodCoveredException.class)
    public ResponseEntity<ApiErrorDto> handleDuplicatePeriodCovered(DuplicatePeriodCoveredException exception) {
        log.warn("Rejected payment due to duplicate periods covered: {}", exception.getMessage());

        return buildResponse(HttpStatus.BAD_REQUEST, exception.getMessage(), List.of());
    }

    @ExceptionHandler(PeriodAlreadyPaidException.class)
    public ResponseEntity<ApiErrorDto> handlePeriodAlreadyPaid(PeriodAlreadyPaidException exception) {
        log.warn("Rejected payment due to period(s) already paid: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(PaymentNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handlePaymentNotFound(PaymentNotFoundException exception) {
        log.warn("Payment lookup failed: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(PaymentAlreadyVoidedException.class)
    public ResponseEntity<ApiErrorDto> handlePaymentAlreadyVoided(PaymentAlreadyVoidedException exception) {
        log.warn("Rejected void of an already voided payment: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(AccountNotLinkedToMemberException.class)
    public ResponseEntity<ApiErrorDto> handleAccountNotLinkedToMember(AccountNotLinkedToMemberException exception) {
        log.warn("Own data requested by an account without a member: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(ClubNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handleClubNotFound(ClubNotFoundException exception) {
        log.error("Club from a valid token has no club row: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(CourtNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handleCourtNotFound(CourtNotFoundException exception) {
        log.warn("Court lookup failed: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(CourtBlockNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handleCourtBlockNotFound(CourtBlockNotFoundException exception) {
        log.warn("Court block lookup failed: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(CourtBlockAffectsUnseenReservationsException.class)
    public ResponseEntity<ApiErrorDto> handleCourtBlockAffectsUnseenReservations(CourtBlockAffectsUnseenReservationsException exception) {
        log.warn("Rejected court block that would cancel unseen reservations: {}", exception.getUnseenReservations());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), exception.getUnseenReservations());
    }

    @ExceptionHandler(ReservationNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handleReservationNotFound(ReservationNotFoundException exception) {
        log.warn("Reservation lookup failed: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(InvalidReservationException.class)
    public ResponseEntity<ApiErrorDto> handleInvalidReservation(InvalidReservationException exception) {
        log.warn("Rejected invalid reservation: {}", exception.getMessage());

        return buildResponse(HttpStatus.BAD_REQUEST, exception.getMessage(), List.of());
    }

    @ExceptionHandler(ReservationSlotTakenException.class)
    public ResponseEntity<ApiErrorDto> handleReservationSlotTaken(ReservationSlotTakenException exception) {
        log.warn("Rejected reservation of a taken slot: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(ReservationAlreadyCancelledException.class)
    public ResponseEntity<ApiErrorDto> handleReservationAlreadyCancelled(ReservationAlreadyCancelledException exception) {
        log.warn("Rejected cancellation of an already cancelled reservation: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(ReservationStatusConflictException.class)
    public ResponseEntity<ApiErrorDto> handleReservationStatusConflict(ReservationStatusConflictException exception) {
        log.warn("Rejected a change the status of the reservation does not allow: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(RecurringSlotNotFoundException.class)
    public ResponseEntity<ApiErrorDto> handleRecurringSlotNotFound(RecurringSlotNotFoundException exception) {
        log.warn("Recurring slot lookup failed: {}", exception.getMessage());

        return buildResponse(HttpStatus.NOT_FOUND, exception.getMessage(), List.of());
    }

    @ExceptionHandler(RecurringSlotConflictException.class)
    public ResponseEntity<ApiErrorDto> handleRecurringSlotConflict(RecurringSlotConflictException exception) {
        log.warn("Rejected recurring slot with conflicting dates: {}", exception.getConflicts());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), exception.getConflicts());
    }

    @ExceptionHandler(RecurringSlotAlreadyInactiveException.class)
    public ResponseEntity<ApiErrorDto> handleRecurringSlotAlreadyInactive(RecurringSlotAlreadyInactiveException exception) {
        log.warn("Rejected deactivation of an already inactive recurring slot: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(DuplicateCourtNameException.class)
    public ResponseEntity<ApiErrorDto> handleDuplicateCourtName(DuplicateCourtNameException exception) {
        log.warn("Rejected request due to duplicate court name: {}", exception.getMessage());

        return buildResponse(HttpStatus.CONFLICT, exception.getMessage(), List.of());
    }

    @ExceptionHandler(InvalidCourtHoursException.class)
    public ResponseEntity<ApiErrorDto> handleInvalidCourtHours(InvalidCourtHoursException exception) {
        log.warn("Rejected court with invalid hours: {}", exception.getMessage());

        return buildResponse(HttpStatus.BAD_REQUEST, exception.getMessage(), List.of());
    }

    @ExceptionHandler(InvalidDateRangeException.class)
    public ResponseEntity<ApiErrorDto> handleInvalidDateRange(InvalidDateRangeException exception) {
        log.warn("Rejected request with an invalid date range: {}", exception.getMessage());

        return buildResponse(HttpStatus.BAD_REQUEST, exception.getMessage(), List.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorDto> handleArgumentTypeMismatch(MethodArgumentTypeMismatchException exception) {
        log.warn("Rejected request with an unparseable parameter '{}': {}", exception.getName(), exception.getValue());
        String message = "Invalid value for parameter " + exception.getName();

        return buildResponse(HttpStatus.BAD_REQUEST, message, List.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorDto> handleUnknownPath(NoResourceFoundException exception) {
        log.warn("Rejected request to an unknown path: {} {}", exception.getHttpMethod(), exception.getResourcePath());

        return buildResponse(HttpStatus.NOT_FOUND, "Resource not found", List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorDto> handleUnsupportedMethod(HttpRequestMethodNotSupportedException exception) {
        log.warn("Rejected request with an unsupported method: {}", exception.getMethod());
        String message = "Method " + exception.getMethod() + " is not supported for this path";

        return buildResponse(HttpStatus.METHOD_NOT_ALLOWED, message, List.of());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorDto> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException exception) {
        log.warn("Rejected request with an unsupported content type: {}", exception.getContentType());

        return buildResponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported content type", List.of());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorDto> handleDataIntegrityViolation(DataIntegrityViolationException exception) {
        log.warn("Rejected request due to a database constraint violation", exception);

        return buildResponse(HttpStatus.CONFLICT, "Request violates a database constraint", List.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorDto> handleValidation(MethodArgumentNotValidException exception) {
        List<FieldError> fieldErrors = exception.getBindingResult().getFieldErrors();
        List<String> details = new ArrayList<>();

        for (FieldError fieldError : fieldErrors) {
            String fieldName = fieldError.getField();
            String errorMessage = fieldError.isBindingFailure() ? INVALID_VALUE_MESSAGE : fieldError.getDefaultMessage();
            String detail = fieldName + ": " + errorMessage;
            details.add(detail);
        }

        return buildResponse(HttpStatus.BAD_REQUEST, "Validation failed", details);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorDto> handleUnexpectedError(Exception exception) {
        log.error("Unexpected error while handling request", exception);

        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", List.of());
    }

    private ResponseEntity<ApiErrorDto> buildResponse(HttpStatus status, String message, List<String> details) {
        ApiErrorDto body = new ApiErrorDto(Instant.now(), status.value(), status.getReasonPhrase(), message, details);

        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }
}

package com.lazzariniingenieria.clubmanagementapi.controller;

import com.lazzariniingenieria.clubmanagementapi.dto.CourtAvailabilityRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.CourtAvailabilityResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.CreateOwnReservationRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnPaymentsResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnProfileResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnReservationResponse;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import com.lazzariniingenieria.clubmanagementapi.service.CourtAvailabilityService;
import com.lazzariniingenieria.clubmanagementapi.service.MemberService;
import com.lazzariniingenieria.clubmanagementapi.service.OwnReservationService;
import com.lazzariniingenieria.clubmanagementapi.service.PaymentService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class MeController {

    private final PaymentService paymentService;
    private final OwnReservationService ownReservationService;
    private final CourtAvailabilityService courtAvailabilityService;
    private final MemberService memberService;

    @GetMapping
    public ResponseEntity<OwnProfileResponse> getOwnProfile(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        OwnProfileResponse response = memberService.getOwnProfile(currentUser);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/payments")
    public ResponseEntity<OwnPaymentsResponse> getOwnPayments(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        OwnPaymentsResponse response = paymentService.getOwnPayments(currentUser);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/reservations")
    public ResponseEntity<List<OwnReservationResponse>> listOwnReservations(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        List<OwnReservationResponse> response = ownReservationService.listOwnReservations(currentUser);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/reservations")
    public ResponseEntity<OwnReservationResponse> createOwnReservation(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                                       @Valid @RequestBody CreateOwnReservationRequest request) {
        OwnReservationResponse response = ownReservationService.createOwnReservation(currentUser, request);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PatchMapping("/reservations/{reservationId}/cancel")
    public ResponseEntity<OwnReservationResponse> cancelOwnReservation(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                                       @PathVariable Long reservationId) {
        OwnReservationResponse response = ownReservationService.cancelOwnReservation(currentUser, reservationId);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/courts/availability")
    public ResponseEntity<List<CourtAvailabilityResponse>> getCourtAvailability(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                                                @Valid @ModelAttribute CourtAvailabilityRequest request) {
        List<CourtAvailabilityResponse> response = courtAvailabilityService.getAvailability(currentUser.clubId(), request.date());

        return ResponseEntity.ok(response);
    }
}

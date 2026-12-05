package com.lazzariniingenieria.clubmanagementapi.exception;

public class ReservationStatusConflictException extends RuntimeException {

    public ReservationStatusConflictException(String message) {
        super(message);
    }
}

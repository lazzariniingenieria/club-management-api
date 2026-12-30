package com.lazzariniingenieria.clubmanagementapi.repository;

import java.time.LocalDate;

public interface MemberPaidPeriod {

    Long getMemberId();

    LocalDate getPeriodCovered();
}

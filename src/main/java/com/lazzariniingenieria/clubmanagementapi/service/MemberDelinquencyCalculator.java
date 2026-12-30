package com.lazzariniingenieria.clubmanagementapi.service;

import com.lazzariniingenieria.clubmanagementapi.entity.Member;
import com.lazzariniingenieria.clubmanagementapi.entity.Payment;
import com.lazzariniingenieria.clubmanagementapi.repository.MemberPaidPeriod;
import com.lazzariniingenieria.clubmanagementapi.repository.PaymentRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MemberDelinquencyCalculator {

    private final PaymentRepository paymentRepository;
    private final Clock clubClock;

    public long daysOverdue(Member member) {
        Map<Long, Set<LocalDate>> paidPeriodsByMember = paidPeriodsByMember(List.of(member));

        return daysOverdue(member, paidPeriodsByMember.get(member.getId()));
    }

    public long daysOverdue(Member member, Set<LocalDate> paidPeriods) {
        LocalDate firstUnpaidPeriod = firstUnpaidPeriod(member, paidPeriods);
        long daysSinceFirstUnpaidPeriod = ChronoUnit.DAYS.between(firstUnpaidPeriod, LocalDate.now(clubClock));

        return Math.max(0, daysSinceFirstUnpaidPeriod);
    }

    public List<LocalDate> unpaidPeriods(Member member, Set<LocalDate> paidPeriods) {
        List<LocalDate> unpaidPeriods = new ArrayList<>();

        if (daysOverdue(member, paidPeriods) == 0) {
            return unpaidPeriods;
        }

        LocalDate currentPeriod = LocalDate.now(clubClock).withDayOfMonth(1);
        LocalDate period = firstUnpaidPeriod(member, paidPeriods);

        while (!period.isAfter(currentPeriod)) {
            if (!paidPeriods.contains(period)) {
                unpaidPeriods.add(period);
            }

            period = period.plusMonths(1);
        }

        return unpaidPeriods;
    }

    public Map<Long, Set<LocalDate>> paidPeriodsByMember(List<Member> members) {
        Map<Long, Set<LocalDate>> paidPeriodsByMember = new HashMap<>();
        List<Long> memberIds = new ArrayList<>();

        for (Member member : members) {
            paidPeriodsByMember.put(member.getId(), new HashSet<>());
            memberIds.add(member.getId());
        }

        if (memberIds.isEmpty()) {
            return paidPeriodsByMember;
        }

        for (MemberPaidPeriod paidPeriod : paymentRepository.findPaidPeriodsByMemberIds(memberIds)) {
            Set<LocalDate> memberPaidPeriods = paidPeriodsByMember.get(paidPeriod.getMemberId());
            memberPaidPeriods.add(monthOf(paidPeriod.getPeriodCovered()));
        }

        return paidPeriodsByMember;
    }

    public Set<LocalDate> paidPeriodsOf(List<Payment> activePayments) {
        Set<LocalDate> paidPeriods = new HashSet<>();

        for (Payment payment : activePayments) {
            paidPeriods.add(monthOf(payment.getPeriodCovered()));
        }

        return paidPeriods;
    }

    private LocalDate firstUnpaidPeriod(Member member, Set<LocalDate> paidPeriods) {
        LocalDate period = monthOf(member.getJoinedAt());

        while (paidPeriods.contains(period)) {
            period = period.plusMonths(1);
        }

        return period;
    }

    private LocalDate monthOf(LocalDate date) {
        return date.withDayOfMonth(1);
    }
}

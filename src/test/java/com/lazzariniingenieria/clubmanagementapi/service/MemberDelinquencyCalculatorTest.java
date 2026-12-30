package com.lazzariniingenieria.clubmanagementapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lazzariniingenieria.clubmanagementapi.entity.Member;
import com.lazzariniingenieria.clubmanagementapi.entity.Payment;
import com.lazzariniingenieria.clubmanagementapi.repository.MemberPaidPeriod;
import com.lazzariniingenieria.clubmanagementapi.repository.PaymentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MemberDelinquencyCalculatorTest {

    private static final Long MEMBER_ID = 10L;
    private static final Long OTHER_MEMBER_ID = 11L;
    private static final ZoneId CLUB_TIME_ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final Clock NOVEMBER_9 = Clock.fixed(Instant.parse("2026-11-09T15:00:00Z"), CLUB_TIME_ZONE);
    private static final LocalDate JOINED_IN_JULY = LocalDate.parse("2026-07-10");

    @Mock
    private PaymentRepository paymentRepository;

    @Test
    void shouldCountDaysSinceTheFirstUnpaidMonthAfterJoining() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        long daysOverdue = calculator.daysOverdue(member(), months("2026-07-01", "2026-08-01"));

        assertThat(daysOverdue).isEqualTo(69);
    }

    @Test
    void shouldCountDaysSinceASkippedMonthEvenWhenLaterMonthsArePaid() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        long daysOverdue = calculator.daysOverdue(member(), months("2026-07-01", "2026-09-01", "2026-10-01", "2026-11-01"));

        assertThat(daysOverdue).isEqualTo(100);
    }

    @Test
    void shouldCountDaysSinceTheMonthTheMemberJoinedWhenTheyNeverPaid() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        long daysOverdue = calculator.daysOverdue(member(), months());

        assertThat(daysOverdue).isEqualTo(131);
    }

    @Test
    void shouldCountDaysSinceTheMonthTheMemberJoinedWhenOnlyAMonthBeforeJoiningIsPaid() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        long daysOverdue = calculator.daysOverdue(member(), months("2026-06-01"));

        assertThat(daysOverdue).isEqualTo(131);
    }

    @Test
    void shouldReportZeroDaysOverdueWhenEveryMonthSinceJoiningIsPaid() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        long daysOverdue = calculator.daysOverdue(member(), monthsFromJulyTo("2026-11-01"));

        assertThat(daysOverdue).isZero();
    }

    @Test
    void shouldReportZeroDaysOverdueWhenFutureMonthsArePaidToo() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        long daysOverdue = calculator.daysOverdue(member(), monthsFromJulyTo("2027-02-01"));

        assertThat(daysOverdue).isZero();
    }

    @Test
    void shouldCountDaysOnTheCalendarOfTheClubAndNotOfTheServer() {
        Clock lateOnNovember30InTheClub = Clock.fixed(Instant.parse("2026-12-01T01:00:00Z"), CLUB_TIME_ZONE);
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, lateOnNovember30InTheClub);

        long daysOverdue = calculator.daysOverdue(member(), monthsFromJulyTo("2026-10-01"));

        assertThat(daysOverdue).isEqualTo(29);
    }

    @Test
    void shouldMakeAMemberWhoSkippedJanuaryToMarchOverdueSinceJanuaryEvenAfterPayingApril() {
        Clock may10InTheClub = Clock.fixed(Instant.parse("2026-05-10T15:00:00Z"), CLUB_TIME_ZONE);
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, may10InTheClub);
        Member joinedInJanuary = Member.builder().id(MEMBER_ID).joinedAt(LocalDate.parse("2026-01-05")).build();
        Set<LocalDate> onlyAprilPaid = months("2026-04-01");

        long daysOverdue = calculator.daysOverdue(joinedInJanuary, onlyAprilPaid);
        List<LocalDate> unpaidPeriods = calculator.unpaidPeriods(joinedInJanuary, onlyAprilPaid);

        assertThat(daysOverdue).isEqualTo(129);
        assertThat(unpaidPeriods).containsExactly(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-02-01"),
                LocalDate.parse("2026-03-01"), LocalDate.parse("2026-05-01"));
    }

    @Test
    void shouldListEveryUnpaidMonthUpToTheCurrentOneSkippingThePaidOnes() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        List<LocalDate> unpaidPeriods = calculator.unpaidPeriods(member(), months("2026-07-01", "2026-09-01"));

        assertThat(unpaidPeriods).containsExactly(LocalDate.parse("2026-08-01"), LocalDate.parse("2026-10-01"),
                LocalDate.parse("2026-11-01"));
    }

    @Test
    void shouldListTheMonthsSinceJoiningForAMemberWhoNeverPaid() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        List<LocalDate> unpaidPeriods = calculator.unpaidPeriods(member(), months());

        assertThat(unpaidPeriods).containsExactly(LocalDate.parse("2026-07-01"), LocalDate.parse("2026-08-01"),
                LocalDate.parse("2026-09-01"), LocalDate.parse("2026-10-01"), LocalDate.parse("2026-11-01"));
    }

    @Test
    void shouldListNoUnpaidMonthWhenEveryMonthSinceJoiningIsPaid() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        List<LocalDate> unpaidPeriods = calculator.unpaidPeriods(member(), monthsFromJulyTo("2026-11-01"));

        assertThat(unpaidPeriods).isEmpty();
    }

    @Test
    void shouldListNoUnpaidMonthOnTheFirstDayOfTheMonthAfterTheLastPaidOne() {
        Clock firstOfNovemberInTheClub = Clock.fixed(Instant.parse("2026-11-01T15:00:00Z"), CLUB_TIME_ZONE);
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, firstOfNovemberInTheClub);

        List<LocalDate> unpaidPeriods = calculator.unpaidPeriods(member(), monthsFromJulyTo("2026-10-01"));

        assertThat(unpaidPeriods).isEmpty();
    }

    @Test
    void shouldListTheUnpaidMonthsOnTheCalendarOfTheClubAndNotOfTheServer() {
        Clock lateOnNovember30InTheClub = Clock.fixed(Instant.parse("2026-12-01T01:00:00Z"), CLUB_TIME_ZONE);
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, lateOnNovember30InTheClub);

        List<LocalDate> unpaidPeriods = calculator.unpaidPeriods(member(), monthsFromJulyTo("2026-10-01"));

        assertThat(unpaidPeriods).containsExactly(LocalDate.parse("2026-11-01"));
    }

    @Test
    void shouldLookUpThePaidMonthsOfASingleMember() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);
        when(paymentRepository.findPaidPeriodsByMemberIds(List.of(MEMBER_ID))).thenReturn(List.of(paidPeriod(MEMBER_ID, "2026-07-01"),
                paidPeriod(MEMBER_ID, "2026-08-01"), paidPeriod(MEMBER_ID, "2026-09-01"), paidPeriod(MEMBER_ID, "2026-10-01")));

        long daysOverdue = calculator.daysOverdue(member());

        assertThat(daysOverdue).isEqualTo(8);
    }

    @Test
    void shouldGroupThePaidMonthsByMemberWithAnEmptySetForMembersWhoNeverPaid() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);
        Member otherMember = Member.builder().id(OTHER_MEMBER_ID).joinedAt(JOINED_IN_JULY).build();
        when(paymentRepository.findPaidPeriodsByMemberIds(List.of(MEMBER_ID, OTHER_MEMBER_ID)))
                .thenReturn(List.of(paidPeriod(MEMBER_ID, "2026-07-01"), paidPeriod(MEMBER_ID, "2026-09-01")));

        Map<Long, Set<LocalDate>> paidPeriodsByMember = calculator.paidPeriodsByMember(List.of(member(), otherMember));

        assertThat(paidPeriodsByMember).containsOnly(Map.entry(MEMBER_ID, months("2026-07-01", "2026-09-01")),
                Map.entry(OTHER_MEMBER_ID, months()));
    }

    @Test
    void shouldCountAStoredPeriodThatIsNotTheFirstDayAsItsWholeMonth() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);
        when(paymentRepository.findPaidPeriodsByMemberIds(List.of(MEMBER_ID))).thenReturn(List.of(paidPeriod(MEMBER_ID, "2026-07-15")));

        Map<Long, Set<LocalDate>> paidPeriodsByMember = calculator.paidPeriodsByMember(List.of(member()));

        assertThat(paidPeriodsByMember.get(MEMBER_ID)).containsExactly(LocalDate.parse("2026-07-01"));
    }

    @Test
    void shouldNotQueryPaymentsWhenThereAreNoMembers() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);

        Map<Long, Set<LocalDate>> paidPeriodsByMember = calculator.paidPeriodsByMember(List.of());

        assertThat(paidPeriodsByMember).isEmpty();
        verifyNoInteractions(paymentRepository);
    }

    @Test
    void shouldTakeThePaidMonthsFromAlreadyLoadedPaymentsAsWholeMonths() {
        MemberDelinquencyCalculator calculator = new MemberDelinquencyCalculator(paymentRepository, NOVEMBER_9);
        Payment july = Payment.builder().memberId(MEMBER_ID).periodCovered(LocalDate.parse("2026-07-01")).build();
        Payment augustMidMonth = Payment.builder().memberId(MEMBER_ID).periodCovered(LocalDate.parse("2026-08-20")).build();

        Set<LocalDate> paidPeriods = calculator.paidPeriodsOf(List.of(july, augustMidMonth));

        assertThat(paidPeriods).containsExactlyInAnyOrder(LocalDate.parse("2026-07-01"), LocalDate.parse("2026-08-01"));
        verifyNoInteractions(paymentRepository);
    }

    private Member member() {
        return Member.builder().id(MEMBER_ID).joinedAt(JOINED_IN_JULY).build();
    }

    private Set<LocalDate> months(String... periods) {
        Set<LocalDate> months = new HashSet<>();

        for (String period : periods) {
            months.add(LocalDate.parse(period));
        }

        return months;
    }

    private Set<LocalDate> monthsFromJulyTo(String lastPeriod) {
        Set<LocalDate> months = new HashSet<>();
        LocalDate period = LocalDate.parse("2026-07-01");

        while (!period.isAfter(LocalDate.parse(lastPeriod))) {
            months.add(period);
            period = period.plusMonths(1);
        }

        return months;
    }

    private MemberPaidPeriod paidPeriod(Long memberId, String periodCovered) {
        return new MemberPaidPeriod() {
            @Override
            public Long getMemberId() {
                return memberId;
            }

            @Override
            public LocalDate getPeriodCovered() {
                return LocalDate.parse(periodCovered);
            }
        };
    }
}

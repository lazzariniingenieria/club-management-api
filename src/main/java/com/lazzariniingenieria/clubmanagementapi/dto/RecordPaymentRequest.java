package com.lazzariniingenieria.clubmanagementapi.dto;

import com.lazzariniingenieria.clubmanagementapi.entity.PaymentMethod;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RecordPaymentRequest(@NotNull(message = "memberId is required") Long memberId,

                                    Long paidByMemberId,

                                    @NotNull(message = "amount is required")
                                    @Positive(message = "amount must be greater than zero")
                                    @Digits(integer = 8, fraction = 2,
                                            message = "amount must have at most 8 integer digits and 2 decimal places")
                                    BigDecimal amount,

                                    @NotEmpty(message = "periodsCovered must contain at least one period")
                                    List<@NotNull LocalDate> periodsCovered,

                                    @NotNull(message = "paymentMethod is required")
                                    PaymentMethod paymentMethod) {

    @AssertTrue(message = "each period must be the first day of its month")
    public boolean isPeriodsCoveredOnFirstDayOfMonth() {
        if (periodsCovered == null) {
            return true;
        }

        for (LocalDate periodCovered : periodsCovered) {
            boolean notOnFirstDay = periodCovered != null && periodCovered.getDayOfMonth() != 1;

            if (notOnFirstDay) {
                return false;
            }
        }

        return true;
    }
}

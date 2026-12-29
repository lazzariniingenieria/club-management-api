package com.lazzariniingenieria.clubmanagementapi.exception;

public class MemberAccountMustBePromotedException extends RuntimeException {

    public MemberAccountMustBePromotedException(Long memberId) {
        super("member " + memberId + " already has a member account: promote it to admin instead of creating a new one");
    }
}

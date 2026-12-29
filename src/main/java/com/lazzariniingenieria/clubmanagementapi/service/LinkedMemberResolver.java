package com.lazzariniingenieria.clubmanagementapi.service;

import com.lazzariniingenieria.clubmanagementapi.exception.AccountNotLinkedToMemberException;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import org.springframework.stereotype.Component;

@Component
public class LinkedMemberResolver {

    public Long linkedMemberIdOf(AuthenticatedUser currentUser) {
        if (currentUser.memberId() == null) {
            throw new AccountNotLinkedToMemberException(currentUser.userAccountId());
        }

        return currentUser.memberId();
    }
}

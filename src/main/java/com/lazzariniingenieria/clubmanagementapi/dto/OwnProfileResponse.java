package com.lazzariniingenieria.clubmanagementapi.dto;

import java.util.List;

public record OwnProfileResponse(Long memberId, String firstName, String lastName, String dni, Long familyGroupId,
        String familyGroupName, List<FamilyMemberResponse> familyMembers) {
}

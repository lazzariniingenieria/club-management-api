package com.lazzariniingenieria.clubmanagementapi.service;

import com.lazzariniingenieria.clubmanagementapi.dto.CreateMemberRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.FamilyMemberResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.MemberResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnProfileResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.UpdateMemberRequest;
import com.lazzariniingenieria.clubmanagementapi.entity.FamilyGroup;
import com.lazzariniingenieria.clubmanagementapi.entity.Member;
import com.lazzariniingenieria.clubmanagementapi.entity.MemberStatus;
import com.lazzariniingenieria.clubmanagementapi.exception.DuplicateDniException;
import com.lazzariniingenieria.clubmanagementapi.exception.DuplicateMemberNameException;
import com.lazzariniingenieria.clubmanagementapi.exception.FamilyGroupNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.exception.MemberNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.mapper.MemberMapper;
import com.lazzariniingenieria.clubmanagementapi.repository.FamilyGroupRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.MemberRepository;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class MemberService {

    private final MemberRepository memberRepository;
    private final MemberMapper memberMapper;
    private final FamilyGroupRepository familyGroupRepository;
    private final ReservationService reservationService;
    private final RecurringSlotService recurringSlotService;
    private final MemberAccountService memberAccountService;
    private final LinkedMemberResolver linkedMemberResolver;
    private final Clock clubClock;

    public MemberResponse createMember(AuthenticatedUser currentUser, CreateMemberRequest request) {
        Long clubId = currentUser.clubId();
        String dni = dniOrNullWhenBlank(request.dni());
        boolean dniInUse = dni != null && memberRepository.existsByClubIdAndDni(clubId, dni);

        if (dniInUse) {
            throw new DuplicateDniException(dni);
        }

        validateFullNameAvailable(clubId, request.firstName(), request.lastName());

        if (request.familyGroupId() != null) {
            validateFamilyGroupExists(clubId, request.familyGroupId());
        }

        Instant now = Instant.now();
        Member member = Member.builder()
                .clubId(clubId)
                .firstName(request.firstName())
                .lastName(request.lastName())
                .dni(dni)
                .phone(request.phone())
                .email(request.email())
                .familyGroupId(request.familyGroupId())
                .joinedAt(LocalDate.now(clubClock))
                .status(MemberStatus.ACTIVE)
                .createdAt(now)
                .updatedAt(now)
                .createdByUserId(currentUser.userAccountId())
                .updatedByUserId(currentUser.userAccountId())
                .build();

        Member savedMember = memberRepository.save(member);
        log.info("Created member memberId={} for clubId={}", savedMember.getId(), clubId);

        return memberMapper.toResponse(savedMember);
    }

    public List<MemberResponse> listMembers(Long clubId) {
        List<Member> members = memberRepository.findByClubIdOrderByCreatedAtDesc(clubId);

        return memberMapper.toResponseList(members);
    }

    public MemberResponse getMember(Long clubId, Long memberId) {
        Member member = findMemberOrThrow(clubId, memberId);

        return memberMapper.toResponse(member);
    }

    public OwnProfileResponse getOwnProfile(AuthenticatedUser currentUser) {
        Long clubId = currentUser.clubId();
        Long memberId = linkedMemberResolver.linkedMemberIdOf(currentUser);
        Member member = findMemberOrThrow(clubId, memberId);
        Long familyGroupId = member.getFamilyGroupId();

        if (familyGroupId == null) {
            return new OwnProfileResponse(memberId, member.getFirstName(), member.getLastName(), member.getDni(), null, null, List.of());
        }

        FamilyGroup familyGroup = familyGroupRepository
                .findByIdAndClubId(familyGroupId, clubId)
                .orElseThrow(() -> new FamilyGroupNotFoundException(familyGroupId));
        List<Member> groupMembers = memberRepository.findByClubIdAndFamilyGroupIdOrderByLastNameAscFirstNameAsc(clubId, familyGroupId);
        List<FamilyMemberResponse> familyMembers = new ArrayList<>();

        for (Member groupMember : groupMembers) {
            boolean isTheMemberItself = groupMember.getId().equals(memberId);

            if (!isTheMemberItself) {
                familyMembers.add(new FamilyMemberResponse(groupMember.getId(), groupMember.getFirstName(), groupMember.getLastName()));
            }
        }

        return new OwnProfileResponse(memberId, member.getFirstName(), member.getLastName(), member.getDni(), familyGroupId,
                familyGroup.getName(), familyMembers);
    }

    @Transactional
    public MemberResponse updateMember(AuthenticatedUser currentUser, Long memberId, UpdateMemberRequest request) {
        Long clubId = currentUser.clubId();
        Member member = findMemberOrThrow(clubId, memberId);
        String dni = dniOrNullWhenBlank(request.dni());
        boolean dniTakenByAnotherMember = dni != null && memberRepository.existsByClubIdAndDniAndIdNot(clubId, dni, memberId);

        if (dniTakenByAnotherMember) {
            throw new DuplicateDniException(dni);
        }

        if (!hasSameFullName(member, request)) {
            validateFullNameAvailable(clubId, request.firstName(), request.lastName());
        }

        memberAccountService.syncMemberAccountDni(currentUser, memberId, dni);
        member.setFirstName(request.firstName());
        member.setLastName(request.lastName());
        member.setDni(dni);
        member.setPhone(request.phone());
        member.setEmail(request.email());
        markUpdated(member, currentUser.userAccountId());

        Member savedMember = memberRepository.save(member);
        log.info("Updated member memberId={} for clubId={}", memberId, clubId);

        return memberMapper.toResponse(savedMember);
    }

    @Transactional
    public MemberResponse deactivateMember(AuthenticatedUser currentUser, Long memberId) {
        Long clubId = currentUser.clubId();
        Member member = lockMemberOrThrow(clubId, memberId);
        member.setStatus(MemberStatus.INACTIVE);
        markUpdated(member, currentUser.userAccountId());

        Member savedMember = memberRepository.save(member);
        int cancelledReservations = reservationService.cancelUpcomingReservationsOfMember(currentUser, memberId);
        int rejectedRequests = reservationService.rejectPendingReservationsOfMember(currentUser, memberId);
        int deactivatedRecurringSlots = recurringSlotService.deactivateRecurringSlotsOfMember(currentUser, memberId);
        memberAccountService.deactivateMemberAccount(currentUser, memberId);
        log.info("Deactivated member memberId={} for clubId={}, cancelling {} upcoming reservation(s), rejecting {} pending one(s) and "
                + "deactivating {} recurring slot(s)", memberId, clubId, cancelledReservations, rejectedRequests,
                deactivatedRecurringSlots);

        return memberMapper.toResponse(savedMember);
    }

    @Transactional
    public MemberResponse reactivateMember(AuthenticatedUser currentUser, Long memberId) {
        Long clubId = currentUser.clubId();
        Member member = findMemberOrThrow(clubId, memberId);
        member.setStatus(MemberStatus.ACTIVE);
        markUpdated(member, currentUser.userAccountId());

        Member savedMember = memberRepository.save(member);
        memberAccountService.reactivateMemberAccount(currentUser, memberId);
        log.info("Reactivated member memberId={} for clubId={}", memberId, clubId);

        return memberMapper.toResponse(savedMember);
    }

    public MemberResponse assignFamilyGroup(AuthenticatedUser currentUser, Long memberId, Long familyGroupId) {
        Long clubId = currentUser.clubId();
        Member member = findMemberOrThrow(clubId, memberId);
        validateFamilyGroupExists(clubId, familyGroupId);

        member.setFamilyGroupId(familyGroupId);
        markUpdated(member, currentUser.userAccountId());

        Member savedMember = memberRepository.save(member);
        log.info("Assigned familyGroupId={} to member memberId={} for clubId={}", familyGroupId, memberId, clubId);

        return memberMapper.toResponse(savedMember);
    }

    public MemberResponse unassignFamilyGroup(AuthenticatedUser currentUser, Long memberId) {
        Long clubId = currentUser.clubId();
        Member member = findMemberOrThrow(clubId, memberId);
        member.setFamilyGroupId(null);
        markUpdated(member, currentUser.userAccountId());

        Member savedMember = memberRepository.save(member);
        log.info("Unassigned family group from member memberId={} for clubId={}", memberId, clubId);

        return memberMapper.toResponse(savedMember);
    }

    private void validateFamilyGroupExists(Long clubId, Long familyGroupId) {
        boolean familyGroupExists = familyGroupRepository.existsByIdAndClubId(familyGroupId, clubId);

        if (!familyGroupExists) {
            throw new FamilyGroupNotFoundException(familyGroupId);
        }
    }

    private void validateFullNameAvailable(Long clubId, String firstName, String lastName) {
        boolean fullNameInUse = memberRepository.existsByClubIdAndFirstNameIgnoreCaseAndLastNameIgnoreCase(clubId, firstName, lastName);

        if (fullNameInUse) {
            throw new DuplicateMemberNameException(firstName, lastName);
        }
    }

    private boolean hasSameFullName(Member member, UpdateMemberRequest request) {
        boolean sameFirstName = member.getFirstName().equalsIgnoreCase(request.firstName());
        boolean sameLastName = member.getLastName().equalsIgnoreCase(request.lastName());

        return sameFirstName && sameLastName;
    }

    private String dniOrNullWhenBlank(String dni) {
        boolean dniProvided = dni != null && !dni.isBlank();

        return dniProvided ? dni : null;
    }

    private void markUpdated(Member member, Long actingUserId) {
        member.setUpdatedAt(Instant.now());
        member.setUpdatedByUserId(actingUserId);
    }

    private Member findMemberOrThrow(Long clubId, Long memberId) {
        return memberRepository
                .findByIdAndClubId(memberId, clubId)
                .orElseThrow(() -> new MemberNotFoundException(memberId));
    }

    private Member lockMemberOrThrow(Long clubId, Long memberId) {
        return memberRepository.findByIdAndClubIdForUpdate(memberId, clubId).orElseThrow(() -> new MemberNotFoundException(memberId));
    }
}

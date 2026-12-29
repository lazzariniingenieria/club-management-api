package com.lazzariniingenieria.clubmanagementapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lazzariniingenieria.clubmanagementapi.dto.CreateMemberRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.FamilyMemberResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.MemberResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.OwnProfileResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.UpdateMemberRequest;
import com.lazzariniingenieria.clubmanagementapi.entity.FamilyGroup;
import com.lazzariniingenieria.clubmanagementapi.entity.Member;
import com.lazzariniingenieria.clubmanagementapi.entity.MemberStatus;
import com.lazzariniingenieria.clubmanagementapi.entity.UserRole;
import com.lazzariniingenieria.clubmanagementapi.exception.AccountNotLinkedToMemberException;
import com.lazzariniingenieria.clubmanagementapi.exception.DuplicateDniException;
import com.lazzariniingenieria.clubmanagementapi.exception.DuplicateMemberNameException;
import com.lazzariniingenieria.clubmanagementapi.exception.FamilyGroupNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.exception.MemberNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.mapper.MemberMapper;
import com.lazzariniingenieria.clubmanagementapi.mapper.MemberMapperImpl;
import com.lazzariniingenieria.clubmanagementapi.repository.FamilyGroupRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.MemberRepository;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    private static final Long CLUB_ID = 1L;
    private static final Long MEMBER_ID = 10L;
    private static final Long ACTING_USER_ID = 2L;
    private static final Long PREVIOUS_ACTOR_ID = 99L;
    private static final String DNI = "30111222";
    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");
    private static final LocalDate JOINED_AT = LocalDate.parse("2026-01-01");
    private static final Instant LAST_NIGHT_OF_THE_MONTH_IN_THE_CLUB = Instant.parse("2026-11-01T01:30:00Z");
    private static final Clock CLUB_CLOCK = Clock.fixed(LAST_NIGHT_OF_THE_MONTH_IN_THE_CLUB, ZoneId.of("America/Argentina/Buenos_Aires"));
    private static final AuthenticatedUser CURRENT_USER = new AuthenticatedUser(ACTING_USER_ID, CLUB_ID, UserRole.ADMIN, null);
    private static final AuthenticatedUser MEMBER_USER = new AuthenticatedUser(3L, CLUB_ID, UserRole.MEMBER, MEMBER_ID);
    private static final Long FAMILY_GROUP_ID = 1L;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private FamilyGroupRepository familyGroupRepository;

    @Mock
    private ReservationService reservationService;

    @Mock
    private RecurringSlotService recurringSlotService;

    @Mock
    private MemberAccountService memberAccountService;

    private final MemberMapper memberMapper = new MemberMapperImpl();

    private MemberService memberService;

    @BeforeEach
    void setUp() {
        memberService = new MemberService(memberRepository, memberMapper, familyGroupRepository, reservationService, recurringSlotService,
                memberAccountService, new LinkedMemberResolver(), CLUB_CLOCK);
    }

    @Test
    void shouldCreateMemberWhenDniIsNotTaken() {
        CreateMemberRequest request =
                new CreateMemberRequest("Marcos", "Gomez", DNI, "+54 11 4444-5555", "marcos@example.com", null);
        when(memberRepository.existsByClubIdAndDni(CLUB_ID, DNI)).thenReturn(false);
        when(memberRepository.save(any(Member.class))).thenReturn(member());

        MemberResponse response = memberService.createMember(CURRENT_USER, request);

        ArgumentCaptor<Member> savedMemberCaptor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).save(savedMemberCaptor.capture());
        Member savedMember = savedMemberCaptor.getValue();

        assertThat(savedMember.getClubId()).isEqualTo(CLUB_ID);
        assertThat(savedMember.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(savedMember.getFirstName()).isEqualTo("Marcos");
        assertThat(savedMember.getFamilyGroupId()).isNull();
        assertThat(savedMember.getCreatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(savedMember.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(savedMember.getUpdatedAt()).isNotNull();
        assertThat(response.id()).isEqualTo(MEMBER_ID);
        assertThat(response.dni()).isEqualTo(DNI);
        assertThat(response.email()).isEqualTo("marcos@example.com");
        assertThat(response.status()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(response.createdByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(response.updatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(response.updatedAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void shouldSetJoinedAtToTheDayOnTheClubCalendarAndNotOnTheServerOne() {
        CreateMemberRequest request = new CreateMemberRequest("Marcos", "Gomez", null, null, null, null);
        when(memberRepository.save(any(Member.class))).thenReturn(member());

        memberService.createMember(CURRENT_USER, request);

        ArgumentCaptor<Member> savedMemberCaptor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).save(savedMemberCaptor.capture());
        assertThat(savedMemberCaptor.getValue().getJoinedAt()).isEqualTo(LocalDate.parse("2026-10-31"));
    }

    @Test
    void shouldThrowDuplicateDniWhenCreatingWithDniAlreadyUsedInClub() {
        CreateMemberRequest request = new CreateMemberRequest("Marcos", "Gomez", DNI, null, null, null);
        when(memberRepository.existsByClubIdAndDni(CLUB_ID, DNI)).thenReturn(true);

        assertThatThrownBy(() -> memberService.createMember(CURRENT_USER, request)).isInstanceOf(DuplicateDniException.class);

        verify(memberRepository, never()).save(any());
    }

    @Test
    void shouldThrowDuplicateMemberNameWhenCreatingWithFullNameAlreadyUsedInClub() {
        CreateMemberRequest request = new CreateMemberRequest("Marcos", "Gomez", null, null, null, null);
        when(memberRepository.existsByClubIdAndFirstNameIgnoreCaseAndLastNameIgnoreCase(CLUB_ID, "Marcos", "Gomez")).thenReturn(true);

        assertThatThrownBy(() -> memberService.createMember(CURRENT_USER, request)).isInstanceOf(DuplicateMemberNameException.class);

        verify(memberRepository, never()).save(any());
    }

    @Test
    void shouldThrowDuplicateMemberNameWhenCreatingWithNewDniButFullNameAlreadyUsedInClub() {
        CreateMemberRequest request = new CreateMemberRequest("Marcos", "Gomez", DNI, null, null, null);
        when(memberRepository.existsByClubIdAndDni(CLUB_ID, DNI)).thenReturn(false);
        when(memberRepository.existsByClubIdAndFirstNameIgnoreCaseAndLastNameIgnoreCase(CLUB_ID, "Marcos", "Gomez")).thenReturn(true);

        assertThatThrownBy(() -> memberService.createMember(CURRENT_USER, request)).isInstanceOf(DuplicateMemberNameException.class);

        verify(memberRepository, never()).save(any());
    }

    @Test
    void shouldCreateMemberWithoutDniWhenDniIsNotProvided() {
        CreateMemberRequest request = new CreateMemberRequest("Marcos", "Gomez", null, null, null, null);
        when(memberRepository.save(any(Member.class))).thenReturn(member());

        memberService.createMember(CURRENT_USER, request);

        ArgumentCaptor<Member> savedMemberCaptor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).save(savedMemberCaptor.capture());
        Member savedMember = savedMemberCaptor.getValue();

        assertThat(savedMember.getDni()).isNull();
    }

    @Test
    void shouldNotCheckDniUniquenessWhenCreatingMemberWithoutDni() {
        CreateMemberRequest request = new CreateMemberRequest("Marcos", "Gomez", null, null, null, null);
        when(memberRepository.save(any(Member.class))).thenReturn(member());

        memberService.createMember(CURRENT_USER, request);

        verify(memberRepository, never()).existsByClubIdAndDni(any(), any());
    }

    @Test
    void shouldStoreNullDniWhenCreatingMemberWithBlankDni() {
        CreateMemberRequest request = new CreateMemberRequest("Marcos", "Gomez", "  ", null, null, null);
        when(memberRepository.save(any(Member.class))).thenReturn(member());

        memberService.createMember(CURRENT_USER, request);

        ArgumentCaptor<Member> savedMemberCaptor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).save(savedMemberCaptor.capture());
        Member savedMember = savedMemberCaptor.getValue();

        assertThat(savedMember.getDni()).isNull();
    }

    @Test
    void shouldCreateMemberWithFamilyGroupWhenProvidedAndItExistsInClub() {
        CreateMemberRequest request =
                new CreateMemberRequest("Marcos", "Gomez", DNI, "+54 11 4444-5555", "marcos@example.com", 2L);
        when(memberRepository.existsByClubIdAndDni(CLUB_ID, DNI)).thenReturn(false);
        when(familyGroupRepository.existsByIdAndClubId(2L, CLUB_ID)).thenReturn(true);
        when(memberRepository.save(any(Member.class))).thenReturn(member());

        memberService.createMember(CURRENT_USER, request);

        ArgumentCaptor<Member> savedMemberCaptor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).save(savedMemberCaptor.capture());
        Member savedMember = savedMemberCaptor.getValue();

        assertThat(savedMember.getFamilyGroupId()).isEqualTo(2L);
    }

    @Test
    void shouldThrowFamilyGroupNotFoundWhenCreatingMemberWithMissingFamilyGroup() {
        CreateMemberRequest request =
                new CreateMemberRequest("Marcos", "Gomez", DNI, "+54 11 4444-5555", "marcos@example.com", 2L);
        when(memberRepository.existsByClubIdAndDni(CLUB_ID, DNI)).thenReturn(false);
        when(familyGroupRepository.existsByIdAndClubId(2L, CLUB_ID)).thenReturn(false);

        assertThatThrownBy(() -> memberService.createMember(CURRENT_USER, request))
                .isInstanceOf(FamilyGroupNotFoundException.class);

        verify(memberRepository, never()).save(any());
    }

    @Test
    void shouldReturnAllMembersForClub() {
        when(memberRepository.findByClubIdOrderByCreatedAtDesc(CLUB_ID)).thenReturn(List.of(member()));

        List<MemberResponse> response = memberService.listMembers(CLUB_ID);

        assertThat(response).hasSize(1);
        assertThat(response.get(0).id()).isEqualTo(MEMBER_ID);
    }

    @Test
    void shouldReturnMemberWhenFound() {
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(member()));

        MemberResponse response = memberService.getMember(CLUB_ID, MEMBER_ID);

        assertThat(response.id()).isEqualTo(MEMBER_ID);
    }

    @Test
    void shouldThrowMemberNotFoundWhenGettingMissingMember() {
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.getMember(CLUB_ID, MEMBER_ID)).isInstanceOf(MemberNotFoundException.class);
    }

    @Test
    void shouldUpdateMemberProfileWhenDniIsAvailable() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        UpdateMemberRequest request =
                new UpdateMemberRequest("Marcos", "Gomez", "30999888", "+54 11 4444-5555", "new@example.com");
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, "30999888", MEMBER_ID)).thenReturn(false);
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        MemberResponse response = memberService.updateMember(CURRENT_USER, MEMBER_ID, request);

        assertThat(response.dni()).isEqualTo("30999888");
        assertThat(response.email()).isEqualTo("new@example.com");
        assertThat(response.familyGroupId()).isEqualTo(1L);
        assertThat(existingMember.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(existingMember.getCreatedByUserId()).isEqualTo(PREVIOUS_ACTOR_ID);
        assertThat(existingMember.getUpdatedAt()).isNotEqualTo(CREATED_AT);
    }

    @Test
    void shouldUpdateMemberProfileWhenDniRemainsUnchanged() {
        Member existingMember = member();
        UpdateMemberRequest request =
                new UpdateMemberRequest("Marcos", "Gomez", DNI, "+54 11 4444-5555", "updated@example.com");
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, DNI, MEMBER_ID)).thenReturn(false);
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        MemberResponse response = memberService.updateMember(CURRENT_USER, MEMBER_ID, request);

        assertThat(response.dni()).isEqualTo(DNI);
        assertThat(response.email()).isEqualTo("updated@example.com");
        assertThat(response.familyGroupId()).isEqualTo(1L);
    }

    @Test
    void shouldThrowDuplicateDniWhenUpdatingToDniUsedByAnotherMember() {
        Member existingMember = member();
        UpdateMemberRequest request =
                new UpdateMemberRequest("Marcos", "Gomez", "30999888", "+54 11 4444-5555", "new@example.com");
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, "30999888", MEMBER_ID)).thenReturn(true);

        assertThatThrownBy(() -> memberService.updateMember(CURRENT_USER, MEMBER_ID, request))
                .isInstanceOf(DuplicateDniException.class);

        verify(memberRepository, never()).save(any());
    }

    @Test
    void shouldThrowDuplicateMemberNameWhenUpdatingToFullNameUsedByAnotherMember() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("Laura", "Gomez", DNI, null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.existsByClubIdAndFirstNameIgnoreCaseAndLastNameIgnoreCase(CLUB_ID, "Laura", "Gomez")).thenReturn(true);

        assertThatThrownBy(() -> memberService.updateMember(CURRENT_USER, MEMBER_ID, request))
                .isInstanceOf(DuplicateMemberNameException.class);

        verify(memberRepository, never()).save(any());
    }

    @Test
    void shouldUpdateMemberWhenNewFullNameIsNotUsedInClub() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("Laura", "Gomez", DNI, null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.existsByClubIdAndFirstNameIgnoreCaseAndLastNameIgnoreCase(CLUB_ID, "Laura", "Gomez")).thenReturn(false);
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        MemberResponse response = memberService.updateMember(CURRENT_USER, MEMBER_ID, request);

        assertThat(response.firstName()).isEqualTo("Laura");
    }

    @Test
    void shouldNotCheckFullNameUniquenessWhenUpdatingMemberThatOnlyChangesNameLetterCase() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("MARCOS", "gomez", DNI, null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.updateMember(CURRENT_USER, MEMBER_ID, request);

        verify(memberRepository, never()).existsByClubIdAndFirstNameIgnoreCaseAndLastNameIgnoreCase(any(), any(), any());
    }

    @Test
    void shouldClearDniWhenUpdatingMemberWithoutDni() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("Marcos", "Gomez", null, null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        MemberResponse response = memberService.updateMember(CURRENT_USER, MEMBER_ID, request);

        assertThat(response.dni()).isNull();
    }

    @Test
    void shouldNotCheckDniUniquenessWhenUpdatingMemberWithoutDni() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("Marcos", "Gomez", null, null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.updateMember(CURRENT_USER, MEMBER_ID, request);

        verify(memberRepository, never()).existsByClubIdAndDniAndIdNot(any(), any(), any());
    }

    @Test
    void shouldStoreNullDniWhenUpdatingMemberWithBlankDni() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("Marcos", "Gomez", "", null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        MemberResponse response = memberService.updateMember(CURRENT_USER, MEMBER_ID, request);

        assertThat(response.dni()).isNull();
    }

    @Test
    void shouldThrowMemberNotFoundWhenUpdatingMissingMember() {
        UpdateMemberRequest request =
                new UpdateMemberRequest("Marcos", "Gomez", "30999888", "+54 11 4444-5555", "new@example.com");
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.updateMember(CURRENT_USER, MEMBER_ID, request))
                .isInstanceOf(MemberNotFoundException.class);
    }

    @Test
    void shouldSyncTheAccountDniWhenUpdatingTheMember() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("Marcos", "Gomez", "30999888", null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.updateMember(CURRENT_USER, MEMBER_ID, request);

        verify(memberAccountService).syncMemberAccountDni(CURRENT_USER, MEMBER_ID, "30999888");
    }

    @Test
    void shouldSyncANullAccountDniWhenUpdatingTheMemberWithABlankDni() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("Marcos", "Gomez", " ", null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.updateMember(CURRENT_USER, MEMBER_ID, request);

        verify(memberAccountService).syncMemberAccountDni(CURRENT_USER, MEMBER_ID, null);
    }

    @Test
    void shouldNotUpdateTheMemberWhenItsAccountRejectsTheNewDni() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("Marcos", "Gomez", "30999888", null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        doThrow(new DuplicateDniException("30999888")).when(memberAccountService).syncMemberAccountDni(CURRENT_USER, MEMBER_ID, "30999888");

        assertThatThrownBy(() -> memberService.updateMember(CURRENT_USER, MEMBER_ID, request)).isInstanceOf(DuplicateDniException.class);

        assertThat(existingMember.getDni()).isEqualTo(DNI);
        verify(memberRepository, never()).save(any());
    }

    @Test
    void shouldNotTouchTheAccountWhenTheNewDniIsTakenByAnotherMember() {
        Member existingMember = member();
        UpdateMemberRequest request = new UpdateMemberRequest("Marcos", "Gomez", "30999888", null, null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, "30999888", MEMBER_ID)).thenReturn(true);

        assertThatThrownBy(() -> memberService.updateMember(CURRENT_USER, MEMBER_ID, request)).isInstanceOf(DuplicateDniException.class);

        verifyNoInteractions(memberAccountService);
    }

    @Test
    void shouldDeactivateMemberWhenFound() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        when(memberRepository.findByIdAndClubIdForUpdate(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        MemberResponse response = memberService.deactivateMember(CURRENT_USER, MEMBER_ID);

        assertThat(existingMember.getStatus()).isEqualTo(MemberStatus.INACTIVE);
        assertThat(existingMember.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(existingMember.getCreatedByUserId()).isEqualTo(PREVIOUS_ACTOR_ID);
        assertThat(existingMember.getUpdatedAt()).isNotEqualTo(CREATED_AT);
        assertThat(response.status()).isEqualTo(MemberStatus.INACTIVE);
    }

    @Test
    void shouldThrowMemberNotFoundWhenDeactivatingMissingMember() {
        when(memberRepository.findByIdAndClubIdForUpdate(MEMBER_ID, CLUB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.deactivateMember(CURRENT_USER, MEMBER_ID)).isInstanceOf(MemberNotFoundException.class);

        verifyNoInteractions(reservationService, recurringSlotService, memberAccountService);
    }

    @Test
    void shouldDeactivateTheMemberAccountWhenDeactivatingTheMember() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        when(memberRepository.findByIdAndClubIdForUpdate(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.deactivateMember(CURRENT_USER, MEMBER_ID);

        verify(memberAccountService).deactivateMemberAccount(CURRENT_USER, MEMBER_ID);
    }

    @Test
    void shouldCancelTheUpcomingReservationsWhenDeactivatingTheMember() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        when(memberRepository.findByIdAndClubIdForUpdate(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.deactivateMember(CURRENT_USER, MEMBER_ID);

        verify(reservationService).cancelUpcomingReservationsOfMember(CURRENT_USER, MEMBER_ID);
    }

    @Test
    void shouldRejectThePendingReservationsWhenDeactivatingTheMember() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        when(memberRepository.findByIdAndClubIdForUpdate(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.deactivateMember(CURRENT_USER, MEMBER_ID);

        verify(reservationService).rejectPendingReservationsOfMember(CURRENT_USER, MEMBER_ID);
    }

    @Test
    void shouldDeactivateTheRecurringSlotsWhenDeactivatingTheMember() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        when(memberRepository.findByIdAndClubIdForUpdate(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.deactivateMember(CURRENT_USER, MEMBER_ID);

        verify(recurringSlotService).deactivateRecurringSlotsOfMember(CURRENT_USER, MEMBER_ID);
    }

    @Test
    void shouldLockTheMemberBeforeCancellingItsReservationsWhenDeactivating() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        when(memberRepository.findByIdAndClubIdForUpdate(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.deactivateMember(CURRENT_USER, MEMBER_ID);

        InOrder lockThenCancel = inOrder(memberRepository, reservationService);
        lockThenCancel.verify(memberRepository).findByIdAndClubIdForUpdate(MEMBER_ID, CLUB_ID);
        lockThenCancel.verify(reservationService).cancelUpcomingReservationsOfMember(CURRENT_USER, MEMBER_ID);
    }

    @Test
    void shouldReactivateMemberWhenFound() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        existingMember.setStatus(MemberStatus.INACTIVE);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        MemberResponse response = memberService.reactivateMember(CURRENT_USER, MEMBER_ID);

        assertThat(existingMember.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(existingMember.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(existingMember.getCreatedByUserId()).isEqualTo(PREVIOUS_ACTOR_ID);
        assertThat(existingMember.getUpdatedAt()).isNotEqualTo(CREATED_AT);
        assertThat(response.status()).isEqualTo(MemberStatus.ACTIVE);
    }

    @Test
    void shouldThrowMemberNotFoundWhenReactivatingMissingMember() {
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.reactivateMember(CURRENT_USER, MEMBER_ID))
                .isInstanceOf(MemberNotFoundException.class);

        verifyNoInteractions(memberAccountService);
    }

    @Test
    void shouldReactivateTheMemberAccountWhenReactivatingTheMember() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        existingMember.setStatus(MemberStatus.INACTIVE);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        memberService.reactivateMember(CURRENT_USER, MEMBER_ID);

        verify(memberAccountService).reactivateMemberAccount(CURRENT_USER, MEMBER_ID);
    }

    @Test
    void shouldAssignFamilyGroupWhenItExistsInTheSameClub() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(familyGroupRepository.existsByIdAndClubId(2L, CLUB_ID)).thenReturn(true);
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        MemberResponse response = memberService.assignFamilyGroup(CURRENT_USER, MEMBER_ID, 2L);

        assertThat(existingMember.getFamilyGroupId()).isEqualTo(2L);
        assertThat(existingMember.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(existingMember.getCreatedByUserId()).isEqualTo(PREVIOUS_ACTOR_ID);
        assertThat(existingMember.getUpdatedAt()).isNotEqualTo(CREATED_AT);
        assertThat(response.familyGroupId()).isEqualTo(2L);
    }

    @Test
    void shouldThrowFamilyGroupNotFoundWhenAssigningMissingFamilyGroup() {
        Member existingMember = member();
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(familyGroupRepository.existsByIdAndClubId(2L, CLUB_ID)).thenReturn(false);

        assertThatThrownBy(() -> memberService.assignFamilyGroup(CURRENT_USER, MEMBER_ID, 2L))
                .isInstanceOf(FamilyGroupNotFoundException.class);

        verify(memberRepository, never()).save(any());
    }

    @Test
    void shouldThrowMemberNotFoundWhenAssigningFamilyGroupToMissingMember() {
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.assignFamilyGroup(CURRENT_USER, MEMBER_ID, 2L))
                .isInstanceOf(MemberNotFoundException.class);
    }

    @Test
    void shouldUnassignFamilyGroupWhenFound() {
        Member existingMember = member(PREVIOUS_ACTOR_ID);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(existingMember)).thenReturn(existingMember);

        MemberResponse response = memberService.unassignFamilyGroup(CURRENT_USER, MEMBER_ID);

        assertThat(existingMember.getFamilyGroupId()).isNull();
        assertThat(existingMember.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(existingMember.getCreatedByUserId()).isEqualTo(PREVIOUS_ACTOR_ID);
        assertThat(existingMember.getUpdatedAt()).isNotEqualTo(CREATED_AT);
        assertThat(response.familyGroupId()).isNull();
    }

    @Test
    void shouldThrowMemberNotFoundWhenUnassigningFamilyGroupFromMissingMember() {
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.unassignFamilyGroup(CURRENT_USER, MEMBER_ID))
                .isInstanceOf(MemberNotFoundException.class);
    }

    @Test
    void shouldReturnTheOwnProfileWithTheOtherMembersOfTheFamilyGroup() {
        Member ownMember = member();
        Member sister = familyMember(11L, "Lucía");
        FamilyGroup familyGroup = FamilyGroup.builder()
                .id(FAMILY_GROUP_ID)
                .clubId(CLUB_ID)
                .name("Familia Gomez")
                .build();
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(ownMember));
        when(familyGroupRepository.findByIdAndClubId(FAMILY_GROUP_ID, CLUB_ID)).thenReturn(Optional.of(familyGroup));
        when(memberRepository.findByClubIdAndFamilyGroupIdOrderByLastNameAscFirstNameAsc(CLUB_ID, FAMILY_GROUP_ID))
                .thenReturn(List.of(sister, ownMember));

        OwnProfileResponse response = memberService.getOwnProfile(MEMBER_USER);

        assertThat(response.memberId()).isEqualTo(MEMBER_ID);
        assertThat(response.firstName()).isEqualTo("Marcos");
        assertThat(response.lastName()).isEqualTo("Gomez");
        assertThat(response.dni()).isEqualTo(DNI);
        assertThat(response.familyGroupId()).isEqualTo(FAMILY_GROUP_ID);
        assertThat(response.familyGroupName()).isEqualTo("Familia Gomez");
        assertThat(response.familyMembers()).containsExactly(new FamilyMemberResponse(11L, "Lucía", "Gomez"));
    }

    @Test
    void shouldReturnTheOwnProfileWithoutFamilyGroupWhenTheMemberHasNone() {
        Member ownMember = member();
        ownMember.setFamilyGroupId(null);
        when(memberRepository.findByIdAndClubId(MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(ownMember));

        OwnProfileResponse response = memberService.getOwnProfile(MEMBER_USER);

        assertThat(response.firstName()).isEqualTo("Marcos");
        assertThat(response.familyGroupId()).isNull();
        assertThat(response.familyGroupName()).isNull();
        assertThat(response.familyMembers()).isEmpty();
        verifyNoInteractions(familyGroupRepository);
    }

    @Test
    void shouldRejectTheOwnProfileWhenTheAccountIsNotLinkedToAMember() {
        assertThatThrownBy(() -> memberService.getOwnProfile(CURRENT_USER))
                .isInstanceOf(AccountNotLinkedToMemberException.class);

        verifyNoInteractions(memberRepository);
    }

    private Member familyMember(Long id, String firstName) {
        return Member.builder()
                .id(id)
                .clubId(CLUB_ID)
                .familyGroupId(FAMILY_GROUP_ID)
                .firstName(firstName)
                .lastName("Gomez")
                .joinedAt(JOINED_AT)
                .status(MemberStatus.ACTIVE)
                .build();
    }

    private Member member() {
        return member(ACTING_USER_ID);
    }

    private Member member(Long actorId) {
        return Member.builder()
                .id(MEMBER_ID)
                .clubId(CLUB_ID)
                .familyGroupId(1L)
                .firstName("Marcos")
                .lastName("Gomez")
                .dni(DNI)
                .phone("+54 11 4444-5555")
                .email("marcos@example.com")
                .joinedAt(JOINED_AT)
                .status(MemberStatus.ACTIVE)
                .createdAt(CREATED_AT)
                .updatedAt(CREATED_AT)
                .createdByUserId(actorId)
                .updatedByUserId(actorId)
                .build();
    }
}

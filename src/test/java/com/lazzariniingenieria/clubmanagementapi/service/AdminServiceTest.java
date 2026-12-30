package com.lazzariniingenieria.clubmanagementapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lazzariniingenieria.clubmanagementapi.dto.AdminResponse;
import com.lazzariniingenieria.clubmanagementapi.dto.CreateAdminRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.PromoteMemberToAdminRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.ResetAdminPasswordRequest;
import com.lazzariniingenieria.clubmanagementapi.dto.UpdateAdminRequest;
import com.lazzariniingenieria.clubmanagementapi.entity.Member;
import com.lazzariniingenieria.clubmanagementapi.entity.MemberStatus;
import com.lazzariniingenieria.clubmanagementapi.entity.UserAccount;
import com.lazzariniingenieria.clubmanagementapi.entity.UserRole;
import com.lazzariniingenieria.clubmanagementapi.exception.AdminNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.exception.DuplicateDniException;
import com.lazzariniingenieria.clubmanagementapi.exception.InactiveAdminCannotBeLinkedException;
import com.lazzariniingenieria.clubmanagementapi.exception.InvalidMemberAccountException;
import com.lazzariniingenieria.clubmanagementapi.exception.MemberAccountMustBePromotedException;
import com.lazzariniingenieria.clubmanagementapi.exception.MemberAccountNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.exception.MemberNotFoundException;
import com.lazzariniingenieria.clubmanagementapi.mapper.AdminMapper;
import com.lazzariniingenieria.clubmanagementapi.mapper.AdminMapperImpl;
import com.lazzariniingenieria.clubmanagementapi.repository.MemberRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.UserAccountRepository;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    private static final Long CLUB_ID = 1L;
    private static final Long ADMIN_ID = 10L;
    private static final Long ACTING_USER_ID = 1L;
    private static final Long PREVIOUS_ACTOR_ID = 99L;
    private static final Long LINKED_MEMBER_ID = 5L;
    private static final String DNI = "30111222";
    private static final String RAW_PASSWORD = "s3cr3t123";
    private static final String HASHED_PASSWORD = "hashed-password";
    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");
    private static final AuthenticatedUser CURRENT_USER =
            new AuthenticatedUser(ACTING_USER_ID, CLUB_ID, UserRole.SUPER_ADMIN, null);

    @Mock
    private UserAccountRepository userAccountRepository;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private PasswordEncoder passwordEncoder;

    private final AdminMapper adminMapper = new AdminMapperImpl();

    private AdminService adminService;

    @BeforeEach
    void setUp() {
        adminService = new AdminService(userAccountRepository, passwordEncoder, adminMapper, memberRepository, refreshTokenService);
    }

    @Test
    void shouldCreateAdminWhenDniIsNotTaken() {
        CreateAdminRequest request = new CreateAdminRequest(DNI, RAW_PASSWORD, "admin@example.com", 5L);
        when(memberRepository.existsByIdAndClubId(5L, CLUB_ID)).thenReturn(true);
        when(userAccountRepository.existsByClubIdAndDni(CLUB_ID, DNI)).thenReturn(false);
        when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(HASHED_PASSWORD);
        when(userAccountRepository.save(any(UserAccount.class))).thenReturn(adminUser());

        AdminResponse response = adminService.createAdmin(CURRENT_USER, request);

        ArgumentCaptor<UserAccount> savedAdminCaptor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).save(savedAdminCaptor.capture());
        UserAccount savedAdmin = savedAdminCaptor.getValue();

        assertThat(savedAdmin.getClubId()).isEqualTo(CLUB_ID);
        assertThat(savedAdmin.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(savedAdmin.getPasswordHash()).isEqualTo(HASHED_PASSWORD);
        assertThat(savedAdmin.isActive()).isTrue();
        assertThat(savedAdmin.getCreatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(savedAdmin.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(response.id()).isEqualTo(ADMIN_ID);
        assertThat(response.dni()).isEqualTo(DNI);
        assertThat(response.email()).isEqualTo("admin@example.com");
        assertThat(response.memberId()).isEqualTo(5L);
        assertThat(response.active()).isTrue();
        assertThat(response.createdByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(response.updatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(response.updatedAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void shouldThrowDuplicateDniWhenCreatingWithDniAlreadyUsedInClub() {
        CreateAdminRequest request = new CreateAdminRequest(DNI, RAW_PASSWORD, null, null);
        when(userAccountRepository.existsByClubIdAndDni(CLUB_ID, DNI)).thenReturn(true);

        assertThatThrownBy(() -> adminService.createAdmin(CURRENT_USER, request)).isInstanceOf(DuplicateDniException.class);

        verify(userAccountRepository, never()).save(any());
    }

    @Test
    void shouldReturnAllAdminsForClub() {
        when(userAccountRepository.findByClubIdAndRoleOrderByCreatedAtDesc(CLUB_ID, UserRole.ADMIN)).thenReturn(List.of(adminUser()));

        List<AdminResponse> response = adminService.listAdmins(CLUB_ID);

        assertThat(response).hasSize(1);
        assertThat(response.get(0).id()).isEqualTo(ADMIN_ID);
    }

    @Test
    void shouldReturnAdminWhenFound() {
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(adminUser()));

        AdminResponse response = adminService.getAdmin(CLUB_ID, ADMIN_ID);

        assertThat(response.id()).isEqualTo(ADMIN_ID);
    }

    @Test
    void shouldThrowAdminNotFoundWhenGettingMissingAdmin() {
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminService.getAdmin(CLUB_ID, ADMIN_ID)).isInstanceOf(AdminNotFoundException.class);
    }

    @Test
    void shouldUpdateAdminProfileWhenDniIsAvailable() {
        UserAccount existingAdmin = adminUser(PREVIOUS_ACTOR_ID);
        UpdateAdminRequest request = new UpdateAdminRequest("30999888", "new@example.com", 9L);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, "30999888", ADMIN_ID)).thenReturn(false);
        when(memberRepository.existsByIdAndClubId(9L, CLUB_ID)).thenReturn(true);
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);

        AdminResponse response = adminService.updateAdmin(CURRENT_USER, ADMIN_ID, request);

        assertThat(response.dni()).isEqualTo("30999888");
        assertThat(response.email()).isEqualTo("new@example.com");
        assertThat(response.memberId()).isEqualTo(9L);
        assertThat(existingAdmin.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(existingAdmin.getCreatedByUserId()).isEqualTo(PREVIOUS_ACTOR_ID);
        assertThat(existingAdmin.getUpdatedAt()).isNotEqualTo(CREATED_AT);
    }

    @Test
    void shouldUpdateAdminProfileWhenDniRemainsUnchanged() {
        UserAccount existingAdmin = adminUser();
        UpdateAdminRequest request = new UpdateAdminRequest(DNI, "updated@example.com", 12L);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, DNI, ADMIN_ID)).thenReturn(false);
        when(memberRepository.existsByIdAndClubId(12L, CLUB_ID)).thenReturn(true);
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);

        AdminResponse response = adminService.updateAdmin(CURRENT_USER, ADMIN_ID, request);

        assertThat(response.dni()).isEqualTo(DNI);
        assertThat(response.email()).isEqualTo("updated@example.com");
        assertThat(response.memberId()).isEqualTo(12L);
    }

    @Test
    void shouldThrowDuplicateDniWhenUpdatingToDniUsedByAnotherAdmin() {
        UserAccount existingAdmin = adminUser();
        UpdateAdminRequest request = new UpdateAdminRequest("30999888", "new@example.com", 9L);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, "30999888", ADMIN_ID)).thenReturn(true);

        assertThatThrownBy(() -> adminService.updateAdmin(CURRENT_USER, ADMIN_ID, request)).isInstanceOf(DuplicateDniException.class);

        verify(userAccountRepository, never()).save(any());
    }

    @Test
    void shouldThrowAdminNotFoundWhenUpdatingMissingAdmin() {
        UpdateAdminRequest request = new UpdateAdminRequest("30999888", "new@example.com", 9L);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminService.updateAdmin(CURRENT_USER, ADMIN_ID, request)).isInstanceOf(AdminNotFoundException.class);
    }

    @Test
    void shouldDeactivateAnAdminThatIsNotLinkedToAMember() {
        UserAccount existingAdmin = unlinkedAdminUser(PREVIOUS_ACTOR_ID);
        when(userAccountRepository.findByIdAndClubIdAndRoleForUpdate(ADMIN_ID, CLUB_ID, UserRole.ADMIN))
                .thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);

        AdminResponse response = adminService.deactivateAdmin(CURRENT_USER, ADMIN_ID);

        assertThat(existingAdmin.isActive()).isFalse();
        assertThat(existingAdmin.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(existingAdmin.getCreatedByUserId()).isEqualTo(PREVIOUS_ACTOR_ID);
        assertThat(existingAdmin.getUpdatedAt()).isNotEqualTo(CREATED_AT);
        assertThat(response.active()).isFalse();
    }

    @Test
    void shouldRevokeRefreshTokensWhenDeactivatingAdminSoReactivatingItDoesNotRestoreOldSessions() {
        UserAccount existingAdmin = adminUser(PREVIOUS_ACTOR_ID);
        when(userAccountRepository.findByIdAndClubIdAndRoleForUpdate(ADMIN_ID, CLUB_ID, UserRole.ADMIN))
                .thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);

        adminService.deactivateAdmin(CURRENT_USER, ADMIN_ID);

        verify(refreshTokenService).revokeActiveTokens(ADMIN_ID);
    }

    @Test
    void shouldRevokeSessionsWhenDeactivatingAnAdmin() {
        Instant beforeDeactivation = Instant.now();
        UserAccount existingAdmin = adminUser(PREVIOUS_ACTOR_ID);
        when(userAccountRepository.findByIdAndClubIdAndRoleForUpdate(ADMIN_ID, CLUB_ID, UserRole.ADMIN))
                .thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);

        adminService.deactivateAdmin(CURRENT_USER, ADMIN_ID);

        assertThat(existingAdmin.getSessionsRevokedAt()).isBetween(beforeDeactivation, Instant.now());
    }

    @Test
    void shouldThrowAdminNotFoundWhenDeactivatingMissingAdmin() {
        when(userAccountRepository.findByIdAndClubIdAndRoleForUpdate(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminService.deactivateAdmin(CURRENT_USER, ADMIN_ID)).isInstanceOf(AdminNotFoundException.class);

        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void shouldReactivateAdminWhenFound() {
        UserAccount existingAdmin = unlinkedAdminUser(PREVIOUS_ACTOR_ID);
        existingAdmin.setActive(false);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);

        AdminResponse response = adminService.reactivateAdmin(CURRENT_USER, ADMIN_ID);

        assertThat(existingAdmin.isActive()).isTrue();
        assertThat(existingAdmin.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(existingAdmin.getCreatedByUserId()).isEqualTo(PREVIOUS_ACTOR_ID);
        assertThat(existingAdmin.getUpdatedAt()).isNotEqualTo(CREATED_AT);
        assertThat(response.active()).isTrue();
    }

    @Test
    void shouldThrowAdminNotFoundWhenReactivatingMissingAdmin() {
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminService.reactivateAdmin(CURRENT_USER, ADMIN_ID)).isInstanceOf(AdminNotFoundException.class);
    }

    @Test
    void shouldThrowMemberNotFoundWhenCreatingAdminLinkedToAMemberOfAnotherClub() {
        CreateAdminRequest request = new CreateAdminRequest(DNI, RAW_PASSWORD, "admin@example.com", 77L);
        when(userAccountRepository.existsByClubIdAndDni(CLUB_ID, DNI)).thenReturn(false);
        when(memberRepository.existsByIdAndClubId(77L, CLUB_ID)).thenReturn(false);

        assertThatThrownBy(() -> adminService.createAdmin(CURRENT_USER, request)).isInstanceOf(MemberNotFoundException.class);

        verify(userAccountRepository, never()).save(any());
    }

    @Test
    void shouldAskToPromoteWhenCreatingAnAdminForAMemberThatHasAMemberAccount() {
        CreateAdminRequest request = new CreateAdminRequest(DNI, RAW_PASSWORD, "admin@example.com", 5L);
        when(userAccountRepository.existsByMemberIdAndClubIdAndRole(5L, CLUB_ID, UserRole.MEMBER)).thenReturn(true);

        assertThatThrownBy(() -> adminService.createAdmin(CURRENT_USER, request))
                .isInstanceOf(MemberAccountMustBePromotedException.class)
                .hasMessage("member 5 already has a member account: promote it to admin instead of creating a new one");

        verify(userAccountRepository, never()).save(any());
    }

    @Test
    void shouldReportTheMemberAccountBeforeTheDuplicateDniWhenCreatingAnAdmin() {
        CreateAdminRequest request = new CreateAdminRequest(DNI, RAW_PASSWORD, "admin@example.com", 5L);
        when(userAccountRepository.existsByMemberIdAndClubIdAndRole(5L, CLUB_ID, UserRole.MEMBER)).thenReturn(true);

        assertThatThrownBy(() -> adminService.createAdmin(CURRENT_USER, request)).isInstanceOf(MemberAccountMustBePromotedException.class);

        verify(userAccountRepository, never()).existsByClubIdAndDni(any(), any());
    }

    @Test
    void shouldCreateAdminWithoutCheckingMemberWhenMemberIdIsNull() {
        CreateAdminRequest request = new CreateAdminRequest(DNI, RAW_PASSWORD, "admin@example.com", null);
        when(userAccountRepository.existsByClubIdAndDni(CLUB_ID, DNI)).thenReturn(false);
        when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(HASHED_PASSWORD);
        when(userAccountRepository.save(any(UserAccount.class))).thenReturn(adminUser());

        adminService.createAdmin(CURRENT_USER, request);

        verifyNoInteractions(memberRepository);
    }

    @Test
    void shouldThrowMemberNotFoundWhenUpdatingAdminLinkedToAMemberOfAnotherClub() {
        UserAccount existingAdmin = adminUser(PREVIOUS_ACTOR_ID);
        UpdateAdminRequest request = new UpdateAdminRequest(DNI, "new@example.com", 77L);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, DNI, ADMIN_ID)).thenReturn(false);
        when(memberRepository.existsByIdAndClubId(77L, CLUB_ID)).thenReturn(false);

        assertThatThrownBy(() -> adminService.updateAdmin(CURRENT_USER, ADMIN_ID, request)).isInstanceOf(MemberNotFoundException.class);

        verify(userAccountRepository, never()).save(any());
    }

    @Test
    void shouldReplacePasswordHashAndRevokeRefreshTokensWhenResettingPassword() {
        UserAccount existingAdmin = adminUser(PREVIOUS_ACTOR_ID);
        ResetAdminPasswordRequest request = new ResetAdminPasswordRequest("brand-new-password");
        when(userAccountRepository.findByIdAndClubIdAndRoleForUpdate(ADMIN_ID, CLUB_ID, UserRole.ADMIN))
                .thenReturn(Optional.of(existingAdmin));
        when(passwordEncoder.encode("brand-new-password")).thenReturn("new-hashed-password");
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);

        AdminResponse response = adminService.resetPassword(CURRENT_USER, ADMIN_ID, request);

        assertThat(existingAdmin.getPasswordHash()).isEqualTo("new-hashed-password");
        assertThat(existingAdmin.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(existingAdmin.getUpdatedAt()).isNotEqualTo(CREATED_AT);
        assertThat(response.id()).isEqualTo(ADMIN_ID);
        verify(refreshTokenService).revokeActiveTokens(ADMIN_ID);
    }

    @Test
    void shouldRecordWhenThePasswordWasResetSoAccessTokensIssuedBeforeStopWorking() {
        UserAccount existingAdmin = adminUser(PREVIOUS_ACTOR_ID);
        ResetAdminPasswordRequest request = new ResetAdminPasswordRequest("brand-new-password");
        when(userAccountRepository.findByIdAndClubIdAndRoleForUpdate(ADMIN_ID, CLUB_ID, UserRole.ADMIN))
                .thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);
        Instant beforeReset = Instant.now();

        adminService.resetPassword(CURRENT_USER, ADMIN_ID, request);

        assertThat(existingAdmin.getSessionsRevokedAt()).isBetween(beforeReset, Instant.now());
    }

    @Test
    void shouldThrowAdminNotFoundWhenResettingPasswordOfMissingAdmin() {
        ResetAdminPasswordRequest request = new ResetAdminPasswordRequest("brand-new-password");
        when(userAccountRepository.findByIdAndClubIdAndRoleForUpdate(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminService.resetPassword(CURRENT_USER, ADMIN_ID, request)).isInstanceOf(AdminNotFoundException.class);

        verify(userAccountRepository, never()).save(any());
        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void shouldTurnALinkedAdminIntoAMemberAccountWhenDeactivatingIt() {
        stubLinkedAdminForDeactivation(MemberStatus.ACTIVE);

        AdminResponse response = adminService.deactivateAdmin(CURRENT_USER, ADMIN_ID);

        assertThat(response.role()).isEqualTo(UserRole.MEMBER);
        assertThat(response.active()).isTrue();
    }

    @Test
    void shouldLeaveTheMemberAccountInactiveWhenDeactivatingALinkedAdminWhoseMemberIsInactive() {
        stubLinkedAdminForDeactivation(MemberStatus.INACTIVE);

        AdminResponse response = adminService.deactivateAdmin(CURRENT_USER, ADMIN_ID);

        assertThat(response.role()).isEqualTo(UserRole.MEMBER);
        assertThat(response.active()).isFalse();
    }

    @Test
    void shouldRejectPromotingAMemberWhoseAccountIsInactive() {
        UserAccount memberAccount = stubPromotableMemberAccountWithoutSave();
        memberAccount.setActive(false);
        PromoteMemberToAdminRequest request = new PromoteMemberToAdminRequest(LINKED_MEMBER_ID);

        assertThatThrownBy(() -> adminService.promoteMember(CURRENT_USER, request))
                .isInstanceOf(InvalidMemberAccountException.class)
                .hasMessage("member 5 is inactive: reactivate it before promoting it to admin");

        assertThat(memberAccount.getRole()).isEqualTo(UserRole.MEMBER);
        verify(userAccountRepository, never()).save(any());
        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void shouldPromoteTheMemberAccountToAdmin() {
        UserAccount memberAccount = stubPromotableMemberAccount();

        AdminResponse response = adminService.promoteMember(CURRENT_USER, new PromoteMemberToAdminRequest(LINKED_MEMBER_ID));

        assertThat(memberAccount.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(response.role()).isEqualTo(UserRole.ADMIN);
    }

    @Test
    void shouldRevokeSessionsWhenPromotingSoTheMemberTokenStopsWorking() {
        Instant beforePromotion = Instant.now();
        UserAccount memberAccount = stubPromotableMemberAccount();

        adminService.promoteMember(CURRENT_USER, new PromoteMemberToAdminRequest(LINKED_MEMBER_ID));

        assertThat(memberAccount.getSessionsRevokedAt()).isBetween(beforePromotion, Instant.now());
    }

    @Test
    void shouldRevokeRefreshTokensWhenPromotingAMember() {
        stubPromotableMemberAccount();

        adminService.promoteMember(CURRENT_USER, new PromoteMemberToAdminRequest(LINKED_MEMBER_ID));

        verify(refreshTokenService).revokeActiveTokens(ADMIN_ID);
    }

    @Test
    void shouldRecordWhoPromotedTheMemberWithoutTouchingTheCreator() {
        UserAccount memberAccount = stubPromotableMemberAccount();

        adminService.promoteMember(CURRENT_USER, new PromoteMemberToAdminRequest(LINKED_MEMBER_ID));

        assertThat(memberAccount.getUpdatedByUserId()).isEqualTo(ACTING_USER_ID);
        assertThat(memberAccount.getCreatedByUserId()).isEqualTo(PREVIOUS_ACTOR_ID);
    }

    @Test
    void shouldThrowMemberNotFoundWhenPromotingAMemberOfAnotherClub() {
        when(memberRepository.existsByIdAndClubId(LINKED_MEMBER_ID, CLUB_ID)).thenReturn(false);
        PromoteMemberToAdminRequest request = new PromoteMemberToAdminRequest(LINKED_MEMBER_ID);

        assertThatThrownBy(() -> adminService.promoteMember(CURRENT_USER, request)).isInstanceOf(MemberNotFoundException.class);

        verifyNoInteractions(userAccountRepository, refreshTokenService);
    }

    @Test
    void shouldThrowMemberAccountNotFoundWhenTheMemberHasNoMemberAccountToPromote() {
        when(memberRepository.existsByIdAndClubId(LINKED_MEMBER_ID, CLUB_ID)).thenReturn(true);
        when(userAccountRepository.findByMemberIdAndClubIdAndRoleForUpdate(LINKED_MEMBER_ID, CLUB_ID, UserRole.MEMBER))
                .thenReturn(Optional.empty());
        PromoteMemberToAdminRequest request = new PromoteMemberToAdminRequest(LINKED_MEMBER_ID);

        assertThatThrownBy(() -> adminService.promoteMember(CURRENT_USER, request))
                .isInstanceOf(MemberAccountNotFoundException.class)
                .hasMessage("member 5 has no member account");

        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void shouldRejectLinkingAMemberToAnInactiveAdmin() {
        UserAccount inactiveAdmin = unlinkedAdminUser(PREVIOUS_ACTOR_ID);
        inactiveAdmin.setActive(false);
        UpdateAdminRequest request = new UpdateAdminRequest(DNI, "admin@example.com", LINKED_MEMBER_ID);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(inactiveAdmin));

        assertThatThrownBy(() -> adminService.updateAdmin(CURRENT_USER, ADMIN_ID, request))
                .isInstanceOf(InactiveAdminCannotBeLinkedException.class)
                .hasMessage("admin 10 is inactive: reactivate it before linking it to a member");

        verify(userAccountRepository, never()).save(any());
    }

    @Test
    void shouldStillUpdateAnInactiveAdminThatStaysUnlinked() {
        UserAccount inactiveAdmin = unlinkedAdminUser(PREVIOUS_ACTOR_ID);
        inactiveAdmin.setActive(false);
        UpdateAdminRequest request = new UpdateAdminRequest(DNI, "updated@example.com", null);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(inactiveAdmin));
        when(userAccountRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, DNI, ADMIN_ID)).thenReturn(false);
        when(userAccountRepository.save(inactiveAdmin)).thenReturn(inactiveAdmin);

        AdminResponse response = adminService.updateAdmin(CURRENT_USER, ADMIN_ID, request);

        assertThat(response.email()).isEqualTo("updated@example.com");
    }

    @Test
    void shouldAskToPromoteWhenLinkingAnAdminToAMemberThatHasAMemberAccount() {
        UserAccount existingAdmin = unlinkedAdminUser(PREVIOUS_ACTOR_ID);
        UpdateAdminRequest request = new UpdateAdminRequest(DNI, "admin@example.com", 9L);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.existsByMemberIdAndClubIdAndRole(9L, CLUB_ID, UserRole.MEMBER)).thenReturn(true);

        assertThatThrownBy(() -> adminService.updateAdmin(CURRENT_USER, ADMIN_ID, request))
                .isInstanceOf(MemberAccountMustBePromotedException.class)
                .hasMessage("member 9 already has a member account: promote it to admin instead of creating a new one");

        verify(userAccountRepository, never()).save(any());
        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void shouldRevokeSessionsWhenTheLinkedMemberChangesSoTheOldTokenStopsActingAsThePreviousMember() {
        Instant beforeUpdate = Instant.now();
        UserAccount existingAdmin = stubAdminForUpdate(9L);

        adminService.updateAdmin(CURRENT_USER, ADMIN_ID, new UpdateAdminRequest(DNI, "admin@example.com", 9L));

        assertThat(existingAdmin.getSessionsRevokedAt()).isBetween(beforeUpdate, Instant.now());
        verify(refreshTokenService).revokeActiveTokens(ADMIN_ID);
    }

    @Test
    void shouldRevokeSessionsWhenTheAdminIsUnlinkedFromItsMember() {
        UserAccount existingAdmin = stubAdminForUpdate(null);

        adminService.updateAdmin(CURRENT_USER, ADMIN_ID, new UpdateAdminRequest(DNI, "admin@example.com", null));

        assertThat(existingAdmin.getSessionsRevokedAt()).isNotNull();
        verify(refreshTokenService).revokeActiveTokens(ADMIN_ID);
    }

    @Test
    void shouldKeepSessionsWhenTheLinkedMemberStaysTheSame() {
        UserAccount existingAdmin = stubAdminForUpdate(LINKED_MEMBER_ID);

        adminService.updateAdmin(CURRENT_USER, ADMIN_ID, new UpdateAdminRequest(DNI, "updated@example.com", LINKED_MEMBER_ID));

        assertThat(existingAdmin.getSessionsRevokedAt()).isNull();
        verifyNoInteractions(refreshTokenService);
    }

    private UserAccount stubAdminForUpdate(Long requestedMemberId) {
        UserAccount existingAdmin = adminUser(PREVIOUS_ACTOR_ID);
        when(userAccountRepository.findByIdAndClubIdAndRole(ADMIN_ID, CLUB_ID, UserRole.ADMIN)).thenReturn(Optional.of(existingAdmin));
        when(userAccountRepository.existsByClubIdAndDniAndIdNot(CLUB_ID, DNI, ADMIN_ID)).thenReturn(false);
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);

        if (requestedMemberId != null) {
            when(memberRepository.existsByIdAndClubId(requestedMemberId, CLUB_ID)).thenReturn(true);
        }

        return existingAdmin;
    }

    private UserAccount stubPromotableMemberAccount() {
        UserAccount memberAccount = stubPromotableMemberAccountWithoutSave();
        when(userAccountRepository.save(memberAccount)).thenReturn(memberAccount);

        return memberAccount;
    }

    private UserAccount stubPromotableMemberAccountWithoutSave() {
        UserAccount memberAccount = adminUser(PREVIOUS_ACTOR_ID);
        memberAccount.setRole(UserRole.MEMBER);
        when(memberRepository.existsByIdAndClubId(LINKED_MEMBER_ID, CLUB_ID)).thenReturn(true);
        when(userAccountRepository.findByMemberIdAndClubIdAndRoleForUpdate(LINKED_MEMBER_ID, CLUB_ID, UserRole.MEMBER))
                .thenReturn(Optional.of(memberAccount));

        return memberAccount;
    }

    private void stubLinkedAdminForDeactivation(MemberStatus memberStatus) {
        UserAccount existingAdmin = adminUser(PREVIOUS_ACTOR_ID);
        Member linkedMember = Member.builder().id(LINKED_MEMBER_ID).clubId(CLUB_ID).status(memberStatus).build();
        when(userAccountRepository.findByIdAndClubIdAndRoleForUpdate(ADMIN_ID, CLUB_ID, UserRole.ADMIN))
                .thenReturn(Optional.of(existingAdmin));
        when(memberRepository.findByIdAndClubId(LINKED_MEMBER_ID, CLUB_ID)).thenReturn(Optional.of(linkedMember));
        when(userAccountRepository.save(existingAdmin)).thenReturn(existingAdmin);
    }

    private UserAccount unlinkedAdminUser(Long actorId) {
        UserAccount admin = adminUser(actorId);
        admin.setMemberId(null);

        return admin;
    }

    private UserAccount adminUser() {
        return adminUser(ACTING_USER_ID);
    }

    private UserAccount adminUser(Long actorId) {
        return UserAccount.builder()
                .id(ADMIN_ID)
                .clubId(CLUB_ID)
                .memberId(LINKED_MEMBER_ID)
                .dni(DNI)
                .passwordHash(HASHED_PASSWORD)
                .role(UserRole.ADMIN)
                .email("admin@example.com")
                .createdAt(CREATED_AT)
                .updatedAt(CREATED_AT)
                .createdByUserId(actorId)
                .updatedByUserId(actorId)
                .build();
    }
}

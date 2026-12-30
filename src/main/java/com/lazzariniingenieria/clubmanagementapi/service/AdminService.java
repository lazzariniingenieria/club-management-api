package com.lazzariniingenieria.clubmanagementapi.service;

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
import com.lazzariniingenieria.clubmanagementapi.repository.MemberRepository;
import com.lazzariniingenieria.clubmanagementapi.repository.UserAccountRepository;
import com.lazzariniingenieria.clubmanagementapi.security.AuthenticatedUser;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminService {

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final AdminMapper adminMapper;
    private final MemberRepository memberRepository;
    private final RefreshTokenService refreshTokenService;

    public AdminResponse createAdmin(AuthenticatedUser currentUser, CreateAdminRequest request) {
        Long clubId = currentUser.clubId();
        validateMemberHasNoMemberAccount(clubId, request.memberId());
        boolean dniInUse = userAccountRepository.existsByClubIdAndDni(clubId, request.dni());

        if (dniInUse) {
            throw new DuplicateDniException(request.dni());
        }

        validateMemberBelongsToClub(clubId, request.memberId());

        Instant now = Instant.now();
        UserAccount admin = UserAccount.builder()
                .clubId(clubId)
                .dni(request.dni())
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(UserRole.ADMIN)
                .email(request.email())
                .memberId(request.memberId())
                .createdAt(now)
                .updatedAt(now)
                .createdByUserId(currentUser.userAccountId())
                .updatedByUserId(currentUser.userAccountId())
                .build();

        UserAccount savedAdmin = userAccountRepository.save(admin);
        log.info("Created admin userAccountId={} for clubId={}", savedAdmin.getId(), clubId);

        return adminMapper.toResponse(savedAdmin);
    }

    public List<AdminResponse> listAdmins(Long clubId) {
        List<UserAccount> admins = userAccountRepository.findByClubIdAndRoleOrderByCreatedAtDesc(clubId, UserRole.ADMIN);

        return adminMapper.toResponseList(admins);
    }

    public AdminResponse getAdmin(Long clubId, Long adminId) {
        UserAccount admin = findAdminOrThrow(clubId, adminId);

        return adminMapper.toResponse(admin);
    }

    @Transactional
    public AdminResponse updateAdmin(AuthenticatedUser currentUser, Long adminId, UpdateAdminRequest request) {
        Long clubId = currentUser.clubId();
        UserAccount admin = findAdminOrThrow(clubId, adminId);
        validateUpdate(clubId, admin, request);
        boolean linkedMemberChanged = !Objects.equals(admin.getMemberId(), request.memberId());

        admin.setDni(request.dni());
        admin.setEmail(request.email());
        admin.setMemberId(request.memberId());
        markUpdated(admin, currentUser.userAccountId());

        if (linkedMemberChanged) {
            admin.setSessionsRevokedAt(Instant.now());
            refreshTokenService.revokeActiveTokens(adminId);
        }

        UserAccount savedAdmin = userAccountRepository.save(admin);
        log.info("Updated admin userAccountId={} for clubId={}: linkedMemberChanged={}", adminId, clubId, linkedMemberChanged);

        return adminMapper.toResponse(savedAdmin);
    }

    @Transactional
    public AdminResponse deactivateAdmin(AuthenticatedUser currentUser, Long adminId) {
        Long clubId = currentUser.clubId();
        UserAccount admin = findAdminForUpdateOrThrow(clubId, adminId);
        removeAdminAccess(admin);
        admin.setSessionsRevokedAt(Instant.now());
        markUpdated(admin, currentUser.userAccountId());

        UserAccount savedAdmin = userAccountRepository.save(admin);
        refreshTokenService.revokeActiveTokens(adminId);
        log.info("Deactivated admin userAccountId={} for clubId={}: now role={} active={}", adminId, clubId, admin.getRole(),
                admin.isActive());

        return adminMapper.toResponse(savedAdmin);
    }

    public AdminResponse reactivateAdmin(AuthenticatedUser currentUser, Long adminId) {
        Long clubId = currentUser.clubId();
        UserAccount admin = findAdminOrThrow(clubId, adminId);
        admin.setActive(true);
        markUpdated(admin, currentUser.userAccountId());

        UserAccount savedAdmin = userAccountRepository.save(admin);
        log.info("Reactivated admin userAccountId={} for clubId={}", adminId, clubId);

        return adminMapper.toResponse(savedAdmin);
    }

    @Transactional
    public AdminResponse resetPassword(AuthenticatedUser currentUser, Long adminId, ResetAdminPasswordRequest request) {
        Long clubId = currentUser.clubId();
        UserAccount admin = findAdminForUpdateOrThrow(clubId, adminId);
        admin.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        admin.setSessionsRevokedAt(Instant.now());
        markUpdated(admin, currentUser.userAccountId());

        UserAccount savedAdmin = userAccountRepository.save(admin);
        refreshTokenService.revokeActiveTokens(adminId);
        log.info("Reset password for admin userAccountId={} in clubId={}", adminId, clubId);

        return adminMapper.toResponse(savedAdmin);
    }

    @Transactional
    public AdminResponse promoteMember(AuthenticatedUser currentUser, PromoteMemberToAdminRequest request) {
        Long clubId = currentUser.clubId();
        Long memberId = request.memberId();
        validateMemberBelongsToClub(clubId, memberId);
        UserAccount account = findMemberAccountForUpdateOrThrow(clubId, memberId);
        validateAccountIsActive(account);
        account.setRole(UserRole.ADMIN);
        account.setSessionsRevokedAt(Instant.now());
        markUpdated(account, currentUser.userAccountId());

        UserAccount savedAccount = userAccountRepository.save(account);
        refreshTokenService.revokeActiveTokens(account.getId());
        log.info("Promoted member account userAccountId={} of memberId={} to admin in clubId={}", account.getId(), memberId, clubId);

        return adminMapper.toResponse(savedAccount);
    }

    private void validateUpdate(Long clubId, UserAccount admin, UpdateAdminRequest request) {
        validateMemberCanBeLinked(admin, request.memberId());
        validateMemberHasNoMemberAccount(clubId, request.memberId());
        boolean dniTakenByAnotherAccount = userAccountRepository.existsByClubIdAndDniAndIdNot(clubId, request.dni(), admin.getId());

        if (dniTakenByAnotherAccount) {
            throw new DuplicateDniException(request.dni());
        }

        validateMemberBelongsToClub(clubId, request.memberId());
    }

    private void validateMemberCanBeLinked(UserAccount admin, Long memberId) {
        boolean linksAMemberToAnInactiveAdmin = memberId != null && !admin.isActive();

        if (linksAMemberToAnInactiveAdmin) {
            throw new InactiveAdminCannotBeLinkedException(admin.getId());
        }
    }

    private void validateAccountIsActive(UserAccount account) {
        if (!account.isActive()) {
            Long memberId = account.getMemberId();
            throw new InvalidMemberAccountException("member " + memberId + " is inactive: reactivate it before promoting it to admin");
        }
    }

    private void removeAdminAccess(UserAccount admin) {
        if (admin.getMemberId() != null) {
            admin.setRole(UserRole.MEMBER);
            admin.setActive(isActiveMember(admin.getClubId(), admin.getMemberId()));

            return;
        }

        admin.setActive(false);
    }

    private boolean isActiveMember(Long clubId, Long memberId) {
        Optional<Member> member = memberRepository.findByIdAndClubId(memberId, clubId);

        return member.isPresent() && member.get().getStatus() == MemberStatus.ACTIVE;
    }

    private void validateMemberBelongsToClub(Long clubId, Long memberId) {
        if (memberId == null) {
            return;
        }

        boolean memberExists = memberRepository.existsByIdAndClubId(memberId, clubId);

        if (!memberExists) {
            throw new MemberNotFoundException(memberId);
        }
    }

    private void validateMemberHasNoMemberAccount(Long clubId, Long memberId) {
        if (memberId == null) {
            return;
        }

        boolean memberHasMemberAccount = userAccountRepository.existsByMemberIdAndClubIdAndRole(memberId, clubId, UserRole.MEMBER);

        if (memberHasMemberAccount) {
            throw new MemberAccountMustBePromotedException(memberId);
        }
    }

    private void markUpdated(UserAccount admin, Long actingUserId) {
        admin.setUpdatedAt(Instant.now());
        admin.setUpdatedByUserId(actingUserId);
    }

    private UserAccount findAdminOrThrow(Long clubId, Long adminId) {
        return userAccountRepository
                .findByIdAndClubIdAndRole(adminId, clubId, UserRole.ADMIN)
                .orElseThrow(() -> new AdminNotFoundException(adminId));
    }

    private UserAccount findMemberAccountForUpdateOrThrow(Long clubId, Long memberId) {
        return userAccountRepository
                .findByMemberIdAndClubIdAndRoleForUpdate(memberId, clubId, UserRole.MEMBER)
                .orElseThrow(() -> new MemberAccountNotFoundException(memberId));
    }

    private UserAccount findAdminForUpdateOrThrow(Long clubId, Long adminId) {
        return userAccountRepository
                .findByIdAndClubIdAndRoleForUpdate(adminId, clubId, UserRole.ADMIN)
                .orElseThrow(() -> new AdminNotFoundException(adminId));
    }
}

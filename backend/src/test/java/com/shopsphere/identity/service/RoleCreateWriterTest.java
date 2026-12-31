package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.CreateRoleRequest;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import java.sql.SQLException;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

/** Đơn vị cho {@link RoleCreateWriter} (ticket 0044): kiểm trùng, mặc định an toàn, audit, dịch lỗi unique. XC-15..17, 20, 21. */
class RoleCreateWriterTest {

    private final RoleRepository roles = mock(RoleRepository.class);
    private final SecurityEventRepository events = mock(SecurityEventRepository.class);
    private final RoleCreateWriter writer = new RoleCreateWriter(roles, events);
    private final UUID actor = UUID.randomUUID();
    private final CreateRoleRequest request = new CreateRoleRequest("ORDER_MANAGER", "Order Manager", "Mô tả");
    private final ClientContext client = new ClientContext("127.0.0.1", "JUnit", "admin-20261231023000000");

    /** Mã đã có (kể cả đã xóa mềm hay system) → 409 và không ghi role, không ghi audit. */
    @Test
    void existingCodeIsConflictWithoutWrites() {
        when(roles.existsByCodeIgnoreCaseIncludingDeleted("ORDER_MANAGER")).thenReturn(true);

        assertThatThrownBy(() -> writer.create(actor, request, client)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.ROLE_CODE_ALREADY_EXISTS);
        verify(roles, never()).saveAndFlush(any());
        verify(events, never()).save(any());
    }

    /** Role lưu với is_system=false, is_assignable=true; audit ROLE_CREATED đúng trường, user_id null, không chứa token. */
    @Test
    void savesCustomRoleAndAuditsIt() {
        when(roles.saveAndFlush(any(Role.class))).thenAnswer(i -> {
            Role role = i.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(role, "id", UUID.randomUUID()); // id do Hibernate sinh khi lưu thật
            return role;
        });

        Role saved = writer.create(actor, request, client);

        assertThat(saved.isSystem()).isFalse();
        assertThat(saved.isAssignable()).isTrue();
        assertThat(saved.getCode()).isEqualTo("ORDER_MANAGER");
        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events).save(captor.capture());
        SecurityEvent e = captor.getValue();
        assertThat(e.getEventType()).isEqualTo(SecurityEventType.ROLE_CREATED);
        assertThat(e.getUserId()).isNull();
        assertThat(e.getActorUserId()).isEqualTo(actor);
        assertThat(e.getMetadata()).containsEntry("roleCode", "ORDER_MANAGER").containsEntry("roleName", "Order Manager")
                .containsEntry("isSystem", false).containsEntry("clientMessageId", "admin-20261231023000000")
                .containsKeys("roleId");
    }

    /** XC-20: vi phạm uq_roles_code (đua ghi) → 409; vi phạm ràng buộc khác → trả lại nguyên (thành 500). */
    @Test
    void translatesUniqueViolation() {
        ConstraintViolationException cve = new ConstraintViolationException("dup", new SQLException("x"), "uq_roles_code");
        DataIntegrityViolationException dup = new DataIntegrityViolationException("dup", cve);
        when(roles.saveAndFlush(any(Role.class))).thenThrow(dup);

        assertThatThrownBy(() -> writer.create(actor, request, client)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.ROLE_CODE_ALREADY_EXISTS);
        verify(events, never()).save(any());

        DataIntegrityViolationException other = new DataIntegrityViolationException("other",
                new ConstraintViolationException("o", new SQLException("x"), "ck_other"));
        assertThat(RoleCreateWriter.translate(other)).isSameAs(other);
        assertThat(RoleCreateWriter.translate(new DataIntegrityViolationException("duplicate key uq_roles_code")))
                .isInstanceOf(ApiException.class);
    }

    /** Ghi trong một transaction. */
    @Test
    void createIsTransactional() throws Exception {
        assertThat(RoleCreateWriter.class.getMethod("create", UUID.class, CreateRoleRequest.class, ClientContext.class)
                .isAnnotationPresent(Transactional.class)).isTrue();
    }
}

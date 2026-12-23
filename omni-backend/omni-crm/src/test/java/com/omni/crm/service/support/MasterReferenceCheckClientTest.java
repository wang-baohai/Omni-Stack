package com.omni.crm.service.support;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.crm.client.MasterInternalClient;
import feign.FeignException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * CRM 客户删除前主数据引用校验测试（验证失败关闭 503 与在途引用 409）。
 */
@ExtendWith(MockitoExtension.class)
class MasterReferenceCheckClientTest {

    @Mock private MasterInternalClient masterInternalClient;
    @InjectMocks private MasterReferenceCheckClient client;

    /** 初始化租户身份。 */
    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(12L, 3L, "sales"));
    }

    /** 清理租户身份。 */
    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    /** Master 不可用时必须失败关闭返回 503。 */
    @Test
    void shouldFailClosed503WhenMasterThrowsFeignException() {
        when(masterInternalClient.resolve(3L, 3L, "CRM", "CUSTOMER", "10"))
                .thenThrow(mock(FeignException.class));

        assertThatThrownBy(() -> client.requireNoActiveReferences(10L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);
    }

    /** 尚未建立主数据映射（R.code=404）时允许删除。 */
    @Test
    void shouldAllowDeleteWhenMappingNotFound404() {
        when(masterInternalClient.resolve(3L, 3L, "CRM", "CUSTOMER", "10"))
                .thenReturn(R.fail(404, "not found"));

        assertThatCode(() -> client.requireNoActiveReferences(10L)).doesNotThrowAnyException();
    }

    /** 存在销售或财务在途引用时必须返回 409 拒绝删除。 */
    @Test
    void shouldReject409WhenActiveReferencesExist() {
        MasterInternalClient.SourceMapping mapping = new MasterInternalClient.SourceMapping();
        mapping.setTargetType("PARTNER");
        mapping.setTargetId(88L);
        when(masterInternalClient.resolve(3L, 3L, "CRM", "CUSTOMER", "10"))
                .thenReturn(R.ok(mapping));
        when(masterInternalClient.activeReferenceCount(3L, 3L, 88L))
                .thenReturn(R.ok(2L));

        assertThatThrownBy(() -> client.requireNoActiveReferences(10L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }
}

package com.omni.inventory.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.inventory.entity.InvInboxEvent;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/** InvInboxEvent Mapper。 */
public interface InvInboxEventMapper extends BaseMapper<InvInboxEvent> {

    /** 跨租户扫描到期的质检收件标识，实际执行仍按该收件自己的租户加锁。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT id, tenant_id FROM inv_inbox_event
            WHERE consumer_name = 'inventory-warehouse-receipt' AND status = 'WAITING_RECEIPT'
              AND next_retry_at <= CURRENT_TIMESTAMP
            ORDER BY next_retry_at, id LIMIT 30
            """)
    List<InvInboxEvent> dueQualityReceipts();

    /** 在处理事务回滚后保留原收件，推迟单笔技术失败的重试。 */
    @InterceptorIgnore(tenantLine = "true")
    @Update("""
            UPDATE inv_inbox_event
            SET next_retry_at = DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 30 SECOND),
                error_message = '仓储质检接续暂时失败，等待重试'
            WHERE tenant_id = #{tenantId} AND id = #{id} AND consumer_name = 'inventory-warehouse-receipt'
              AND status = 'WAITING_RECEIPT' AND next_retry_at <= CURRENT_TIMESTAMP
            """)
    int postponeQualityReceipt(@Param("tenantId") Long tenantId, @Param("id") Long id);
}

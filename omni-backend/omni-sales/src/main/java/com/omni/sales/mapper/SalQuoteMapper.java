package com.omni.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.sales.entity.SalQuote;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 销售报价 Mapper。 */
public interface SalQuoteMapper extends BaseMapper<SalQuote> {

    /**
     * 锁定报价。
     *
     * @param tenantId 租户 ID
     * @param id 报价 ID
     * @return 报价
     */
    @Select("SELECT * FROM sal_quote WHERE tenant_id = #{tenantId} AND id = #{id} FOR UPDATE")
    SalQuote selectForUpdate(@Param("tenantId") Long tenantId, @Param("id") Long id);
}

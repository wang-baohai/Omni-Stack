package com.omni.master.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.master.entity.MdPartnerGroupMember;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;

/**
 * 客商群组成员 Mapper。
 *
 * @author Omni-Stack Team
 */
public interface MdPartnerGroupMemberMapper extends BaseMapper<MdPartnerGroupMember> {

    /**
     * 物理删除群组成员，避免逻辑删除记录占用成员唯一键导致无法重新加入。
     *
     * @param tenantId  租户 ID
     * @param groupId   群组 ID
     * @param partnerId 成员伙伴 ID
     * @return 删除行数
     */
    @Delete("DELETE FROM md_partner_group_member WHERE tenant_id = #{tenantId} "
            + "AND group_id = #{groupId} AND partner_id = #{partnerId}")
    int deleteMemberPhysically(@Param("tenantId") Long tenantId,
                               @Param("groupId") Long groupId,
                               @Param("partnerId") Long partnerId);
}

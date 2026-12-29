package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingMasterDataDtos;

/**
 * 运价多态分组服务接口（含 INCLUDE/EXCLUDE 匹配、引用锁与三级缓存失效）。
 *
 * @author Omni-Stack Team
 */
public interface PricingGroupService {

    /** 分页查询分组列表（含成员列表） */
    PageResult<PricingMasterDataDtos.GroupDetailVO> pageGroups(int pageNum, int pageSize,
                                                               String groupType, String keyword, String status);

    /** 按分组 ID 获取分组详情与成员（走三级缓存） */
    PricingMasterDataDtos.GroupDetailVO getGroupDetail(Long groupId);

    /** 新增或更新分组与成员（含引用锁保护与事务提交后三级缓存失效） */
    PricingMasterDataDtos.GroupDetailVO saveGroup(Long id, PricingMasterDataDtos.GroupSaveRequest request);

    /** 删除分组（存在引用时拒绝删除） */
    void deleteGroup(Long id);

    /** 判断候选值是否命中指定分组（同时支持分组级与成员级 INCLUDE/EXCLUDE 语义） */
    boolean matchesGroup(Long groupId, String candidateCode);

    /** 按分组类型与编码匹配候选值 */
    boolean matchesGroupByCode(String groupType, String groupCode, String candidateCode);

    /** 原子调整分组引用计数（正数加引用，负数释放引用） */
    void adjustReferenceCount(Long groupId, int delta);
}

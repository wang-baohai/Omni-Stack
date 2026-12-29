package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.cache.PricingGroupCacheManager;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcGroup;
import com.omni.pricing.entity.PrcGroupMember;
import com.omni.pricing.mapper.PrcGroupMapper;
import com.omni.pricing.mapper.PrcGroupMemberMapper;
import com.omni.pricing.service.PricingGroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 运价多态分组服务实现（支持 INCLUDE/EXCLUDE 语义、协议引用禁止编辑锁与 afterCommit 三级缓存失效）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PricingGroupServiceImpl implements PricingGroupService {

    private final PrcGroupMapper groupMapper;
    private final PrcGroupMemberMapper memberMapper;
    private final PricingGroupCacheManager cacheManager;

    /** {@inheritDoc} */
    @Override
    public PageResult<PricingMasterDataDtos.GroupDetailVO> pageGroups(int pageNum, int pageSize,
                                                                      String groupType, String keyword, String status) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcGroup> wrapper = new LambdaQueryWrapper<PrcGroup>()
                .orderByAsc(PrcGroup::getGroupType, PrcGroup::getGroupCode);
        if (StringUtils.hasText(groupType)) {
            wrapper.eq(PrcGroup::getGroupType, upper(groupType));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcGroup::getStatus, upper(status));
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(PrcGroup::getGroupCode, kw).or().like(PrcGroup::getGroupName, kw));
        }
        Page<PrcGroup> page = groupMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        if (page.getRecords().isEmpty()) {
            return new PageResult<>(List.of(), page.getTotal(), safePageSize, safePageNum);
        }
        List<Long> groupIds = page.getRecords().stream().map(PrcGroup::getId).toList();
        Map<Long, List<PrcGroupMember>> membersByGroup = memberMapper.selectList(
                        new LambdaQueryWrapper<PrcGroupMember>()
                                .in(PrcGroupMember::getGroupId, groupIds)
                                .orderByAsc(PrcGroupMember::getSortOrder, PrcGroupMember::getMemberCode))
                .stream()
                .collect(Collectors.groupingBy(PrcGroupMember::getGroupId));

        List<PricingMasterDataDtos.GroupDetailVO> records = page.getRecords().stream()
                .map(g -> toDetailVO(g, membersByGroup.getOrDefault(g.getId(), List.of())))
                .toList();
        return new PageResult<>(records, page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    public PricingMasterDataDtos.GroupDetailVO getGroupDetail(Long groupId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return cacheManager.getOrLoad(tenantId, groupId, () -> loadGroupFromDb(groupId));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingMasterDataDtos.GroupDetailVO saveGroup(Long id, PricingMasterDataDtos.GroupSaveRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String groupType = upper(request.getGroupType());
        String groupCode = upper(request.getGroupCode());
        String matchMode = StringUtils.hasText(request.getMatchMode()) ? upper(request.getMatchMode()) : "INCLUDE";

        Long dup = groupMapper.selectCount(new LambdaQueryWrapper<PrcGroup>()
                .eq(PrcGroup::getGroupType, groupType)
                .eq(PrcGroup::getGroupCode, groupCode)
                .ne(id != null, PrcGroup::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "同类型分组编码已存在: " + groupType + "/" + groupCode);
        }

        PrcGroup entity;
        if (id != null) {
            entity = groupMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "分组记录不存在");
            }
            if (entity.getRefCount() != null && entity.getRefCount() > 0) {
                boolean structuralChange = !entity.getGroupType().equalsIgnoreCase(groupType)
                        || !entity.getGroupCode().equalsIgnoreCase(groupCode)
                        || !entity.getMatchMode().equalsIgnoreCase(matchMode);
                if (structuralChange) {
                    throw new BusinessException(409, "该分组已被协议或规则引用，禁止修改分组类型、编码或包含/排除模式");
                }
            }
        } else {
            entity = new PrcGroup();
            entity.setTenantId(tenantId);
            entity.setRefCount(0);
        }

        entity.setGroupType(groupType);
        entity.setGroupCode(groupCode);
        entity.setGroupName(request.getGroupName().trim());
        entity.setMatchMode(matchMode);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);

        if (id != null) {
            groupMapper.updateById(entity);
        } else {
            groupMapper.insert(entity);
        }

        if (request.getMembers() != null) {
            replaceMembers(tenantId, entity.getId(), request.getMembers());
        }

        cacheManager.evictAfterCommit(tenantId, entity.getId());
        return loadGroupFromDb(entity.getId());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteGroup(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        PrcGroup entity = groupMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "分组记录不存在");
        }
        if (entity.getRefCount() != null && entity.getRefCount() > 0) {
            throw new BusinessException(409, "该分组已被协议或规则引用，禁止删除");
        }
        memberMapper.delete(new LambdaQueryWrapper<PrcGroupMember>().eq(PrcGroupMember::getGroupId, id));
        groupMapper.deleteById(id);
        cacheManager.evictAfterCommit(tenantId, id);
    }

    /** {@inheritDoc} */
    @Override
    public boolean matchesGroup(Long groupId, String candidateCode) {
        if (groupId == null || !StringUtils.hasText(candidateCode)) {
            return false;
        }
        PricingMasterDataDtos.GroupDetailVO detail = getGroupDetail(groupId);
        if (detail == null || !"ACTIVE".equalsIgnoreCase(detail.status())) {
            return false;
        }
        return evaluateMatch(detail, upper(candidateCode));
    }

    /** {@inheritDoc} */
    @Override
    public boolean matchesGroupByCode(String groupType, String groupCode, String candidateCode) {
        if (!StringUtils.hasText(groupType) || !StringUtils.hasText(groupCode) || !StringUtils.hasText(candidateCode)) {
            return false;
        }
        PrcGroup group = groupMapper.selectOne(new LambdaQueryWrapper<PrcGroup>()
                .eq(PrcGroup::getGroupType, upper(groupType))
                .eq(PrcGroup::getGroupCode, upper(groupCode))
                .eq(PrcGroup::getStatus, "ACTIVE")
                .last("LIMIT 1"));
        if (group == null) {
            return false;
        }
        return matchesGroup(group.getId(), candidateCode);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void adjustReferenceCount(Long groupId, int delta) {
        PrcGroup group = groupMapper.selectById(groupId);
        if (group == null) {
            throw new BusinessException(404, "分组记录不存在: " + groupId);
        }
        int next = Math.max(0, (group.getRefCount() != null ? group.getRefCount() : 0) + delta);
        group.setRefCount(next);
        groupMapper.updateById(group);
        cacheManager.evictAfterCommit(group.getTenantId(), groupId);
    }

    private boolean evaluateMatch(PricingMasterDataDtos.GroupDetailVO detail, String normalizedCandidate) {
        List<PricingMasterDataDtos.GroupMemberVO> members = detail.members() != null ? detail.members() : List.of();
        Set<String> included = new HashSet<>();
        Set<String> excluded = new HashSet<>();
        for (PricingMasterDataDtos.GroupMemberVO m : members) {
            String code = upper(m.memberCode());
            if ("EXCLUDE".equalsIgnoreCase(m.memberMode())) {
                excluded.add(code);
            } else {
                included.add(code);
            }
        }
        if ("EXCLUDE".equalsIgnoreCase(detail.matchMode())) {
            // 排除组：只要不在成员集合中即视为命中
            return !included.contains(normalizedCandidate) && !excluded.contains(normalizedCandidate);
        }
        // 包含组：先看显式排除成员，再看包含成员
        if (excluded.contains(normalizedCandidate)) {
            return false;
        }
        return included.contains(normalizedCandidate);
    }

    private void replaceMembers(Long tenantId, Long groupId, List<PricingMasterDataDtos.GroupMemberInput> inputs) {
        memberMapper.delete(new LambdaQueryWrapper<PrcGroupMember>().eq(PrcGroupMember::getGroupId, groupId));
        Set<String> seen = new HashSet<>();
        int index = 1;
        for (PricingMasterDataDtos.GroupMemberInput input : inputs) {
            String code = upper(input.getMemberCode());
            if (!seen.add(code)) {
                throw new BusinessException(400, "分组成员代码重复: " + code);
            }
            PrcGroupMember member = new PrcGroupMember();
            member.setTenantId(tenantId);
            member.setGroupId(groupId);
            member.setMemberCode(code);
            member.setMemberName(StringUtils.hasText(input.getMemberName()) ? input.getMemberName().trim() : null);
            member.setMemberMode(StringUtils.hasText(input.getMemberMode()) ? upper(input.getMemberMode()) : "INCLUDE");
            member.setSortOrder(input.getSortOrder() != null ? input.getSortOrder() : index);
            memberMapper.insert(member);
            index++;
        }
    }

    private PricingMasterDataDtos.GroupDetailVO loadGroupFromDb(Long groupId) {
        PrcGroup group = groupMapper.selectById(groupId);
        if (group == null) {
            return null;
        }
        List<PrcGroupMember> members = memberMapper.selectList(new LambdaQueryWrapper<PrcGroupMember>()
                .eq(PrcGroupMember::getGroupId, groupId)
                .orderByAsc(PrcGroupMember::getSortOrder, PrcGroupMember::getMemberCode));
        return toDetailVO(group, members);
    }

    private PricingMasterDataDtos.GroupDetailVO toDetailVO(PrcGroup group, List<PrcGroupMember> members) {
        List<PricingMasterDataDtos.GroupMemberVO> memberVos = members.stream()
                .map(m -> new PricingMasterDataDtos.GroupMemberVO(
                        m.getId(), m.getGroupId(), m.getMemberCode(), m.getMemberName(), m.getMemberMode(), m.getSortOrder()))
                .toList();
        return new PricingMasterDataDtos.GroupDetailVO(
                group.getId(),
                group.getGroupType(),
                group.getGroupCode(),
                group.getGroupName(),
                group.getMatchMode(),
                group.getRefCount() != null ? group.getRefCount() : 0,
                group.getStatus(),
                group.getRemark(),
                memberVos);
    }

    private String upper(String val) {
        return val.trim().toUpperCase(Locale.ROOT);
    }
}

package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerGroup;
import com.omni.master.entity.MdPartnerGroupMember;
import com.omni.master.mapper.MdPartnerGroupMapper;
import com.omni.master.mapper.MdPartnerGroupMemberMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.service.PartnerGroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 客商集团/关联群组服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PartnerGroupServiceImpl implements PartnerGroupService {

    private final MdPartnerGroupMapper groupMapper;
    private final MdPartnerGroupMemberMapper memberMapper;
    private final MdPartnerMapper partnerMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<MasterViews.PartnerGroupVO> pageGroups(MasterRequests.PartnerGroupQuery query) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LambdaQueryWrapper<MdPartnerGroup> wrapper = new LambdaQueryWrapper<MdPartnerGroup>()
                .eq(MdPartnerGroup::getTenantId, tenantId)
                .eq(query.getStatus() != null, MdPartnerGroup::getStatus, query.getStatus())
                .eq(StringUtils.hasText(query.getGroupType()), MdPartnerGroup::getGroupType, query.getGroupType())
                .and(StringUtils.hasText(query.getKeyword()), item -> item
                        .like(MdPartnerGroup::getGroupCode, query.getKeyword())
                        .or().like(MdPartnerGroup::getGroupName, query.getKeyword()))
                .orderByAsc(MdPartnerGroup::getGroupCode);
        Page<MdPartnerGroup> page = groupMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper);
        return new PageResult<>(page.getRecords().stream().map(this::toVO).toList(),
                page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerGroupVO getGroup(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return toVO(requireGroup(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerGroupVO createGroup(MasterRequests.PartnerGroupRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (!StringUtils.hasText(request.getGroupCode())) {
            throw new BusinessException(400, "群组编码不能为空");
        }
        String code = request.getGroupCode().trim().toUpperCase(Locale.ROOT);
        Long duplicate = groupMapper.selectCount(new LambdaQueryWrapper<MdPartnerGroup>()
                .eq(MdPartnerGroup::getTenantId, tenantId)
                .eq(MdPartnerGroup::getGroupCode, code));
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(409, "群组编码已存在: " + code);
        }
        if (request.getParentPartnerId() != null) {
            requirePartner(tenantId, request.getParentPartnerId());
        }
        MdPartnerGroup group = new MdPartnerGroup();
        group.setTenantId(tenantId);
        group.setGroupCode(code);
        group.setGroupName(request.getGroupName().trim());
        group.setGroupType(StringUtils.hasText(request.getGroupType()) ? request.getGroupType() : "CORPORATE_GROUP");
        group.setParentPartnerId(request.getParentPartnerId());
        group.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        group.setVersion(0);
        group.setDeleted(0);
        groupMapper.insert(group);
        return toVO(group);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerGroupVO updateGroup(Long id, MasterRequests.PartnerGroupRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerGroup current = requireGroup(tenantId, id);
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "群组已被修改，请刷新后重试");
        }
        if (request.getParentPartnerId() != null) {
            requirePartner(tenantId, request.getParentPartnerId());
            ensureNoCycleOnParentChange(tenantId, id, request.getParentPartnerId(),
                    StringUtils.hasText(request.getGroupType()) ? request.getGroupType() : current.getGroupType());
        }
        String groupType = StringUtils.hasText(request.getGroupType()) ? request.getGroupType() : current.getGroupType();
        try {
            int updated = groupMapper.update(null, new LambdaUpdateWrapper<MdPartnerGroup>()
                    .eq(MdPartnerGroup::getTenantId, tenantId)
                    .eq(MdPartnerGroup::getId, id)
                    .eq(MdPartnerGroup::getVersion, request.getVersion())
                    .set(MdPartnerGroup::getGroupName, request.getGroupName().trim())
                    .set(MdPartnerGroup::getGroupType, groupType)
                    .set(MdPartnerGroup::getParentPartnerId, request.getParentPartnerId())
                    .set(MdPartnerGroup::getStatus, request.getStatus() == null ? current.getStatus() : request.getStatus())
                    .set(MdPartnerGroup::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            if (updated != 1) {
                throw new BusinessException(409, "群组已被修改，请刷新后重试");
            }
            if (!groupType.equals(current.getGroupType())) {
                memberMapper.update(null, new LambdaUpdateWrapper<MdPartnerGroupMember>()
                        .eq(MdPartnerGroupMember::getTenantId, tenantId)
                        .eq(MdPartnerGroupMember::getGroupId, id)
                        .set(MdPartnerGroupMember::getGroupType, groupType)
                        .set(MdPartnerGroupMember::getUpdateTime, LocalDateTime.now())
                        .setSql("version = version + 1"));
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "同类型下伙伴已归属其他信用共享群组，请先调整成员");
        }
        return toVO(requireGroup(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerGroupVO addMember(Long groupId, MasterRequests.PartnerGroupMemberRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerGroup group = requireGroup(tenantId, groupId);
        Long partnerId = request.getPartnerId();
        requirePartner(tenantId, partnerId);
        if (partnerId.equals(group.getParentPartnerId())) {
            throw new BusinessException(409, "上级伙伴不能加入自身群组，防止层级成环");
        }
        ensureNoCycleOnAddMember(tenantId, group, partnerId);
        if ("CREDIT_SHARING".equals(group.getGroupType())) {
            Long other = memberMapper.selectCount(new LambdaQueryWrapper<MdPartnerGroupMember>()
                    .eq(MdPartnerGroupMember::getTenantId, tenantId)
                    .eq(MdPartnerGroupMember::getPartnerId, partnerId)
                    .eq(MdPartnerGroupMember::getGroupType, "CREDIT_SHARING")
                    .ne(MdPartnerGroupMember::getGroupId, groupId));
            if (other != null && other > 0) {
                throw new BusinessException(409, "该伙伴已归属其他信用共享群组");
            }
        }
        MdPartnerGroupMember member = new MdPartnerGroupMember();
        member.setTenantId(tenantId);
        member.setGroupId(groupId);
        member.setPartnerId(partnerId);
        member.setGroupType(group.getGroupType());
        member.setVersion(0);
        member.setDeleted(0);
        try {
            memberMapper.insert(member);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "该伙伴已经是群组成员或已归属其他信用共享群组");
        }
        return toVO(group);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerGroupVO removeMember(Long groupId, Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerGroup group = requireGroup(tenantId, groupId);
        int removed = memberMapper.deleteMemberPhysically(tenantId, groupId, partnerId);
        if (removed == 0) {
            throw new BusinessException(404, "群组成员不存在");
        }
        return toVO(group);
    }

    /** {@inheritDoc} */
    @Override
    public Long resolveCreditGroupRoot(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerGroupMember member = memberMapper.selectOne(new LambdaQueryWrapper<MdPartnerGroupMember>()
                .eq(MdPartnerGroupMember::getTenantId, tenantId)
                .eq(MdPartnerGroupMember::getPartnerId, partnerId)
                .eq(MdPartnerGroupMember::getGroupType, "CREDIT_SHARING")
                .last("LIMIT 1"));
        if (member == null) {
            MdPartnerGroup ownedGroup = groupMapper.selectOne(new LambdaQueryWrapper<MdPartnerGroup>()
                    .eq(MdPartnerGroup::getTenantId, tenantId)
                    .eq(MdPartnerGroup::getParentPartnerId, partnerId)
                    .eq(MdPartnerGroup::getGroupType, "CREDIT_SHARING")
                    .eq(MdPartnerGroup::getStatus, 1)
                    .last("LIMIT 1"));
            return ownedGroup == null ? null : ownedGroup.getId();
        }
        Set<Long> visited = new HashSet<>();
        Long groupId = member.getGroupId();
        while (true) {
            if (!visited.add(groupId)) {
                throw new BusinessException(409, "信用共享群组层级存在环");
            }
            MdPartnerGroup group = groupMapper.selectOne(new LambdaQueryWrapper<MdPartnerGroup>()
                    .eq(MdPartnerGroup::getTenantId, tenantId)
                    .eq(MdPartnerGroup::getId, groupId)
                    .last("LIMIT 1"));
            if (group == null || group.getParentPartnerId() == null) {
                return groupId;
            }
            MdPartnerGroupMember parentMember = memberMapper.selectOne(new LambdaQueryWrapper<MdPartnerGroupMember>()
                    .eq(MdPartnerGroupMember::getTenantId, tenantId)
                    .eq(MdPartnerGroupMember::getPartnerId, group.getParentPartnerId())
                    .eq(MdPartnerGroupMember::getGroupType, "CREDIT_SHARING")
                    .last("LIMIT 1"));
            if (parentMember == null) {
                return groupId;
            }
            groupId = parentMember.getGroupId();
        }
    }

    /** {@inheritDoc} */
    @Override
    public boolean sameCreditGroup(Long partnerIdA, Long partnerIdB) {
        Long rootA = resolveCreditGroupRoot(partnerIdA);
        Long rootB = resolveCreditGroupRoot(partnerIdB);
        return rootA != null && rootA.equals(rootB);
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerGroupVO> listGroupsByPartner(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        List<Long> groupIds = memberMapper.selectList(new LambdaQueryWrapper<MdPartnerGroupMember>()
                        .eq(MdPartnerGroupMember::getTenantId, tenantId)
                        .eq(MdPartnerGroupMember::getPartnerId, partnerId))
                .stream().map(MdPartnerGroupMember::getGroupId).distinct().toList();
        if (groupIds.isEmpty()) {
            return List.of();
        }
        return groupMapper.selectList(new LambdaQueryWrapper<MdPartnerGroup>()
                        .eq(MdPartnerGroup::getTenantId, tenantId)
                        .in(MdPartnerGroup::getId, groupIds)
                        .orderByAsc(MdPartnerGroup::getGroupCode))
                .stream().map(this::toVO).toList();
    }

    @Override
    public List<Long> internalGroupMemberIds(Long tenantId, Long groupId) {
        return com.omni.master.security.MasterSystemScope.runAsSystem(tenantId, () -> {
            MdPartnerGroup group = requireGroup(tenantId, groupId);
            List<Long> ids = new java.util.ArrayList<>();
            if (group.getParentPartnerId() != null) {
                ids.add(group.getParentPartnerId());
            }
            ids.addAll(memberMapper.selectList(new LambdaQueryWrapper<MdPartnerGroupMember>()
                    .eq(MdPartnerGroupMember::getTenantId, tenantId)
                    .eq(MdPartnerGroupMember::getGroupId, groupId))
                    .stream().map(MdPartnerGroupMember::getPartnerId).toList());
            return ids;
        });
    }

    private void ensureNoCycleOnParentChange(Long tenantId, Long groupId, Long newParentPartnerId, String groupType) {
        Long isDirectMember = memberMapper.selectCount(new LambdaQueryWrapper<MdPartnerGroupMember>()
                .eq(MdPartnerGroupMember::getTenantId, tenantId)
                .eq(MdPartnerGroupMember::getGroupId, groupId)
                .eq(MdPartnerGroupMember::getPartnerId, newParentPartnerId));
        if (isDirectMember != null && isDirectMember > 0) {
            throw new BusinessException(409, "群组成员不能同时作为该群组的上级伙伴，防止层级成环");
        }
        checkAncestorCycle(tenantId, groupId, newParentPartnerId, groupType);
    }

    private void ensureNoCycleOnAddMember(Long tenantId, MdPartnerGroup group, Long candidatePartnerId) {
        if (group.getParentPartnerId() == null) {
            return;
        }
        Set<Long> visitedGroups = new HashSet<>();
        visitedGroups.add(group.getId());
        Long cursorPartner = group.getParentPartnerId();
        while (cursorPartner != null) {
            if (cursorPartner.equals(candidatePartnerId)) {
                throw new BusinessException(409, "添加该成员会导致群组层级成环");
            }
            MdPartnerGroupMember parentMembership = memberMapper.selectOne(new LambdaQueryWrapper<MdPartnerGroupMember>()
                    .eq(MdPartnerGroupMember::getTenantId, tenantId)
                    .eq(MdPartnerGroupMember::getPartnerId, cursorPartner)
                    .eq(MdPartnerGroupMember::getGroupType, group.getGroupType())
                    .last("LIMIT 1"));
            if (parentMembership == null) {
                break;
            }
            if (!visitedGroups.add(parentMembership.getGroupId())) {
                throw new BusinessException(409, "群组层级存在环");
            }
            MdPartnerGroup parentGroup = groupMapper.selectOne(new LambdaQueryWrapper<MdPartnerGroup>()
                    .eq(MdPartnerGroup::getTenantId, tenantId)
                    .eq(MdPartnerGroup::getId, parentMembership.getGroupId())
                    .last("LIMIT 1"));
            cursorPartner = parentGroup == null ? null : parentGroup.getParentPartnerId();
        }
    }

    private void checkAncestorCycle(Long tenantId, Long startGroupId, Long parentPartnerId, String groupType) {
        Set<Long> visitedGroups = new HashSet<>();
        visitedGroups.add(startGroupId);
        Long cursorPartner = parentPartnerId;
        while (cursorPartner != null) {
            MdPartnerGroupMember parentMembership = memberMapper.selectOne(new LambdaQueryWrapper<MdPartnerGroupMember>()
                    .eq(MdPartnerGroupMember::getTenantId, tenantId)
                    .eq(MdPartnerGroupMember::getPartnerId, cursorPartner)
                    .eq(MdPartnerGroupMember::getGroupType, groupType)
                    .last("LIMIT 1"));
            if (parentMembership == null) {
                break;
            }
            if (!visitedGroups.add(parentMembership.getGroupId())) {
                throw new BusinessException(409, "设置该上级伙伴会导致群组层级成环");
            }
            MdPartnerGroup parentGroup = groupMapper.selectOne(new LambdaQueryWrapper<MdPartnerGroup>()
                    .eq(MdPartnerGroup::getTenantId, tenantId)
                    .eq(MdPartnerGroup::getId, parentMembership.getGroupId())
                    .last("LIMIT 1"));
            cursorPartner = parentGroup == null ? null : parentGroup.getParentPartnerId();
        }
    }

    private MdPartnerGroup requireGroup(Long tenantId, Long id) {
        MdPartnerGroup group = groupMapper.selectOne(new LambdaQueryWrapper<MdPartnerGroup>()
                .eq(MdPartnerGroup::getTenantId, tenantId)
                .eq(MdPartnerGroup::getId, id)
                .last("LIMIT 1"));
        if (group == null) {
            throw new BusinessException(404, "群组不存在");
        }
        return group;
    }

    private void requirePartner(Long tenantId, Long partnerId) {
        Long count = partnerMapper.selectCount(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId)
                .eq(MdPartner::getId, partnerId));
        if (count == null || count == 0) {
            throw new BusinessException(404, "伙伴不存在");
        }
    }

    private MasterViews.PartnerGroupVO toVO(MdPartnerGroup group) {
        List<MasterViews.PartnerGroupMemberVO> members = memberMapper.selectList(
                        new LambdaQueryWrapper<MdPartnerGroupMember>()
                                .eq(MdPartnerGroupMember::getTenantId, group.getTenantId())
                                .eq(MdPartnerGroupMember::getGroupId, group.getId())
                                .orderByAsc(MdPartnerGroupMember::getId))
                .stream().map(member -> MasterViews.PartnerGroupMemberVO.builder()
                        .groupId(member.getGroupId())
                        .partnerId(member.getPartnerId())
                        .groupType(member.getGroupType())
                        .build()).toList();
        return MasterViews.PartnerGroupVO.builder()
                .id(group.getId())
                .groupCode(group.getGroupCode())
                .groupName(group.getGroupName())
                .groupType(group.getGroupType())
                .parentPartnerId(group.getParentPartnerId())
                .status(group.getStatus())
                .version(group.getVersion())
                .members(members)
                .build();
    }
}

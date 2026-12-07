package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.AccountDtos;
import com.omni.finance.entity.FinAccount;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 会计科目参照数据治理服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class AccountServiceImpl implements AccountService {

    private final FinAccountMapper accountMapper;
    private final FinLedgerMapper ledgerMapper;

    /** {@inheritDoc} */
    @Override
    public List<AccountDtos.AccountView> listAccounts(String keyword, String accountType) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LambdaQueryWrapper<FinAccount> wrapper = new LambdaQueryWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, tenantId)
                .eq(StringUtils.hasText(accountType), FinAccount::getAccountType,
                        StringUtils.hasText(accountType) ? accountType.trim().toUpperCase(Locale.ROOT) : null)
                .and(StringUtils.hasText(keyword), q -> q
                        .like(FinAccount::getAccountCode, keyword.trim())
                        .or().like(FinAccount::getAccountName, keyword.trim()))
                .orderByAsc(FinAccount::getAccountCode);
        return accountMapper.selectList(wrapper).stream().map(this::toView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountDtos.AccountView createAccount(AccountDtos.CreateAccountRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        Long ledgerId = resolveLedgerId(tenantId, request.getLedgerId());
        String code = request.getAccountCode().trim().toUpperCase(Locale.ROOT);
        Long existing = accountMapper.selectCount(new LambdaQueryWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, tenantId)
                .eq(FinAccount::getLedgerId, ledgerId)
                .eq(FinAccount::getAccountCode, code));
        if (existing != null && existing > 0) {
            throw new BusinessException(409, "会计科目编码已存在: " + code);
        }
        FinAccount entity = new FinAccount();
        entity.setTenantId(tenantId);
        entity.setLedgerId(ledgerId);
        entity.setAccountCode(code);
        entity.setAccountName(request.getAccountName().trim());
        entity.setAccountType(request.getAccountType().trim().toUpperCase(Locale.ROOT));
        entity.setStatus(1);
        entity.setVersion(0);
        entity.setDeleted(0);
        entity.setCreateBy(ServiceIdentityContext.require().username());
        entity.setUpdateBy(ServiceIdentityContext.require().username());
        try {
            accountMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(409, "会计科目编码已存在: " + code);
        }
        return toView(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountDtos.AccountView updateStatus(Long id, AccountDtos.UpdateStatusRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinAccount current = requireAccount(tenantId, id);
        if (!current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "会计科目已被修改，请刷新后重试");
        }
        int rows = accountMapper.update(null, new LambdaUpdateWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, tenantId)
                .eq(FinAccount::getId, id)
                .eq(FinAccount::getVersion, request.getVersion())
                .set(FinAccount::getStatus, request.getStatus())
                .set(FinAccount::getUpdateBy, ServiceIdentityContext.require().username())
                .set(FinAccount::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new BusinessException(409, "会计科目已被修改，请刷新后重试");
        }
        return toView(requireAccount(tenantId, id));
    }

    private Long resolveLedgerId(Long tenantId, Long requestedLedgerId) {
        if (requestedLedgerId != null && requestedLedgerId > 0) {
            FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                    .eq(FinLedger::getTenantId, tenantId)
                    .eq(FinLedger::getId, requestedLedgerId));
            if (ledger == null) {
                throw new BusinessException(404, "指定账簿不存在");
            }
            return ledger.getId();
        }
        FinLedger defaultLedger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .orderByAsc(FinLedger::getId)
                .last("LIMIT 1"));
        if (defaultLedger == null) {
            throw new BusinessException(404, "当前租户尚未初始化财务账簿");
        }
        return defaultLedger.getId();
    }

    private FinAccount requireAccount(Long tenantId, Long id) {
        FinAccount entity = accountMapper.selectOne(new LambdaQueryWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, tenantId)
                .eq(FinAccount::getId, id));
        if (entity == null) {
            throw new BusinessException(404, "会计科目不存在");
        }
        return entity;
    }

    private AccountDtos.AccountView toView(FinAccount entity) {
        return AccountDtos.AccountView.builder()
                .id(entity.getId())
                .ledgerId(entity.getLedgerId())
                .accountCode(entity.getAccountCode())
                .accountName(entity.getAccountName())
                .accountType(entity.getAccountType())
                .status(entity.getStatus())
                .version(entity.getVersion())
                .build();
    }
}

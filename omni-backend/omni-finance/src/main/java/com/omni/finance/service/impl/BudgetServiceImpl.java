package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.finance.dto.BudgetDtos;
import com.omni.finance.entity.FinBudget;
import com.omni.finance.entity.FinBudgetCommitment;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.mapper.FinBudgetCommitmentMapper;
import com.omni.finance.mapper.FinBudgetMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.service.BudgetService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 预算服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class BudgetServiceImpl implements BudgetService {

    private static final String DEFAULT_LEDGER = "LEDGER-PILOT-01";

    private final FinLedgerMapper ledgerMapper;
    private final FinBudgetMapper budgetMapper;
    private final FinBudgetCommitmentMapper commitmentMapper;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BudgetDtos.BudgetView save(Long tenantId, BudgetDtos.BudgetCmd command) {
        FinLedger ledger = requireLedger(tenantId, command.getLedgerCode());
        FinBudget budget = budgetMapper.selectOne(new LambdaQueryWrapper<FinBudget>()
                .eq(FinBudget::getTenantId, tenantId)
                .eq(FinBudget::getLedgerId, ledger.getId())
                .eq(FinBudget::getPeriodCode, command.getPeriodCode())
                .eq(FinBudget::getBudgetCode, command.getBudgetCode())
                .last("LIMIT 1"));
        if (budget == null) {
            budget = new FinBudget();
            budget.setTenantId(tenantId);
            budget.setLedgerId(ledger.getId());
            budget.setPeriodCode(command.getPeriodCode());
            budget.setBudgetCode(command.getBudgetCode());
            budget.setOccupiedAmount(BigDecimal.ZERO);
            budget.setActualAmount(BigDecimal.ZERO);
            budget.setVersion(0);
            budget.setDeleted(0);
            budget.setCreateBy("finance");
        }
        if (command.getAmount().compareTo(budget.getOccupiedAmount()) < 0) {
            throw new BusinessException(409, "预算金额不能低于已占用量");
        }
        budget.setBudgetName(command.getBudgetName());
        budget.setAmount(command.getAmount().setScale(2, RoundingMode.HALF_UP));
        budget.setUpdateBy("finance");
        if (budget.getId() == null) {
            budgetMapper.insert(budget);
        } else {
            budgetMapper.updateById(budget);
        }
        return view(ledger.getLedgerCode(), budget);
    }

    /** {@inheritDoc} */
    @Override
    public List<BudgetDtos.BudgetView> list(Long tenantId, String periodCode) {
        FinLedger ledger = requireLedger(tenantId, null);
        return budgetMapper.selectList(new LambdaQueryWrapper<FinBudget>()
                        .eq(FinBudget::getTenantId, tenantId)
                        .eq(FinBudget::getLedgerId, ledger.getId())
                        .eq(FinBudget::getPeriodCode, periodCode)
                        .orderByAsc(FinBudget::getBudgetCode))
                .stream().map(budget -> view(ledger.getLedgerCode(), budget)).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BudgetDtos.CommitmentView commit(Long tenantId, BudgetDtos.CommitCmd command) {
        FinBudgetCommitment existing = commitmentMapper.selectOne(
                new LambdaQueryWrapper<FinBudgetCommitment>()
                        .eq(FinBudgetCommitment::getTenantId, tenantId)
                        .eq(FinBudgetCommitment::getSourceActionId, command.getSourceActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            if (existing.getAmount().compareTo(command.getAmount()) != 0) {
                throw new BusinessException(409, "相同承诺动作绑定了不同金额");
            }
            return commitmentView(existing);
        }
        FinLedger ledger = requireLedger(tenantId, command.getLedgerCode());
        FinBudget budget = budgetMapper.selectOne(new LambdaQueryWrapper<FinBudget>()
                .eq(FinBudget::getTenantId, tenantId)
                .eq(FinBudget::getLedgerId, ledger.getId())
                .eq(FinBudget::getPeriodCode, command.getPeriodCode())
                .eq(FinBudget::getBudgetCode, command.getBudgetCode())
                .last("LIMIT 1"));
        if (budget == null) {
            throw new BusinessException(409, "预算不存在: " + command.getBudgetCode());
        }
        if (budgetMapper.occupy(tenantId, budget.getId(), command.getAmount()) == 0) {
            throw new BusinessException(409, "预算余额不足");
        }
        FinBudgetCommitment commitment = new FinBudgetCommitment();
        commitment.setTenantId(tenantId);
        commitment.setLedgerId(ledger.getId());
        commitment.setBudgetId(budget.getId());
        commitment.setSourceActionId(command.getSourceActionId());
        commitment.setAmount(command.getAmount().setScale(2, RoundingMode.HALF_UP));
        commitment.setStatus("COMMITTED");
        commitment.setVersion(0);
        commitment.setDeleted(0);
        commitment.setCreateBy("procurement");
        commitment.setUpdateBy("procurement");
        commitmentMapper.insert(commitment);
        BudgetDtos.CommitmentView view = commitmentView(commitment);
        view.setBudgetCode(budget.getBudgetCode());
        return view;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BudgetDtos.CommitmentView release(Long tenantId, String sourceActionId) {
        FinBudgetCommitment commitment = commitmentMapper.selectOne(
                new LambdaQueryWrapper<FinBudgetCommitment>()
                        .eq(FinBudgetCommitment::getTenantId, tenantId)
                        .eq(FinBudgetCommitment::getSourceActionId, sourceActionId)
                        .last("LIMIT 1"));
        if (commitment == null) {
            throw new BusinessException(404, "预算承诺不存在");
        }
        if ("RELEASED".equals(commitment.getStatus())) {
            return commitmentView(commitment);
        }
        if (budgetMapper.release(tenantId, commitment.getBudgetId(), commitment.getAmount()) == 0) {
            throw new BusinessException(409, "预算释放失败");
        }
        commitment.setStatus("RELEASED");
        commitmentMapper.updateById(commitment);
        BudgetDtos.CommitmentView view = commitmentView(commitment);
        FinBudget budget = budgetMapper.selectById(commitment.getBudgetId());
        view.setBudgetCode(budget == null ? null : budget.getBudgetCode());
        return view;
    }

    private FinLedger requireLedger(Long tenantId, String ledgerCode) {
        String code = ledgerCode == null || ledgerCode.isBlank() ? DEFAULT_LEDGER : ledgerCode;
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, code)
                .eq(FinLedger::getStatus, 1)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "账簿不存在或已停用: " + code);
        }
        return ledger;
    }

    private BudgetDtos.BudgetView view(String ledgerCode, FinBudget budget) {
        BudgetDtos.BudgetView view = new BudgetDtos.BudgetView();
        view.setId(budget.getId());
        view.setLedgerCode(ledgerCode);
        view.setPeriodCode(budget.getPeriodCode());
        view.setBudgetCode(budget.getBudgetCode());
        view.setBudgetName(budget.getBudgetName());
        view.setAmount(budget.getAmount().toPlainString());
        view.setOccupiedAmount(budget.getOccupiedAmount().toPlainString());
        view.setAvailableAmount(budget.getAmount().subtract(budget.getOccupiedAmount())
                .toPlainString());
        view.setActualAmount(budget.getActualAmount().toPlainString());
        return view;
    }

    private BudgetDtos.CommitmentView commitmentView(FinBudgetCommitment commitment) {
        BudgetDtos.CommitmentView view = new BudgetDtos.CommitmentView();
        view.setId(commitment.getId());
        view.setSourceActionId(commitment.getSourceActionId());
        view.setAmount(commitment.getAmount().toPlainString());
        view.setStatus(commitment.getStatus());
        return view;
    }
}

package com.omni.finance.service;

import com.omni.finance.dto.AccountDtos;

import java.util.List;

/**
 * 会计科目参照数据治理服务接口。
 *
 * @author Omni-Stack Team
 */
public interface AccountService {

    /** 查询当前租户会计科目表。 */
    List<AccountDtos.AccountView> listAccounts(String keyword, String accountType);

    /** 新建会计科目。 */
    AccountDtos.AccountView createAccount(AccountDtos.CreateAccountRequest request);

    /** 更新会计科目启停状态。 */
    AccountDtos.AccountView updateStatus(Long id, AccountDtos.UpdateStatusRequest request);
}

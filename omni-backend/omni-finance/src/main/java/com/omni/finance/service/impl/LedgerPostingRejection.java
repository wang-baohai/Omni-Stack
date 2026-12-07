package com.omni.finance.service.impl;

import com.omni.common.core.result.BusinessException;

import java.io.Serial;

/** 可分类和留存的总账准入失败。 */
final class LedgerPostingRejection extends BusinessException {
    @Serial private static final long serialVersionUID = 1L;

    enum Reason { LEDGER_UNAVAILABLE, PERIOD_LOCKED, POSTING_RULE_UNAVAILABLE, ACCOUNT_UNAVAILABLE }

    private final Reason reason;

    LedgerPostingRejection(Reason reason, int code, String message) {
        super(code, message);
        this.reason = reason;
    }

    Reason reason() {
        return reason;
    }
}

package com.omni.booking.service.impl;

import com.omni.booking.entity.BkgChangeRequest;
import com.omni.booking.mapper.BkgChangeRequestMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 变更回调失败原因独立事务留痕器（REQUIRES_NEW 保证主回调业务回滚后仍保留失败诊断）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class BookingChangeFailureRecorder {

    private static final int MAX_REMARK_LEN = 500;

    private final BkgChangeRequestMapper changeRequestMapper;

    /** 在独立新事务中记录变更执行失败备注，并保持变更单停留在 APPROVING */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordFailure(Long changeId, String reason) {
        BkgChangeRequest row = changeRequestMapper.selectById(changeId);
        if (row == null) {
            return;
        }
        String safeReason = reason != null && reason.length() > MAX_REMARK_LEN
                ? reason.substring(0, MAX_REMARK_LEN) : reason;
        row.setExecuteSuccess(0);
        row.setExecuteRemark(safeReason);
        changeRequestMapper.updateById(row);
    }
}

package com.omni.common.mqlog.posting;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.omni.common.core.result.BusinessException;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

/** 两个来源服务投影表共用的结果合并规则。 */
@Getter
@Setter
public class StockPostingProjection {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String sourceKind;
    private Long sourceId;
    private String sourceActionId;
    private String postingType;
    private String movementType;
    private Long movementId;
    private String financeStatus;
    private Long voucherId;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String failureCode;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String periodCode;
    private LocalDateTime resultTime;

    /**
     * 合并同一来源动作的库存结果或财务回执。调用方在本地事务内锁行。
     *
     * @param actualSourceId 在本域核实的源单行 ID
     * @param event 已核对的事件
     * @return 是否需要写回结果
     */
    public boolean apply(Long actualSourceId, StockPostingEvent event) {
        if (!sourceId.equals(actualSourceId)) {
            throw new BusinessException(409, "过账投影动作已关联其他源单");
        }
        if (event.movementId() != null) {
            if (movementId != null) {
                if (!movementId.equals(event.movementId()) || !Objects.equals(movementType, event.movementType())) {
                    throw new BusinessException(409, "同一来源动作收到了不同库存移动");
                }
                return false;
            }
            movementId = event.movementId();
            movementType = event.movementType();
            return true;
        }
        if ("POSTED".equals(financeStatus)) {
            if ("POSTED".equals(event.financeStatus())
                    && (!Objects.equals(voucherId, event.voucherId()) || !Objects.equals(periodCode, event.periodCode()))) {
                throw new BusinessException(409, "同一来源动作收到了不同过账凭证");
            }
            return false;
        }
        if ("FAILED".equals(event.financeStatus()) && resultTime != null && !event.resultTime().isAfter(resultTime)) {
            return false;
        }
        financeStatus = event.financeStatus();
        voucherId = event.voucherId();
        failureCode = event.failureCode();
        periodCode = event.periodCode();
        resultTime = event.resultTime();
        return true;
    }

    /**
     * 在上游已校验源单权限的响应中返回最小结果。
     *
     * @return 来源可见的库存与财务结果
     */
    public View toView() {
        String status = "RECEIPT_PENDING".equals(postingType) ? "NOT_APPLICABLE" : financeStatus;
        return new View(sourceActionId, postingType, movementType, movementId, status, voucherId, failureCode, periodCode);
    }

    /** 仅返回已允许读取该源单的调用方。 */
    public record View(String sourceActionId, String postingType, String movementType, Long movementId,
                       String financeStatus, Long voucherId, String failureCode, String periodCode) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}

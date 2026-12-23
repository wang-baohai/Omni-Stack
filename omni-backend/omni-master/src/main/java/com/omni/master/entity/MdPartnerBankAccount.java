package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 客商通用收付款银行账户。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_partner_bank_account")
public class MdPartnerBankAccount extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID。 */
    private Long tenantId;

    /** 伙伴 ID。 */
    private Long partnerId;

    /** 账户用途：RECEIPT/PAYMENT/BOTH。 */
    private String accountUsage;

    /** 币种。 */
    private String currencyCode;

    /** 账户名称。 */
    private String accountName;

    /** 银行账号。 */
    private String accountNo;

    /** 开户行名称。 */
    private String bankName;

    /** 开户行支行。 */
    private String bankBranch;

    /** 银行编码。 */
    private String bankCode;

    /** SWIFT 编码。 */
    private String swiftCode;

    /** 是否默认账户。 */
    private Integer primaryFlag;

    /** 状态：1 启用，0 停用。 */
    private Integer status;

    /** 乐观锁版本。 */
    @Version
    private Integer version;

    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}

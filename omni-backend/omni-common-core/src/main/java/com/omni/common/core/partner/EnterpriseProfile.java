package com.omni.common.core.partner;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 企业工商档案（不可变记录）。
 *
 * @param name                企业名称
 * @param creditCode          统一社会信用代码
 * @param legalRepresentative 法定代表人
 * @param enterpriseStatus    工商存续状态，如 ACTIVE/REVOKED
 * @param registeredAddress   注册地址
 * @param domicileType        境内外标识：DOMESTIC/OVERSEAS
 * @param verifiedAt          核验时间
 * @author Omni-Stack Team
 */
public record EnterpriseProfile(String name, String creditCode, String legalRepresentative,
                                String enterpriseStatus, String registeredAddress,
                                String domicileType, LocalDateTime verifiedAt) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}

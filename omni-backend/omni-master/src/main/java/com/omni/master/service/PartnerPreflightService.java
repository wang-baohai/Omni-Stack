package com.omni.master.service;

import com.omni.common.core.partner.EnterpriseProfile;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;

import java.util.List;

/**
 * 客商建档预判重与工商核验服务。
 *
 * @author Omni-Stack Team
 */
public interface PartnerPreflightService {

    /** 工商信息联想建议。 */
    List<EnterpriseProfile> suggest(String keyword);

    /** 按信用代码核验工商信息。 */
    EnterpriseProfile verify(String creditCode);

    /** 建档前跨库预判重（信用代码强阻断、同名/简称警告）。 */
    MasterViews.PartnerPreflightResultVO preflightDuplicate(MasterRequests.PartnerPreflightRequest request);
}

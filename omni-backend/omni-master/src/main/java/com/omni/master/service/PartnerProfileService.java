package com.omni.master.service;

import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;

import java.util.List;

/**
 * 客商公共子资源服务：地址簿、税务开票档案、银行账户、资质证照与外部系统编码。
 *
 * @author Omni-Stack Team
 */
public interface PartnerProfileService {

    /** 查询地址簿。 */
    List<MasterViews.PartnerAddressVO> listAddresses(Long partnerId);

    /** 新增地址。 */
    MasterViews.PartnerAddressVO createAddress(Long partnerId, MasterRequests.PartnerAddressRequest request);

    /** 更新地址。 */
    MasterViews.PartnerAddressVO updateAddress(Long partnerId, Long id, MasterRequests.PartnerAddressRequest request);

    /** 查询税务开票档案。 */
    List<MasterViews.PartnerTaxProfileVO> listTaxProfiles(Long partnerId);

    /** 新增税务开票档案。 */
    MasterViews.PartnerTaxProfileVO createTaxProfile(Long partnerId, MasterRequests.PartnerTaxProfileRequest request);

    /** 更新税务开票档案。 */
    MasterViews.PartnerTaxProfileVO updateTaxProfile(Long partnerId, Long id, MasterRequests.PartnerTaxProfileRequest request);

    /** 查询银行账户。 */
    List<MasterViews.PartnerBankAccountVO> listBankAccounts(Long partnerId);

    /** 新增银行账户。 */
    MasterViews.PartnerBankAccountVO createBankAccount(Long partnerId, MasterRequests.PartnerBankAccountRequest request);

    /** 更新银行账户。 */
    MasterViews.PartnerBankAccountVO updateBankAccount(Long partnerId, Long id, MasterRequests.PartnerBankAccountRequest request);

    /** 查询资质证照。 */
    List<MasterViews.PartnerQualificationVO> listQualifications(Long partnerId);

    /** 新增资质证照。 */
    MasterViews.PartnerQualificationVO createQualification(Long partnerId, MasterRequests.PartnerQualificationRequest request);

    /** 更新资质证照。 */
    MasterViews.PartnerQualificationVO updateQualification(Long partnerId, Long id, MasterRequests.PartnerQualificationRequest request);

    /** 查询外部系统编码。 */
    List<MasterViews.PartnerExtCodeVO> listExtCodes(Long partnerId);

    /** 新增外部系统编码。 */
    MasterViews.PartnerExtCodeVO createExtCode(Long partnerId, MasterRequests.PartnerExtCodeRequest request);

    /** 更新外部系统编码。 */
    MasterViews.PartnerExtCodeVO updateExtCode(Long partnerId, Long id, MasterRequests.PartnerExtCodeRequest request);

    /**
     * 查询默认开票税务档案。
     *
     * @param partnerId 伙伴 ID
     * @return 默认税务档案；不存在返回 {@code null}
     */
    MasterViews.PartnerTaxProfileVO defaultTaxProfile(Long partnerId);

    /**
     * 查询默认收付款银行账户。
     *
     * @param partnerId 伙伴 ID
     * @return 默认银行账户；不存在返回 {@code null}
     */
    MasterViews.PartnerBankAccountVO defaultBankAccount(Long partnerId);

    /** 将指定地址设为该用途默认地址。 */
    MasterViews.PartnerAddressVO setDefaultAddress(Long partnerId, Long id);

    /** 将指定税务档案设为默认。 */
    MasterViews.PartnerTaxProfileVO setDefaultTaxProfile(Long partnerId, Long id);

    /** 将指定银行账户设为该用途默认账户。 */
    MasterViews.PartnerBankAccountVO setDefaultBankAccount(Long partnerId, Long id);
}

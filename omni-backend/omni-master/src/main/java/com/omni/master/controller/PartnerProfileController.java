package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartnerAddress;
import com.omni.master.entity.MdPartnerBankAccount;
import com.omni.master.entity.MdPartnerExtCode;
import com.omni.master.entity.MdPartnerQualification;
import com.omni.master.entity.MdPartnerTaxProfile;
import com.omni.master.service.PartnerProfileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客商公共子资源（地址/税务/银行/资质/外部编码）控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/partners/{partnerId}")
@RequiredArgsConstructor
public class PartnerProfileController {

    private final PartnerProfileService partnerProfileService;

    /** 查询地址列表。 */
    @GetMapping("/addresses")
    @PreAuthorize("hasAuthority('master:partner:profile:list')")
    public R<List<MasterViews.PartnerAddressVO>> listAddresses(@PathVariable @Positive Long partnerId) {
        return R.ok(partnerProfileService.listAddresses(partnerId));
    }

    /** 新增地址。 */
    @PostMapping("/addresses")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商地址", operType = OperType.CREATE,
            entityClass = MdPartnerAddress.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerAddressVO> createAddress(@PathVariable @Positive Long partnerId,
                                                          @Valid @RequestBody MasterRequests.PartnerAddressRequest request) {
        return R.ok(partnerProfileService.createAddress(partnerId, request));
    }

    /** 更新地址。 */
    @PutMapping("/addresses/{id}")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商地址", operType = OperType.UPDATE,
            entityClass = MdPartnerAddress.class, idExpr = "#id")
    public R<MasterViews.PartnerAddressVO> updateAddress(@PathVariable @Positive Long partnerId,
                                                          @PathVariable @Positive Long id,
                                                          @Valid @RequestBody MasterRequests.PartnerAddressRequest request) {
        return R.ok(partnerProfileService.updateAddress(partnerId, id, request));
    }

    /** 设为默认地址。 */
    @PostMapping("/addresses/{id}/default")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商地址", operType = OperType.UPDATE,
            entityClass = MdPartnerAddress.class, idExpr = "#id")
    public R<MasterViews.PartnerAddressVO> setDefaultAddress(@PathVariable @Positive Long partnerId,
                                                              @PathVariable @Positive Long id) {
        return R.ok(partnerProfileService.setDefaultAddress(partnerId, id));
    }

    /** 查询税务开票档案列表。 */
    @GetMapping("/tax-profiles")
    @PreAuthorize("hasAuthority('master:partner:profile:list')")
    public R<List<MasterViews.PartnerTaxProfileVO>> listTaxProfiles(@PathVariable @Positive Long partnerId) {
        return R.ok(partnerProfileService.listTaxProfiles(partnerId));
    }

    /** 新增税务开票档案。 */
    @PostMapping("/tax-profiles")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商税务档案", operType = OperType.CREATE,
            entityClass = MdPartnerTaxProfile.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerTaxProfileVO> createTaxProfile(@PathVariable @Positive Long partnerId,
                                                                @Valid @RequestBody MasterRequests.PartnerTaxProfileRequest request) {
        return R.ok(partnerProfileService.createTaxProfile(partnerId, request));
    }

    /** 更新税务开票档案。 */
    @PutMapping("/tax-profiles/{id}")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商税务档案", operType = OperType.UPDATE,
            entityClass = MdPartnerTaxProfile.class, idExpr = "#id")
    public R<MasterViews.PartnerTaxProfileVO> updateTaxProfile(@PathVariable @Positive Long partnerId,
                                                                @PathVariable @Positive Long id,
                                                                @Valid @RequestBody MasterRequests.PartnerTaxProfileRequest request) {
        return R.ok(partnerProfileService.updateTaxProfile(partnerId, id, request));
    }

    /** 设为默认税务档案。 */
    @PostMapping("/tax-profiles/{id}/default")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商税务档案", operType = OperType.UPDATE,
            entityClass = MdPartnerTaxProfile.class, idExpr = "#id")
    public R<MasterViews.PartnerTaxProfileVO> setDefaultTaxProfile(@PathVariable @Positive Long partnerId,
                                                                    @PathVariable @Positive Long id) {
        return R.ok(partnerProfileService.setDefaultTaxProfile(partnerId, id));
    }

    /** 查询银行账户列表。 */
    @GetMapping("/bank-accounts")
    @PreAuthorize("hasAuthority('master:partner:profile:list')")
    public R<List<MasterViews.PartnerBankAccountVO>> listBankAccounts(@PathVariable @Positive Long partnerId) {
        return R.ok(partnerProfileService.listBankAccounts(partnerId));
    }

    /** 新增银行账户。 */
    @PostMapping("/bank-accounts")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商银行账户", operType = OperType.CREATE,
            entityClass = MdPartnerBankAccount.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerBankAccountVO> createBankAccount(@PathVariable @Positive Long partnerId,
                                                                  @Valid @RequestBody MasterRequests.PartnerBankAccountRequest request) {
        return R.ok(partnerProfileService.createBankAccount(partnerId, request));
    }

    /** 更新银行账户。 */
    @PutMapping("/bank-accounts/{id}")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商银行账户", operType = OperType.UPDATE,
            entityClass = MdPartnerBankAccount.class, idExpr = "#id")
    public R<MasterViews.PartnerBankAccountVO> updateBankAccount(@PathVariable @Positive Long partnerId,
                                                                  @PathVariable @Positive Long id,
                                                                  @Valid @RequestBody MasterRequests.PartnerBankAccountRequest request) {
        return R.ok(partnerProfileService.updateBankAccount(partnerId, id, request));
    }

    /** 设为默认银行账户。 */
    @PostMapping("/bank-accounts/{id}/default")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商银行账户", operType = OperType.UPDATE,
            entityClass = MdPartnerBankAccount.class, idExpr = "#id")
    public R<MasterViews.PartnerBankAccountVO> setDefaultBankAccount(@PathVariable @Positive Long partnerId,
                                                                      @PathVariable @Positive Long id) {
        return R.ok(partnerProfileService.setDefaultBankAccount(partnerId, id));
    }

    /** 查询资质证照列表。 */
    @GetMapping("/qualifications")
    @PreAuthorize("hasAuthority('master:partner:profile:list')")
    public R<List<MasterViews.PartnerQualificationVO>> listQualifications(@PathVariable @Positive Long partnerId) {
        return R.ok(partnerProfileService.listQualifications(partnerId));
    }

    /** 新增资质证照。 */
    @PostMapping("/qualifications")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商资质证照", operType = OperType.CREATE,
            entityClass = MdPartnerQualification.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerQualificationVO> createQualification(@PathVariable @Positive Long partnerId,
                                                                     @Valid @RequestBody MasterRequests.PartnerQualificationRequest request) {
        return R.ok(partnerProfileService.createQualification(partnerId, request));
    }

    /** 更新资质证照。 */
    @PutMapping("/qualifications/{id}")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商资质证照", operType = OperType.UPDATE,
            entityClass = MdPartnerQualification.class, idExpr = "#id")
    public R<MasterViews.PartnerQualificationVO> updateQualification(@PathVariable @Positive Long partnerId,
                                                                     @PathVariable @Positive Long id,
                                                                     @Valid @RequestBody MasterRequests.PartnerQualificationRequest request) {
        return R.ok(partnerProfileService.updateQualification(partnerId, id, request));
    }

    /** 查询外部系统编码列表。 */
    @GetMapping("/ext-codes")
    @PreAuthorize("hasAuthority('master:partner:profile:list')")
    public R<List<MasterViews.PartnerExtCodeVO>> listExtCodes(@PathVariable @Positive Long partnerId) {
        return R.ok(partnerProfileService.listExtCodes(partnerId));
    }

    /** 新增外部系统编码。 */
    @PostMapping("/ext-codes")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商外部编码", operType = OperType.CREATE,
            entityClass = MdPartnerExtCode.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerExtCodeVO> createExtCode(@PathVariable @Positive Long partnerId,
                                                          @Valid @RequestBody MasterRequests.PartnerExtCodeRequest request) {
        return R.ok(partnerProfileService.createExtCode(partnerId, request));
    }

    /** 更新外部系统编码。 */
    @PutMapping("/ext-codes/{id}")
    @PreAuthorize("hasAuthority('master:partner:profile:manage')")
    @OperLog(module = "主数据-客商外部编码", operType = OperType.UPDATE,
            entityClass = MdPartnerExtCode.class, idExpr = "#id")
    public R<MasterViews.PartnerExtCodeVO> updateExtCode(@PathVariable @Positive Long partnerId,
                                                          @PathVariable @Positive Long id,
                                                          @Valid @RequestBody MasterRequests.PartnerExtCodeRequest request) {
        return R.ok(partnerProfileService.updateExtCode(partnerId, id, request));
    }
}

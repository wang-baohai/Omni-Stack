package com.omni.pricing.service;

import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcProduct;

import java.util.List;

/**
 * 货运在线产品服务接口。
 *
 * @author Omni-Stack Team
 */
public interface PrcProductService {

    /** 查询产品列表 */
    List<PrcProduct> listProducts(String keyword, String status);

    /** 新增或更新产品 */
    PrcProduct saveProduct(Long id, PricingDtos.ProductSaveRequest request);

    /** 删除产品 */
    void deleteProduct(Long id);

    /** 校验产品在线状态、特货/品名准入及航段允许航班 */
    PricingDtos.ProductValidateResult validateProduct(PricingDtos.ProductValidateRequest request);
}

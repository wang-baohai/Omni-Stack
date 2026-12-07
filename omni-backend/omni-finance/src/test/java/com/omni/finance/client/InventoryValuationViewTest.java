package com.omni.finance.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 验证关账只接受已确认截止日和范围的库存接口响应。 */
class InventoryValuationViewTest {

    @Test
    void legacyIncompleteAndDifferentDateResponsesCannotClearTheInventoryGate() throws Exception {
        String current = """
                {
                  "warehouseCode": "WH-PILOT-01",
                  "legalEntityCode": "LE-PILOT-01",
                  "asOfDate": "2026-11-30",
                  "effectiveAsOfDate": "2026-11-30",
                  "valuationComplete": true,
                  "totalValue": "200.00",
                  "incompleteSkuCodes": []
                }
                """;
        ObjectMapper mapper = new ObjectMapper();
        var complete = mapper.readValue(current, InventoryInternalClient.ValuationView.class);
        assertTrue(complete.matches("WH-PILOT-01", "LE-PILOT-01", "2026-11-30"));
        assertFalse(complete.matches("WH-PILOT-02", "LE-PILOT-01", "2026-11-30"));
        assertFalse(complete.matches("WH-PILOT-01", "LE-PILOT-02", "2026-11-30"));
        complete.setEffectiveAsOfDate("2026-11-29");
        assertFalse(complete.matches("WH-PILOT-01", "LE-PILOT-01", "2026-11-30"));
        complete.setEffectiveAsOfDate("2026-11-30");
        complete.setValuationComplete(false);
        assertFalse(complete.matches("WH-PILOT-01", "LE-PILOT-01", "2026-11-30"));
        var legacy = mapper.readValue("""
                {"warehouseCode":"WH-PILOT-01","asOfDate":"2026-11-30","totalValue":"200.00","basis":"BALANCE"}
                """, InventoryInternalClient.ValuationView.class);
        assertFalse(legacy.matches("WH-PILOT-01", "LE-PILOT-01", "2026-11-30"));
    }
}

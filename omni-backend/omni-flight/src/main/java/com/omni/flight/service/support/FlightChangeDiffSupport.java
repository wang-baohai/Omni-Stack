package com.omni.flight.service.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.flight.entity.FltDynamicLeg;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 航班动态字段级变更对比与结构化变更码识别工具。
 *
 * @author Omni-Stack Team
 */
public final class FlightChangeDiffSupport {

    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();

    private FlightChangeDiffSupport() {
    }

    /** 字段对比结果 */
    public record DiffResult(List<String> changeCodes, String diffJson, String oldActype) {
        public boolean hasChanges() {
            return !changeCodes.isEmpty();
        }
    }

    /**
     * 对比修改前后的航班动态航段，提取变更码列表与结构化 JSON diff。
     *
     * @param before 变更前航段（新建场景传 null）
     * @param after  变更后航段
     * @return 差异结果
     */
    public static DiffResult compare(FltDynamicLeg before, FltDynamicLeg after) {
        if (before == null) {
            Map<String, Object> created = new LinkedHashMap<>();
            created.put("actype", after.getActype());
            created.put("aircraftNo", after.getAircraftNo());
            created.put("flightStatus", after.getFlightStatus());
            created.put("planDepTimeLc", String.valueOf(after.getPlanDepTimeLc()));
            created.put("planArrTimeLc", String.valueOf(after.getPlanArrTimeLc()));
            return new DiffResult(List.of("CREATE"), toJson(created), null);
        }

        List<String> codes = new ArrayList<>();
        Map<String, Map<String, Object>> diffs = new LinkedHashMap<>();

        if (!Objects.equals(before.getActype(), after.getActype())) {
            codes.add("ACTYPE_CHANGE");
            diffs.put("actype", pair(before.getActype(), after.getActype()));
        }
        if (!Objects.equals(before.getAircraftNo(), after.getAircraftNo())) {
            if (!codes.contains("AIRCRAFT_CHANGE")) {
                codes.add("AIRCRAFT_CHANGE");
            }
            diffs.put("aircraftNo", pair(before.getAircraftNo(), after.getAircraftNo()));
        }
        boolean timeChanged = !Objects.equals(before.getPlanDepTimeLc(), after.getPlanDepTimeLc())
                || !Objects.equals(before.getPlanArrTimeLc(), after.getPlanArrTimeLc())
                || !Objects.equals(before.getEstDepTimeLc(), after.getEstDepTimeLc())
                || !Objects.equals(before.getEstArrTimeLc(), after.getEstArrTimeLc())
                || !Objects.equals(before.getRealDepTimeLc(), after.getRealDepTimeLc())
                || !Objects.equals(before.getRealArrTimeLc(), after.getRealArrTimeLc());
        if (timeChanged) {
            codes.add("TIME_CHANGE");
            if (!Objects.equals(before.getPlanDepTimeLc(), after.getPlanDepTimeLc())) {
                diffs.put("planDepTimeLc", pair(before.getPlanDepTimeLc(), after.getPlanDepTimeLc()));
            }
            if (!Objects.equals(before.getPlanArrTimeLc(), after.getPlanArrTimeLc())) {
                diffs.put("planArrTimeLc", pair(before.getPlanArrTimeLc(), after.getPlanArrTimeLc()));
            }
            if (!Objects.equals(before.getEstDepTimeLc(), after.getEstDepTimeLc())) {
                diffs.put("estDepTimeLc", pair(before.getEstDepTimeLc(), after.getEstDepTimeLc()));
            }
            if (!Objects.equals(before.getRealDepTimeLc(), after.getRealDepTimeLc())) {
                diffs.put("realDepTimeLc", pair(before.getRealDepTimeLc(), after.getRealDepTimeLc()));
            }
        }
        if (!Objects.equals(before.getFlightStatus(), after.getFlightStatus())) {
            if ("CANCEL".equals(after.getFlightStatus())) {
                codes.add("CANCEL");
            } else if ("CANCEL".equals(before.getFlightStatus()) && "NORMAL".equals(after.getFlightStatus())) {
                codes.add("RECOVER");
            } else {
                codes.add("STATUS_CHANGE");
            }
            diffs.put("flightStatus", pair(before.getFlightStatus(), after.getFlightStatus()));
        }
        if (!Objects.equals(before.getRemark(), after.getRemark())) {
            diffs.put("remark", pair(before.getRemark(), after.getRemark()));
        }

        if (codes.isEmpty() && !diffs.isEmpty()) {
            codes.add("UPDATE");
        }
        return new DiffResult(codes, toJson(diffs), before.getActype());
    }

    private static Map<String, Object> pair(Object oldVal, Object newVal) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("before", oldVal != null ? String.valueOf(oldVal) : null);
        map.put("after", newVal != null ? String.valueOf(newVal) : null);
        return map;
    }

    private static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return "{}";
        }
    }
}

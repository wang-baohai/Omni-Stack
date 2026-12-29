package com.omni.booking.validation;

/**
 * 受业务开关控制的校验处理器标记接口。
 * <p>
 * {@link BookingValidator} 执行每个处理器前自动检测是否实现了本接口，
 * 并依据 {@code BookingConfigFlagService.isEnabled(getEnableKey())} 决定是否跳过。
 * </p>
 *
 * @author Omni-Stack Team
 */
public interface ConfigFlagControlledValidation {

    /** 返回关联的业务开关键（bkg_config_flag.flag_key） */
    String getEnableKey();

    /**
     * 当开关开启（true）时是否跳过本校验处理器。
     * <ul>
     *   <li>{@code true}：开关开启表示跳过校验（如 {@code SPC_AGENT_TICKET_SKIP_VALIDATION}）；</li>
     *   <li>{@code false}：开关开启才执行，关闭则跳过。</li>
     * </ul>
     */
    default boolean skipWhenEnabled() {
        return true;
    }
}

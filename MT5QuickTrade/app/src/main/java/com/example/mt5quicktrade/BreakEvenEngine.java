package com.example.mt5quicktrade;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Conservative break-even target calculator. It never sends a trade request. */
public final class BreakEvenEngine {
    public enum Side { BUY, SELL }
    public enum Decision { MOVE_TO_ENTRY, KEEP_BETTER_STOP, INVALID_INPUT }
    public static final class Result {
        public final Decision decision;
        public final BigDecimal targetStop;
        public final String reason;
        Result(Decision d, BigDecimal p, String r) { decision=d; targetStop=p; reason=r; }
    }
    private BreakEvenEngine() {}

    public static Result calculate(String sideText, String entryText, String stopText, int digits) {
        try {
            Side side = Side.valueOf(sideText.trim().toUpperCase());
            BigDecimal entry = new BigDecimal(entryText.trim());
            BigDecimal stop = (stopText == null || stopText.trim().isEmpty() || stopText.trim().equals("0"))
                    ? BigDecimal.ZERO : new BigDecimal(stopText.trim());
            if (entry.signum() <= 0 || digits < 0 || digits > 8)
                return invalid("开仓价或报价精度无效");
            BigDecimal target = entry.setScale(digits, RoundingMode.HALF_UP);
            if (stop.signum() > 0) {
                if (side == Side.BUY && stop.compareTo(target) >= 0)
                    return new Result(Decision.KEEP_BETTER_STOP, stop, "多单现有止损已在开仓价或更有利位置，不下调");
                if (side == Side.SELL && stop.compareTo(target) <= 0)
                    return new Result(Decision.KEEP_BETTER_STOP, stop, "空单现有止损已在开仓价或更有利位置，不上调");
            }
            return new Result(Decision.MOVE_TO_ENTRY, target,
                    "建议止损价为开仓价；尚未发送至 MT5，且不保证覆盖点差、佣金及隔夜费");
        } catch (Exception e) {
            return invalid("方向必须为 BUY/SELL，开仓价和现有止损必须为有效数字");
        }
    }
    private static Result invalid(String reason) {
        return new Result(Decision.INVALID_INPUT, null, reason);
    }
}

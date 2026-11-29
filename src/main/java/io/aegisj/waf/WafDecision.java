package io.aegisj.waf;

public record WafDecision(
        boolean blocked,
        String ruleId,
        String reason
) {
    private static final WafDecision ALLOWED = new WafDecision(false, "", "");

    public static WafDecision allow() {
        return ALLOWED;
    }

    public static WafDecision block(String ruleId, String reason) {
        return new WafDecision(true, ruleId, reason);
    }
}
package com.xzmobile.platform.multiauth.account;

import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * Utility for masking sensitive authentication principals (phone, email, openId)
 * before returning binding details to UI clients. Masking is idempotent.
 */
public final class PrincipalMasker {

    private static final String MASK_FOUR = "****";
    private static final String MASK_THREE = "***";

    private PrincipalMasker() {
    }

    public static String mask(String channel, String principal) {
        if (!StringUtils.hasText(principal)) {
            return "";
        }
        String value = principal.trim();
        String normalizedChannel = channel == null ? "" : channel.trim().toLowerCase(Locale.ROOT);
        if ("password".equals(normalizedChannel)) {
            return value;
        }
        if (value.contains(MASK_THREE)) {
            return value;
        }

        int atIdx = value.indexOf('@');
        if (atIdx > 0 && ("email".equals(normalizedChannel) || atIdx < value.length() - 1)) {
            return value.substring(0, 1) + MASK_THREE + value.substring(atIdx);
        }

        if (value.length() == 11 && isAllDigits(value)) {
            return value.substring(0, 3) + MASK_FOUR + value.substring(7);
        }
        if ("sms".equals(normalizedChannel) && value.length() > 7) {
            return value.substring(0, 3) + MASK_FOUR + value.substring(value.length() - 4);
        }

        if (value.length() > 7) {
            return value.substring(0, 3) + MASK_FOUR + value.substring(value.length() - 3);
        }
        return value.substring(0, 1) + MASK_FOUR;
    }

    private static boolean isAllDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}

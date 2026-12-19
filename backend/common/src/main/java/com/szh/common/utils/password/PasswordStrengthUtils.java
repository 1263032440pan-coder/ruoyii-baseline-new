package com.szh.common.utils.password;

import com.szh.common.constant.UserConstants;
import com.szh.common.utils.MessageUtils;
import com.szh.common.utils.StringUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 登录口令 / 重置密码等场景的明文密码强度校验。
 * <p>
 * 规则集中在本类常量区，可按安全策略调整：最小长度、字符种类、弱口令表、键盘连续、字母或数字顺序串等。
 * </p>
 *
 * @author admin
 */
public final class PasswordStrengthUtils {

    private PasswordStrengthUtils() {
    }

    // -------------------------------------------------------------------------
    // 规则参数（后续修改主要集中在这一段）
    // -------------------------------------------------------------------------

    /** 键盘/顺序串判定时的最短连续长度（含） */
    public static final int MIN_SEQUENCE_LENGTH = 4;

    /** 连续相同字符的最少个数（含），如 aaaa */
    public static final int MIN_REPEAT_LENGTH = 4;

    /**
     * 标准美式 QWERTY 键盘布局行（小写），用于检测横向「滑键」序列。
     * 包含数字行、符号行及字母主行，覆盖正序与逆序检测。
     */
    private static final String[] KEYBOARD_ROWS = {
            // 数字与符号行
            "1234567890",
            "`1234567890-=",
            // 字母主行 (QWERTY)
            "qwertyuiop[]\\",
            "asdfghjkl;'",
            "zxcvbnm,./",
            // 纯字母行（避免符号干扰纯字母序列检测）
            "qwertyuiop",
            "asdfghjkl",
            "zxcvbnm"
    };

    /**
     * 常见弱口令黑名单（一律按小写比较整串密码）。
     * 涵盖常见默认密码、简单序列、键盘模式及常见单词组合。
     * 可根据业务安全要求持续扩展。
     */
    private static final Set<String> WEAK_PASSWORDS_FULL_MATCH = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            // 基础弱口令
            "password", "passwd", "passw0rd", "p@ssw0rd", "p@ssword",
            "123456", "12345678", "123456789", "1234567890",
            "000000", "111111", "222222", "333333", "444444", "555555",
            "666666", "777777", "888888", "999999",

            // 常见账号/角色相关
            "admin", "admin123", "administrator", "root", "root123",
            "user", "user123", "guest", "guest123", "test", "test123",
            "system", "system123", "manager", "manager123",

            // 键盘模式与序列
            "qwerty", "qwerty123", "qwert", "asdf", "asdf123",
            "zxcvbn", "zxcvbnm", "1qaz2wsx", "1q2w3e4r", "1q2w3e",
            "zaq1xsw2", "abc123", "abcdef", "abcdefg",

            // 常见英文单词/短语
            "letmein", "welcome", "welcome1", "monkey", "dragon",
            "master", "login", "princess", "football", "shadow",
            "sunshine", "trustno1", "iloveyou", "batman",

            // 其他常见组合
            "changeme", "hello", "hello123", "charlie", "donald",
            "access", "flower", "hottie", "loveme", "summer",
            "winter", "spring", "autumn"
    )));

    // -------------------------------------------------------------------------
    // 对外 API
    // -------------------------------------------------------------------------

    /**
     * 是否通过校验。
     *
     * @param password 明文密码
     * @param loginName  登录名；可空，非空时会禁止与密码相同（忽略大小写）
     */
    public static boolean isAcceptable(String password, String loginName) {
        return StringUtils.isEmpty(validatePassword(password, loginName));
    }

    /**
     * 密码策略完整说明，供错误提示与表单校验文案复用。
     */
    public static String getPolicyDescription() {
        return MessageUtils.message("user.password.policy",
                UserConstants.PASSWORD_MIN_LENGTH, UserConstants.PASSWORD_MAX_LENGTH);
    }

    /**
     * 将具体拒绝原因与完整密码策略拼接为统一提示。
     */
    public static String formatRejectReason(String reason) {
        return reason + "。密码须满足：" + getPolicyDescription();
    }

    /**
     * @return 不通过时返回中文原因（含完整策略说明）；通过返回 {@code null}
     */
    public static String validatePassword(String password, String loginName) {
        if (StringUtils.isEmpty(password)) {
            return formatRejectReason("密码不能为空");
        }
        if (password.length() < UserConstants.PASSWORD_MIN_LENGTH
                || password.length() > UserConstants.PASSWORD_MAX_LENGTH) {
            return formatRejectReason(String.format("密码长度必须在%d到%d个字符之间",
                    UserConstants.PASSWORD_MIN_LENGTH, UserConstants.PASSWORD_MAX_LENGTH));
        }
        if (StringUtils.isNotEmpty(loginName) && loginName.equalsIgnoreCase(password)) {
            return formatRejectReason("密码不能与用户名相同");
        }
        if (!containsLetter(password)) {
            return formatRejectReason("密码须包含至少一个字母");
        }
        if (!containsDigit(password)) {
            return formatRejectReason("密码须包含至少一个数字");
        }
        if (!containsSymbol(password)) {
            return formatRejectReason("密码须包含至少一个符号（字母、数字以外的可见字符，如下划线、标点等）");
        }
        String lowerFull = password.toLowerCase(Locale.ROOT);
        if (WEAK_PASSWORDS_FULL_MATCH.contains(lowerFull)) {
            return formatRejectReason("密码过于简单或为常见弱口令，请更换");
        }
        if (containsKeyboardRun(lowerFull, MIN_SEQUENCE_LENGTH)) {
            return formatRejectReason("密码不能包含连续键盘按键序列（如连续字母行、数字行等）");
        }
        if (containsAsciiMonotonicRun(password, MIN_SEQUENCE_LENGTH)) {
            return formatRejectReason("密码不能包含过长连续升序或降序的字母、数字片段");
        }
        if (containsRepeatedCharRun(password, MIN_REPEAT_LENGTH)) {
            return formatRejectReason("密码不能包含过长连续相同字符");
        }
        return null;
    }

    /**
     * 与 {@link #validatePassword(String, String)} 相同，但不比对用户名。
     */
    public static String validatePassword(String password) {
        return validatePassword(password, null);
    }

    // -------------------------------------------------------------------------
    // 字符类
    // -------------------------------------------------------------------------

    private static boolean containsLetter(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isLetter(s.codePointAt(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsDigit(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isDigit(s.codePointAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** 非字母且非数字且非空白，视为「符号」（含下划线、标点、特殊符号） */
    private static boolean containsSymbol(String s) {
        for (int i = 0; i < s.length(); i++) {
            int cp = s.codePointAt(i);
            if (!Character.isLetterOrDigit(cp) && !Character.isWhitespace(cp)) {
                return true;
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // 键盘连续
    // -------------------------------------------------------------------------

    private static boolean containsKeyboardRun(String lowerPassword, int minLen) {
        for (String row : KEYBOARD_ROWS) {
            String r = row.toLowerCase(Locale.ROOT);
            if (r.length() < minLen) {
                continue;
            }
            for (int n = minLen; n <= r.length(); n++) {
                for (int i = 0; i + n <= r.length(); i++) {
                    String forward = r.substring(i, i + n);
                    if (lowerPassword.contains(forward)) {
                        return true;
                    }
                    String backward = new StringBuilder(forward).reverse().toString();
                    if (lowerPassword.contains(backward)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // 字母 / 数字 连续升降序（仅限纯字母片段或纯数字片段）
    // -------------------------------------------------------------------------

    /**
     * 检测仅由 ASCII 字母（按小写比较步长）或仅由数字组成的、步长为 1 的升序/降序片段。
     */
    private static boolean containsAsciiMonotonicRun(String password, int minLen) {
        for (int i = 0; i < password.length(); i++) {
            int run = 1;
            for (int j = i + 1; j < password.length(); j++) {
                char prev = password.charAt(j - 1);
                char cur = password.charAt(j);
                if (!isMonotonicStep(prev, cur)) {
                    break;
                }
                run++;
                if (run >= minLen) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isMonotonicStep(char prev, char cur) {
        if (Character.isDigit(prev) && Character.isDigit(cur)) {
            return cur == prev + 1 || cur == prev - 1;
        }
        if (Character.isLetter(prev) && Character.isLetter(cur)) {
            int pl = Character.toLowerCase(prev);
            int cl = Character.toLowerCase(cur);
            if (pl < 'a' || pl > 'z' || cl < 'a' || cl > 'z') {
                return false;
            }
            return cl == pl + 1 || cl == pl - 1;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // 连续重复字符
    // -------------------------------------------------------------------------

    private static boolean containsRepeatedCharRun(String password, int minLen) {
        if (password.length() < minLen) {
            return false;
        }
        int run = 1;
        for (int i = 1; i < password.length(); i++) {
            if (password.charAt(i) == password.charAt(i - 1)) {
                run++;
                if (run >= minLen) {
                    return true;
                }
            } else {
                run = 1;
            }
        }
        return false;
    }
}

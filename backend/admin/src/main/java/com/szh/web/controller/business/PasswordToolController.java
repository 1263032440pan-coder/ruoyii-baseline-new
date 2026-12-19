package com.szh.web.controller.business;

import com.szh.common.annotation.Anonymous;
import com.szh.common.constant.UserConstants;
import com.szh.common.core.domain.AjaxResult;
import com.szh.common.utils.SecurityUtils;
import com.szh.common.utils.password.PasswordStrengthUtils;
import com.szh.web.domain.business.password.PasswordEncryptDTO;
import com.szh.web.domain.business.password.PasswordGenerateVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

@Anonymous
@Tag(name = "密码工具")
@Validated
@RestController
@RequestMapping("/tool/password")
public class PasswordToolController {

    private static final int DEFAULT_RANDOM_PASSWORD_LENGTH = 16;
    private static final int MAX_GENERATE_ATTEMPTS = 100;

    private static final String LOWERCASE = "abcdefghjkmnpqrstuvwxyz";
    private static final String UPPERCASE = "ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "!@#$%^&*_-+=";
    private static final String ALL_CHARS = LOWERCASE + UPPERCASE + DIGITS + SYMBOLS;

    private final SecureRandom secureRandom = new SecureRandom();

    @Operation(summary = "使用 BCrypt 加密明文密码")
    @PostMapping("/encrypt")
    public AjaxResult<PasswordGenerateVO> encrypt(@Valid @RequestBody PasswordEncryptDTO dto) {
        String encryptedPassword = SecurityUtils.encryptPassword(dto.getPassword());
        return AjaxResult.success(new PasswordGenerateVO(dto.getPassword(), encryptedPassword));
    }

    @Operation(summary = "生成强随机明文密码及 BCrypt 加密结果")
    @GetMapping("/random")
    public AjaxResult<PasswordGenerateVO> random(
            @Parameter(description = "密码长度，8-50")
            @RequestParam(defaultValue = "" + DEFAULT_RANDOM_PASSWORD_LENGTH) Integer length) {
        int actualLength = length == null ? DEFAULT_RANDOM_PASSWORD_LENGTH : length;
        if (actualLength < UserConstants.PASSWORD_MIN_LENGTH || actualLength > UserConstants.PASSWORD_MAX_LENGTH) {
            return AjaxResult.error(String.format("length must be between %d and %d",
                    UserConstants.PASSWORD_MIN_LENGTH, UserConstants.PASSWORD_MAX_LENGTH));
        }

        String plainPassword = generateAcceptablePassword(actualLength);
        return AjaxResult.success(new PasswordGenerateVO(plainPassword, SecurityUtils.encryptPassword(plainPassword)));
    }

    private String generateAcceptablePassword(int length) {
        for (int i = 0; i < MAX_GENERATE_ATTEMPTS; i++) {
            String password = generateCandidate(length);
            if (PasswordStrengthUtils.isAcceptable(password, null)) {
                return password;
            }
        }
        throw new IllegalStateException("Failed to generate acceptable password");
    }

    private String generateCandidate(int length) {
        List<Character> chars = new ArrayList<>(length);
        chars.add(randomChar(LOWERCASE));
        chars.add(randomChar(UPPERCASE));
        chars.add(randomChar(DIGITS));
        chars.add(randomChar(SYMBOLS));

        while (chars.size() < length) {
            chars.add(randomChar(ALL_CHARS));
        }
        shuffle(chars);

        StringBuilder password = new StringBuilder(length);
        for (Character c : chars) {
            password.append(c);
        }
        return password.toString();
    }

    private char randomChar(String source) {
        return source.charAt(secureRandom.nextInt(source.length()));
    }

    private void shuffle(List<Character> chars) {
        for (int i = chars.size() - 1; i > 0; i--) {
            int j = secureRandom.nextInt(i + 1);
            Character value = chars.get(i);
            chars.set(i, chars.get(j));
            chars.set(j, value);
        }
    }
}

package com.xzmobile.platform.multiauth.channel.sms;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Pure JDK 17 cryptographic and encoding helpers for native SMS gateway integrations.
 */
final class SmsCryptoSupport {

    static final String EMPTY_SHA256_HEX = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    private static final HexFormat HEX_LOWER = HexFormat.of();

    private SmsCryptoSupport() {
    }

    static String md5Hex(String input) {
        return digestHex("MD5", input.getBytes(StandardCharsets.UTF_8));
    }

    static String sha256Hex(String input) {
        return digestHex("SHA-256", input.getBytes(StandardCharsets.UTF_8));
    }

    static String sha256Hex(byte[] input) {
        return digestHex("SHA-256", input);
    }

    static String hmacSha256Hex(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HEX_LOWER.formatHex(raw);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HmacSHA256 algorithm is unavailable", ex);
        }
    }

    static String base64EncodeUtf8(String input) {
        return Base64.getEncoder().encodeToString(input.getBytes(StandardCharsets.UTF_8));
    }

    static String rfc3986PercentEncode(String value) {
        if (value == null) {
            return "";
        }
        return URLEncoder.encode(value, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }

    private static String digestHex(String algorithm, byte[] input) {
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            return HEX_LOWER.formatHex(digest.digest(input));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(algorithm + " algorithm is unavailable", ex);
        }
    }
}

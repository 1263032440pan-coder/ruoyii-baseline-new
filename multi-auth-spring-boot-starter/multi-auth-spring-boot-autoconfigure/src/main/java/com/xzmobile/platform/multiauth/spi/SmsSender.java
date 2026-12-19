package com.xzmobile.platform.multiauth.spi;

/**
 * Optional SPI for sending SMS verification codes in SMS challenge channels.
 */
public interface SmsSender {

    /**
     * Send an SMS challenge code to the target phone number.
     */
    void send(String appKey, String phone, String code, String scene);
}

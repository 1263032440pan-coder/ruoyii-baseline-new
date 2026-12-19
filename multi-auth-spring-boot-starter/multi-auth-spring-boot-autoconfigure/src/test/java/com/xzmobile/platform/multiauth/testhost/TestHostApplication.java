package com.xzmobile.platform.multiauth.testhost;

import com.xzmobile.platform.multiauth.spi.AuthTokenIssuer;
import com.xzmobile.platform.multiauth.spi.PasswordAuthenticator;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * Micro fake host application used in src/test to verify starter auto-configuration and SPIs.
 */
@SpringBootApplication
public class TestHostApplication {

    @Bean
    public InMemoryUserResolver inMemoryUserResolver() {
        return new InMemoryUserResolver();
    }

    @Bean
    public AuthTokenIssuer<TestUser, String> authTokenIssuer() {
        return new DummyTokenIssuer();
    }

    @Bean
    public PasswordAuthenticator<TestUser> passwordAuthenticator(InMemoryUserResolver userResolver) {
        return new FakePasswordAuthenticator(userResolver);
    }
}

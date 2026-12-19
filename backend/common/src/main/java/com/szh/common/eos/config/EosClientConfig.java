package com.szh.common.eos.config;

import com.szh.common.exception.ServiceException;
import com.szh.common.utils.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.time.Duration;

@Configuration
@ConditionalOnProperty(prefix = "eos", name = "enabled", havingValue = "true")
public class EosClientConfig {

    @Bean(name = "eosSdkHttpClient", destroyMethod = "close")
    public SdkHttpClient eosSdkHttpClient(EosProperties eos) {
        int connectionSeconds = Math.max(2, eos.getHttpConnectionTimeoutSeconds());
        int socketSeconds = Math.max(5, eos.getHttpSocketTimeoutSeconds());
        return ApacheHttpClient.builder()
                .connectionTimeout(Duration.ofSeconds(connectionSeconds))
                .socketTimeout(Duration.ofSeconds(socketSeconds))
                .build();
    }

    @Bean
    public S3Client eosS3Client(EosProperties eos, @Qualifier("eosSdkHttpClient") SdkHttpClient eosSdkHttpClient) {
        validate(eos);
        return S3Client.builder()
                .httpClient(eosSdkHttpClient)
                .endpointOverride(endpointUri(eos.getEndpoint()))
                .region(Region.of(eos.getRegion()))
                .credentialsProvider(credentialsProvider(eos))
                .serviceConfiguration(s3Configuration(eos))
                .build();
    }

    @Bean
    public S3Presigner eosS3Presigner(EosProperties eos) {
        validate(eos);
        String endpoint = StringUtils.isNotBlank(eos.getPresignerEndpoint())
                ? eos.getPresignerEndpoint()
                : eos.getEndpoint();
        return S3Presigner.builder()
                .endpointOverride(endpointUri(endpoint))
                .region(Region.of(eos.getRegion()))
                .credentialsProvider(credentialsProvider(eos))
                .serviceConfiguration(s3Configuration(eos))
                .build();
    }

    private static void validate(EosProperties eos) {
        if (StringUtils.isBlank(eos.getEndpoint())) {
            throw new ServiceException("EOS endpoint is not configured");
        }
        if (StringUtils.isBlank(eos.getAccessKey()) || StringUtils.isBlank(eos.getSecretKey())) {
            throw new ServiceException("EOS access-key or secret-key is not configured");
        }
    }

    private static StaticCredentialsProvider credentialsProvider(EosProperties eos) {
        AwsBasicCredentials credentials = AwsBasicCredentials.create(eos.getAccessKey(), eos.getSecretKey());
        return StaticCredentialsProvider.create(credentials);
    }

    private static S3Configuration s3Configuration(EosProperties eos) {
        return S3Configuration.builder()
                .pathStyleAccessEnabled(eos.isPathStyleAccess())
                .build();
    }

    private static URI endpointUri(String endpoint) {
        return URI.create(trimTrailingSlash(endpoint));
    }

    private static String trimTrailingSlash(String value) {
        String result = value == null ? "" : value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}

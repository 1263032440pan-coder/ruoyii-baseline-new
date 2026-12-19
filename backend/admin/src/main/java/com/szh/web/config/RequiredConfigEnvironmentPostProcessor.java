package com.szh.web.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.io.FileSystemResource;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public class RequiredConfigEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {
    private static final String PLACEHOLDER_TEXT = "请填写";

    private static final String[] REQUIRED_CONFIG_KEYS = {
            "project.name",
            "db.master.name",
            "db.master.username",
            "db.master.password",
            "db.master.ip",
            "db.master.port",
            "rds.ip",
            "rds.port",
            "rds.database",
            "rds.password",
            "xss.excludes",
            "xss.urlPatterns"
    };

    public static void checkSourceResourcesBeforeRun(String[] args) {
        Path resourceDir = findSourceResourceDir();
        if (resourceDir == null) {
            return;
        }

        Properties properties = new Properties();
        loadYaml(properties, resourceDir.resolve("application.yml"));

        String activeProfiles = resolveActiveProfiles(args, properties);
        if (StringUtils.hasText(activeProfiles)) {
            Arrays.stream(activeProfiles.split(","))
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .forEach(profile -> loadYaml(properties, resourceDir.resolve("application-" + profile + ".yml")));
        }

        String activeProfileLabel = buildActiveProfileLabel(activeProfiles);
        List<String> invalidKeys = collectInvalidKeys(key -> getPropertyAsString(properties, key), activeProfileLabel);
        if (!invalidKeys.isEmpty()) {
            System.err.println(buildMessage(invalidKeys));
            System.exit(1);
        }
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String activeProfileLabel = buildActiveProfileLabel(
                environment.getActiveProfiles(),
                environment.getProperty("spring.profile.active")
        );
        List<String> invalidKeys = collectInvalidKeys(environment::getProperty, activeProfileLabel);

        if (!invalidKeys.isEmpty()) {
            System.err.println(buildMessage(invalidKeys));
            System.exit(1);
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    private static List<String> collectInvalidKeys(ConfigValueResolver resolver, String activeProfileLabel) {
        List<String> invalidKeys = new ArrayList<>();
        for (String key : REQUIRED_CONFIG_KEYS) {
            String value = resolver.getProperty(key);
            if (needsChange(key, value)) {
                invalidKeys.add(key + " = " + formatValue(value, activeProfileLabel));
            }
        }
        return invalidKeys;
    }

    private static boolean needsChange(String key, String value) {
        if (!StringUtils.hasText(value)) {
            return !"rds.password".equals(key);
        }
        if ("project.name".equals(key) && !StringUtils.hasText(value)) {
            return true;
        }
        return value.contains(PLACEHOLDER_TEXT);
    }

    private static String formatValue(String value, String activeProfileLabel) {
        if (value == null) {
            return "<未配置>";
        }
        if (!value.contains(PLACEHOLDER_TEXT)) {
            return value;
        }
        String normalizedValue = value
                .replace("生产环境", "")
                .replace("测试环境", "")
                .replace("开发环境", "");
        return normalizedValue.replace(PLACEHOLDER_TEXT, PLACEHOLDER_TEXT + activeProfileLabel);
    }

    private static String buildActiveProfileLabel(String activeProfiles) {
        if (!StringUtils.hasText(activeProfiles)) {
            return "当前激活环境";
        }
        return Arrays.stream(activeProfiles.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .findFirst()
                .map(profile -> profile + "环境")
                .orElse("当前激活环境");
    }

    private static String buildActiveProfileLabel(String[] activeProfiles) {
        return buildActiveProfileLabel(activeProfiles, null);
    }

    private static String buildActiveProfileLabel(String[] activeProfiles, String fallbackActiveProfiles) {
        String activeProfile = activeProfiles == null ? null : Arrays.stream(activeProfiles)
                .map(String::trim)
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(null);
        if (StringUtils.hasText(activeProfile)) {
            return activeProfile + "环境";
        }
        return buildActiveProfileLabel(fallbackActiveProfiles);
    }

    private static String buildMessage(List<String> invalidKeys) {
        StringBuilder message = new StringBuilder();
        message.append("\n启动配置未完成，请先修改以下配置项")
                .append("\n");
        for (String invalidKey : invalidKeys) {
            message.append(" - ").append(invalidKey).append('\n');
        }
        message.append("请在 application.yml 或当前激活环境的 application-*.yml 中填写真实项目、数据库和 Redis 配置后再启动。\n")
                .append("完整配置说明请阅读 README.md。");
        return message.toString();
    }

    private static Path findSourceResourceDir() {
        List<Path> candidates = List.of(
                Path.of("admin", "src", "main", "resources"),
                Path.of("src", "main", "resources")
        );
        for (Path candidate : candidates) {
            if (Files.exists(candidate.resolve("application.yml"))) {
                return candidate;
            }
        }
        return null;
    }

    private static void loadYaml(Properties target, Path yamlPath) {
        if (!Files.exists(yamlPath)) {
            return;
        }
        YamlPropertiesFactoryBean factoryBean = new YamlPropertiesFactoryBean();
        factoryBean.setResources(new FileSystemResource(yamlPath));
        Properties properties = factoryBean.getObject();
        if (properties != null) {
            target.putAll(properties);
        }
    }

    private static String resolveActiveProfiles(String[] args, Properties properties) {
        String fromArgs = findArgumentValue(args, "--spring.profiles.active=");
        if (StringUtils.hasText(fromArgs)) {
            return fromArgs;
        }
        String fromCompatibleArgs = findArgumentValue(args, "--spring.profile.active=");
        if (StringUtils.hasText(fromCompatibleArgs)) {
            return fromCompatibleArgs;
        }
        String fromSystemProperty = System.getProperty("spring.profiles.active");
        if (StringUtils.hasText(fromSystemProperty)) {
            return fromSystemProperty;
        }
        String fromCompatibleSystemProperty = System.getProperty("spring.profile.active");
        if (StringUtils.hasText(fromCompatibleSystemProperty)) {
            return fromCompatibleSystemProperty;
        }
        String fromEnvironment = System.getenv("SPRING_PROFILES_ACTIVE");
        if (StringUtils.hasText(fromEnvironment)) {
            return fromEnvironment;
        }
        String fromCompatibleEnvironment = System.getenv("SPRING_PROFILE_ACTIVE");
        if (StringUtils.hasText(fromCompatibleEnvironment)) {
            return fromCompatibleEnvironment;
        }
        String fromCompatibleProperty = getPropertyAsString(properties, "spring.profile.active");
        if (StringUtils.hasText(fromCompatibleProperty)) {
            return fromCompatibleProperty;
        }
        return getPropertyAsString(properties, "spring.profiles.active");
    }

    private static String getPropertyAsString(Properties properties, String key) {
        Object value = properties.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static String findArgumentValue(String[] args, String prefix) {
        if (args == null) {
            return null;
        }
        for (String arg : args) {
            if (arg != null && arg.startsWith(prefix)) {
                return arg.substring(prefix.length());
            }
        }
        return null;
    }

    @FunctionalInterface
    private interface ConfigValueResolver {
        String getProperty(String key);
    }
}

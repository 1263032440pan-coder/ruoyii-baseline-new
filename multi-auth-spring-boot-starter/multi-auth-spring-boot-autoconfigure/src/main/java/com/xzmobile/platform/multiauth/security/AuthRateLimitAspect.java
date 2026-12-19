package com.xzmobile.platform.multiauth.security;

import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.util.Objects;

/**
 * Aspect 1: Scoped strictly to methods annotated with {@link AuthRateLimit}.
 */
@Aspect
public class AuthRateLimitAspect {

    private final RateLimitGuard rateLimitGuard;
    private final ExpressionParser expressionParser = new SpelExpressionParser();
    private final ParameterNameDiscoverer parameterNameDiscoverer = new DefaultParameterNameDiscoverer();

    public AuthRateLimitAspect(RateLimitGuard rateLimitGuard) {
        this.rateLimitGuard = Objects.requireNonNull(rateLimitGuard, "rateLimitGuard must not be null");
    }

    @Before("@annotation(authRateLimit)")
    public void enforceRateLimit(JoinPoint joinPoint, AuthRateLimit authRateLimit) {
        Object[] args = joinPoint.getArgs();
        EvaluationContext evalContext = buildEvaluationContext(joinPoint, args);

        String channel = resolveExpressionOrLiteral(authRateLimit.channel(), evalContext);
        String target = resolveExpressionOrLiteral(authRateLimit.target(), evalContext);
        String clientIp = null;

        if (args != null) {
            for (Object arg : args) {
                if (arg instanceof ChallengeSendRequest req) {
                    if (!StringUtils.hasText(channel)) {
                        channel = req.getChannel();
                    }
                    if (!StringUtils.hasText(target)) {
                        target = req.getTarget();
                    }
                } else if (arg instanceof AuthLoginRequest req) {
                    if (!StringUtils.hasText(channel)) {
                        channel = req.getChannel();
                    }
                    if (!StringUtils.hasText(target)) {
                        target = req.getPrincipal();
                    }
                } else if (arg instanceof AuthRegisterPayload payload) {
                    if (!StringUtils.hasText(channel)) {
                        channel = payload.getChannel();
                    }
                    if (!StringUtils.hasText(target)) {
                        target = payload.getPrincipal();
                    }
                } else if (arg instanceof AuthContext ctx && !StringUtils.hasText(clientIp)) {
                    clientIp = ctx.getClientIp();
                }
            }
        }

        rateLimitGuard.checkAndRecord(
                channel,
                target,
                clientIp,
                authRateLimit.cooldownSeconds(),
                authRateLimit.dailyLimitPerTarget(),
                authRateLimit.dailyLimitPerIp());
    }

    private EvaluationContext buildEvaluationContext(JoinPoint joinPoint, Object[] args) {
        StandardEvaluationContext context = new StandardEvaluationContext();
        if (args == null || !(joinPoint.getSignature() instanceof MethodSignature methodSignature)) {
            return context;
        }
        Method method = methodSignature.getMethod();
        String[] paramNames = parameterNameDiscoverer.getParameterNames(method);
        if (paramNames != null) {
            for (int i = 0; i < Math.min(paramNames.length, args.length); i++) {
                context.setVariable(paramNames[i], args[i]);
            }
        }
        return context;
    }

    private String resolveExpressionOrLiteral(String expression, EvaluationContext evalContext) {
        if (!StringUtils.hasText(expression)) {
            return null;
        }
        String trimmed = expression.trim();
        if (trimmed.contains("#") || trimmed.startsWith("'")) {
            Object value = expressionParser.parseExpression(trimmed).getValue(evalContext);
            return value != null ? String.valueOf(value) : null;
        }
        return trimmed;
    }
}

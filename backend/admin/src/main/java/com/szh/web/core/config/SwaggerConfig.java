package com.szh.web.core.config;

import com.szh.common.config.PlatformConfig;
import com.szh.common.core.domain.AjaxResult;
import com.szh.common.core.page.TableDataInfo;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.converter.ResolvedSchema;
import org.springframework.beans.factory.SmartInitializingSingleton;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.ResolvableType;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.PathContainer;
import org.springframework.core.MethodParameter;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.condition.PathPatternsRequestCondition;
import org.springframework.web.servlet.mvc.condition.PatternsRequestCondition;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.pattern.PathPattern;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.Arrays;
import java.util.Iterator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * OpenAPI / Knife4j 闂佹澘绉堕悿鍡涙晬濮樺啿顏熷〒姘箓閸炲绱旈鑽ょ憿濞戞挻鑹炬慨鐔煎礆閸℃瑧鐭嬮柕鍡曠閸欏繒浠﹂埀?Bearer 閻犲鍟抽惁顖涘緞濞ｎ兘鍋? *
 * @author admin
 */
@Configuration
public class SwaggerConfig {

    private static final String AUTH_SCHEME_NAME = HttpHeaders.AUTHORIZATION;

    /**
     * 濞戞挸绉村﹢?OpenAPI 閻忕偛鍊介々锕€效閸岀偛顥戦柡澶婂暟濞堟垿骞掗妷銉ョ稉闁告挸绉剁槐鎴︽晬閸粎鐭濋柛娆樺灥椤?Spring Security 濞ｅ洦绻冩慨銏ゆ晬?     */
    private static final List<String> GLOBAL_AUTH_EXCLUDED_PATH_PREFIXES = Arrays.asList(
            "/swagger/dev/",
            "/login",
            "/register",
            "/captchaImage",
            "/auth/");

    /**
     * 缂侇垵宕电划娲春閾忚鏀ㄩ梺鏉跨Ф閻?     */
    @Autowired
    private PlatformConfig platformConfig;

    /**
     * {@link AjaxResult} 缂備綀鍕棡 {@link java.util.LinkedHashMap}闁挎稑顔抴agger-core 濞村吋纰嶇€?Map 鐎点倗鍎よ啯闁挎稑娼奷ditionalProperties闁挎稑顧€缁?     * 婵炲绋戦悗?{@code T} 濞?{@code code/msg/data} 閻犲浂鍘虹粻鐔哥▔閵忕姰浜奸柕鍡楀€瑰﹢鐗堟姜椤掍礁搴婇柛锝冨妼濠€顏堝箥閳ь剟寮?SpringDoc 婵炲鍔岄崬鐣屸偓鐟版湰閸ㄦ碍绋婄€ｎ亝鍊甸柟缁樺笒閸?     * {@link ModelConverters} 闂侀箖绠栭々濠氭晬鐏炶偐鍠橀柛蹇撶墕閻?AjaxResult 閻熸瑱绲鹃悗鑺ョ▔閻戞ɑ鐝梺顐ｈ壘椤曨喚鎸掗垾瀹犲珯闂侇偅甯掔紞濠勬喆閿濆棛鈧?{@code data} 缂侇偉顕ч悗鐑藉Υ?     */
    @Bean
    SmartInitializingSingleton registerAjaxResultLinkedHashMapModelConverterFirst() {
        return () -> {
            ModelConverters converters = ModelConverters.getInstance();
            converters.removeConverter(AjaxResultLinkedHashMapModelConverter.INSTANCE);
            converters.addConverter(AjaxResultLinkedHashMapModelConverter.INSTANCE);
        };
    }

    @Bean
    public OpenAPI customOpenApi() {
        SecurityScheme bearer = new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY)
                .name(HttpHeaders.AUTHORIZATION)
                .in(SecurityScheme.In.HEADER)
                .scheme("bearer")
                .bearerFormat("JWT");

        return new OpenAPI().components(new Components()
                        .addSecuritySchemes(AUTH_SCHEME_NAME, bearer))
                .info(apiInfo());
    }

    /**
     * 濞戞挻鑹炬慨鐔煎箳閵夈儱缍撻柛鎺戞缁秹鏁嶉崼銉ｂ偓搴㈡償韫囨凹娼?@Order闁挎稒鐭槐顓㈠礂閸粎鑹鹃柤姹囧劙缁剁兘宕氶崱娆戠煁閻忕偞娲滈妵姘舵晬?     */
    @Bean
    @Order(1)
    public GroupedOpenApi businessGroupedOpenApi(RequestMappingHandlerMapping handlerMapping) {
        return GroupedOpenApi.builder()
                .group("business")
                .displayName("01-\u4e1a\u52a1\u63a5\u53e3")
                .packagesToScan("com.szh.web.controller.business")
                .addOperationCustomizer(new GenericResponseSchemaOperationCustomizer())
                .addOpenApiCustomizer(genericResponseComponentOpenApiCustomizer(handlerMapping))
                .build();
    }

    /**
     * 闁兼眹鍎扮欢宄邦浖閸℃浠告俊顖椻偓铏仴闁挎稒顒瓂stem闁靛棔娌無nitor闁靛棔绶氶埀顒佹皑閺併倝濡存担鍝ユ毎闁哄啯婀归幑銏ゅ礉鎺抽埀顑挎閸烆剟鎯嶆担鐑樻櫢闁?     */
    @Bean
    @Order(2)
    public GroupedOpenApi ruoyiGroupedOpenApi(RequestMappingHandlerMapping handlerMapping) {
        return GroupedOpenApi.builder()
                .group("ruoyi")
                .displayName("02-\u82e5\u4f9d\u5185\u7f6e")
                .packagesToScan(
                        "com.szh.web.controller.system",
                        "com.szh.web.controller.monitor",
                        "com.szh.web.controller.common",
                        "com.szh.quartz.controller",
                        "com.szh.generator.controller")
                .addOperationCustomizer(new GenericResponseSchemaOperationCustomizer())
                .addOpenApiCustomizer(genericResponseComponentOpenApiCustomizer(handlerMapping))
                .build();
    }

    /**
     * 濞?Knife4j 闁稿繒鍘ч鎰版晬濮橆剦鍤犳慨锝呯箣闁?Operation 闁圭鍊藉ù鍥┾偓鐟邦槸閸欏繑銇勯惂鍝ョ濞寸姴鎳愰弫?components 闁稿繈鍔岄惇?security 闁哄啫鐖奸崕鎾礆閸℃瑥顣奸柡鍫墲閻ㄧ喓鎷犻弴鐔革骏 Header闁?     */
    @Bean
    @Order(100)
    public GlobalOpenApiCustomizer globalAuthorizeOpenApiCustomizer() {
        return openApi -> {
            if (openApi.getPaths() == null || openApi.getPaths().isEmpty()) {
                return;
            }
            openApi.getPaths().forEach((path, pathItem) -> {
                if (path == null || isAuthExcluded(path)) {
                    return;
                }
                pathItem.readOperations().forEach(operation ->
                        operation.addSecurityItem(new SecurityRequirement().addList(AUTH_SCHEME_NAME)));
            });
        };
    }

    /**
     * 闁轰胶绻濋崬?OpenAPI 闁汇垻鍠愰崹姘跺触鎼粹€虫櫃闁?{@link RequestMappingHandlerMapping} 闁告瑥绉甸悡锟犳儑閻旈鏉?{@link HandlerMethod}闁?     * 鐎殿喖鎼崺妤冩啺閸℃瑦纾?200 闁告繂绉寸花?JSON Schema闁靛棗鍊借闁告劖濞婇崕鎾礆閸℃绨氶柡鍜佸灟缁楀懏绂掗崨瀛樻祮 {@link OperationCustomizer} 闁哄啳顔愮槐娆撳触椤愩垹鐎荤紓浣稿閺嬪啫顩奸敐鍐ｅ亾?     * Knife4j 閻熸瑱绲鹃悗鑺ャ亜閸濆嫮纰嶇紒娑橆檧缁辨碍绂掑鍡樷枖缂佲偓?{@code data} 闁哄啰濮寸粊鍨附濡も偓閻⊙冣枔閻㈠灚鐣遍梻鍌ゅ櫍椤ｄ粙鏁嶇仦鑲╀紣濠?{@code GET /business/six/dashboard/mobile-home}
     * 闁?{@code AjaxResult<MobileHomeVO>}闁?     */
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    @ConditionalOnBean(RequestMappingHandlerMapping.class)
    public GlobalOpenApiCustomizer globalGenericResponseFromHandlerMappingCustomizer(
            RequestMappingHandlerMapping handlerMapping) {
        return genericResponseComponentOpenApiCustomizer(handlerMapping)::customise;
    }

    private static OpenApiCustomizer genericResponseComponentOpenApiCustomizer(
            RequestMappingHandlerMapping handlerMapping) {
        return openApi -> {
            if (openApi.getPaths() == null || openApi.getPaths().isEmpty()) {
                return;
            }
            openApi.getPaths().forEach((pathStr, pathItem) -> {
                if (pathStr == null || pathItem == null) {
                    return;
                }
                Map<PathItem.HttpMethod, Operation> ops = pathItem.readOperationsMap();
                if (ops == null || ops.isEmpty()) {
                    return;
                }
                ops.forEach((httpMethod, operation) -> {
                    if (operation == null) {
                        return;
                    }
                    RequestMethod springMethod = toSpringRequestMethod(httpMethod);
                    if (springMethod == null) {
                        return;
                    }
                    HandlerMethod handlerMethod = resolveHandlerMethod(handlerMapping, pathStr, springMethod);
                    normalizeRequestBodyAndQueryForGetHead(openApi, httpMethod, operation, handlerMethod);
                    if (handlerMethod == null) {
                        return;
                    }
                    enrichGenericWrapperResponse(openApi, operation, handlerMethod);
                });
            });
        };
    }

    /**
     * 缂備胶鍠嶇粩瀛樼┍椤旂瓔鍔€婵炲绋戦悗鐑藉传瀹ュ懐瀹夐柛鏍ф嚀椤ュ﹦鐚鹃懡銈嗙暠 OpenAPI Schema闁?     *
     * <p>Springdoc 閻?{@code AjaxResult<T>} 閺夆晜鐟х悮?Map 閻庢稒鍔楃悮顐﹀礌閸涢偊妫呴柛婵嗙Т缁ㄦ煡鎯冮崟顒傘€愰柛銊ヮ儓閻︽垿宕氶锛勭憹缂佸鍟块悾楣冩晬?     * Knife4j 濞戞搩鍘奸鎰板及閹惧啿娑ч柣顏勵儏閸?data 闁?object闁挎稑鐬煎﹢鍛▔瀹ュ懎鐓?data 闁告劕鎳橀崕瀵糕偓娑欘殕椤斿瞼鎷犵€涙ɑ顫栭柕鍡楀€界换鏍煂鐏炶姤韬梺鏉跨Ф閻ゅ棛浠?     * 闁?{@link HandlerMethod#getReturnType()} 閻熸瑱绲鹃悗浠嬫儑閻旈鏉介弶鈺傛煥濞叉牕鈻斿☉妯尖偓鐑芥晬鐏炲€熷珯閻庣數顢婄€氥垺绗熷┑鍡欏煑閻熸瑤鑳跺▓?     * 闁告鍠庨～鎰尵鐠囪尙鈧?{@code TableDataInfo} / {@code AjaxResult}闁挎稑鐗婂Λ銈呪枖濞戞鈧兘宕ｉ崒娑欐闁挎稑顦扮€垫粓宕楅妷銉ユ闁规亽鍔嶉弻?     * 闁告帗顨夐妴鍐偘鐏炶棄甯楃紒杈╁У閸?GET 闁规亽鍎辫ぐ娑㈡儍?data 缂備焦鎸婚悗顖炴晬瀹€鈧划鐑樼▔閳ь剟鎮介悢绋跨亣 200 闁告繂绉寸花?schema闁挎稑鐭傛导鈺呭礂瀹ュ懏韬☉鎾磋壘婵?Controller
     * 濞戞挸锕埀顒佸姃闁叉粓宕?@ApiResponse闁?/p>
     */
    @Bean
    public OperationCustomizer genericResponseSchemaCustomizer() {
        return new GenericResponseSchemaOperationCustomizer();
    }

    /**
     * Lambda 鐟滆埇鍨圭槐锟犳儍?OperationCustomizer 闁哄啰濮电涵鑸电珶閻楀牊顫栧銈呮惈缁參鏁嶅☉妯兼澖闁?Ordered 濞ｅ洦绻嗛惁澶愬捶?SpringDoc 濮掓稒顭堥缁樺緞閸曨厽鍊炲☉鏂款儏閹?     * 闁告劕绉烽々顐︽儎?200 闁告繂绉寸花?schema闁挎稑鐭傛导鈺呭礂?data 濞寸姴绉崇拹鐔煎礌閸喗鍊?object闁靛棔绀侀悺褍鈻撴担鍐惧殯闁哄嫬绨煎☉顏呭緞娓氬簱鍋?     */
    private static final class GenericResponseSchemaOperationCustomizer implements OperationCustomizer, Ordered {

        @Override
        public Operation customize(Operation operation, HandlerMethod handlerMethod) {
            enrichGenericWrapperResponse(operation, handlerMethod);
            applyQueryParameterRequiredFromSchema(operation, handlerMethod);
            return operation;
        }

        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE;
        }
    }

    private static void normalizeRequestBodyAndQueryForGetHead(
            OpenAPI openApi, PathItem.HttpMethod httpMethod, Operation operation, HandlerMethod handlerMethod) {
        if (operation == null || httpMethod == null) {
            return;
        }
        if (httpMethod != PathItem.HttpMethod.GET && httpMethod != PathItem.HttpMethod.HEAD) {
            return;
        }
        convertRequestBodyPropertiesToQueryParameters(openApi, operation, handlerMethod);
        normalizeDebugQueryParameters(operation, handlerMethod);
        operation.setRequestBody(null);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void convertRequestBodyPropertiesToQueryParameters(
            OpenAPI openApi, Operation operation, HandlerMethod handlerMethod) {
        if (operation.getRequestBody() == null || operation.getRequestBody().getContent() == null) {
            return;
        }
        Class<?> queryDtoClass = resolveQueryDtoParameterType(handlerMethod);
        for (io.swagger.v3.oas.models.media.MediaType mediaType : operation.getRequestBody().getContent().values()) {
            if (mediaType == null || mediaType.getSchema() == null) {
                continue;
            }
            Schema<?> bodySchema = resolveSchemaRef(openApi, mediaType.getSchema());
            if (bodySchema == null || bodySchema.getProperties() == null || bodySchema.getProperties().isEmpty()) {
                continue;
            }
            List<String> requiredNames = bodySchema.getRequired();
            for (Map.Entry<String, Schema> entry : ((Map<String, Schema>) bodySchema.getProperties()).entrySet()) {
                String name = entry.getKey();
                Schema<?> propertySchema = entry.getValue();
                if (name == null || name.isEmpty() || propertySchema == null) {
                    continue;
                }
                applyFieldSchemaMetadata(queryDtoClass, name, propertySchema);
                ensureDefaultValueFromExample(propertySchema);
                Parameter parameter = new Parameter()
                        .name(name)
                        .in("query")
                        .required(resolveQueryParameterRequired(
                                queryDtoClass, name, requiredNames, propertySchema))
                        .schema(propertySchema);
                if (propertySchema.getDescription() != null && !propertySchema.getDescription().isEmpty()) {
                    parameter.description(propertySchema.getDescription());
                }
                upsertQueryParameter(operation, parameter);
            }
            return;
        }
    }

    private static void normalizeDebugQueryParameters(Operation operation, HandlerMethod handlerMethod) {
        if (operation.getParameters() == null || operation.getParameters().isEmpty()) {
            return;
        }
        Class<?> queryDtoClass = resolveQueryDtoParameterType(handlerMethod);
        for (Parameter parameter : operation.getParameters()) {
            if (parameter == null || !"query".equals(parameter.getIn())) {
                continue;
            }
            Schema<?> schema = parameter.getSchema();
            if (schema == null) {
                schema = new StringSchema();
                parameter.setSchema(schema);
            }
            if (schema.getExample() == null && parameter.getExample() != null) {
                schema.example(parameter.getExample());
            }
            applyFieldSchemaMetadata(queryDtoClass, parameter.getName(), schema);
            ensureDefaultValueFromExample(schema);
            Boolean explicitRequired = resolveExplicitRequired(queryDtoClass, parameter.getName());
            if (explicitRequired != null) {
                parameter.required(explicitRequired);
            } else if (queryDtoClass != null && hasDebugDefaultValue(schema)) {
                parameter.required(true);
            }
        }
    }

    private static void applyQueryParameterRequiredFromSchema(Operation operation, HandlerMethod handlerMethod) {
        if (operation == null || handlerMethod == null || operation.getParameters() == null) {
            return;
        }
        Class<?> queryDtoClass = resolveQueryDtoParameterType(handlerMethod);
        if (queryDtoClass == null) {
            return;
        }
        for (Parameter parameter : operation.getParameters()) {
            if (parameter == null || !"query".equals(parameter.getIn())) {
                continue;
            }
            Schema<?> schema = parameter.getSchema();
            if (schema == null) {
                schema = new StringSchema();
                parameter.setSchema(schema);
            }
            if (schema.getExample() == null && parameter.getExample() != null) {
                schema.example(parameter.getExample());
            }
            applyFieldSchemaMetadata(queryDtoClass, parameter.getName(), schema);
            ensureDefaultValueFromExample(schema);
            Boolean explicitRequired = resolveExplicitRequired(queryDtoClass, parameter.getName());
            if (explicitRequired != null) {
                parameter.required(explicitRequired);
            } else if (hasDebugDefaultValue(schema)) {
                parameter.required(true);
            }
        }
    }

    private static void upsertQueryParameter(Operation operation, Parameter parameter) {
        if (operation.getParameters() == null) {
            operation.setParameters(new java.util.ArrayList<>());
        }
        operation.getParameters().removeIf(existing ->
                parameter.getName().equals(existing.getName()) && "query".equals(existing.getIn()));
        operation.addParametersItem(parameter);
    }

    @SuppressWarnings("rawtypes")
    private static Schema<?> resolveSchemaRef(OpenAPI openApi, Schema<?> schema) {
        if (schema == null || schema.get$ref() == null || schema.get$ref().isEmpty()) {
            return schema;
        }
        String refName = refToName(schema.get$ref());
        if (refName == null || openApi == null || openApi.getComponents() == null
                || openApi.getComponents().getSchemas() == null) {
            return schema;
        }
        Schema resolved = openApi.getComponents().getSchemas().get(refName);
        return resolved != null ? resolved : schema;
    }

    private static void ensureDefaultValueFromExample(Schema<?> schema) {
        if (schema == null || schema.getDefault() != null || schema.getExample() == null) {
            return;
        }
        schema.setDefault(schema.getExample());
    }

    private static boolean hasDebugDefaultValue(Schema<?> schema) {
        if (schema == null) {
            return false;
        }
        Object value = schema.getDefault() != null ? schema.getDefault() : schema.getExample();
        return value != null && !String.valueOf(value).isEmpty();
    }

    private static boolean resolveQueryParameterRequired(
            Class<?> queryDtoClass, String name, List<String> requiredNames, Schema<?> propertySchema) {
        Boolean explicitRequired = resolveExplicitRequired(queryDtoClass, name);
        if (explicitRequired != null) {
            return explicitRequired;
        }
        return (requiredNames != null && requiredNames.contains(name)) || hasDebugDefaultValue(propertySchema);
    }

    private static Class<?> resolveQueryDtoParameterType(HandlerMethod handlerMethod) {
        if (handlerMethod == null) {
            return null;
        }
        for (MethodParameter param : handlerMethod.getMethodParameters()) {
            if (param.hasParameterAnnotation(org.springframework.web.bind.annotation.RequestBody.class)
                    || param.hasParameterAnnotation(org.springframework.web.bind.annotation.PathVariable.class)
                    || param.hasParameterAnnotation(org.springframework.web.bind.annotation.RequestParam.class)) {
                continue;
            }
            Class<?> parameterType = param.getParameterType();
            if (parameterType.isPrimitive() || parameterType.isArray()) {
                continue;
            }
            if (jakarta.servlet.ServletRequest.class.isAssignableFrom(parameterType)
                    || jakarta.servlet.ServletResponse.class.isAssignableFrom(parameterType)) {
                continue;
            }
            if (org.springframework.web.multipart.MultipartFile.class.isAssignableFrom(parameterType)) {
                continue;
            }
            if (org.springframework.ui.Model.class.isAssignableFrom(parameterType)
                    || org.springframework.validation.BindingResult.class.isAssignableFrom(parameterType)) {
                continue;
            }
            if (parameterType.getName().startsWith("com.szh.")) {
                return parameterType;
            }
        }
        return null;
    }

    private static Field findDtoField(Class<?> dtoClass, String fieldName) {
        if (dtoClass == null || fieldName == null || fieldName.isEmpty()) {
            return null;
        }
        for (Class<?> current = dtoClass; current != null && !Object.class.equals(current); current = current.getSuperclass()) {
            try {
                return current.getDeclaredField(fieldName);
            } catch (NoSuchFieldException ignored) {
                // Continue searching superclasses.
            }
        }
        return null;
    }

    private static io.swagger.v3.oas.annotations.media.Schema findFieldSchemaAnnotation(
            Class<?> dtoClass, String fieldName) {
        Field field = findDtoField(dtoClass, fieldName);
        return field != null ? field.getAnnotation(io.swagger.v3.oas.annotations.media.Schema.class) : null;
    }

    private static void applyFieldSchemaMetadata(Class<?> dtoClass, String fieldName, Schema<?> schema) {
        io.swagger.v3.oas.annotations.media.Schema annotation = findFieldSchemaAnnotation(dtoClass, fieldName);
        if (annotation == null || schema == null) {
            return;
        }
        if (!annotation.description().isEmpty()
                && (schema.getDescription() == null || schema.getDescription().isEmpty())) {
            schema.description(annotation.description());
        }
        if (!annotation.example().isEmpty() && schema.getExample() == null) {
            schema.example(annotation.example());
        }
        if (!annotation.defaultValue().isEmpty() && schema.getDefault() == null) {
            schema.setDefault(annotation.defaultValue());
        }
    }

    private static Boolean resolveExplicitRequired(Class<?> dtoClass, String fieldName) {
        io.swagger.v3.oas.annotations.media.Schema annotation = findFieldSchemaAnnotation(dtoClass, fieldName);
        if (annotation == null) {
            return null;
        }
        if (annotation.requiredMode() == io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) {
            return true;
        }
        if (annotation.requiredMode() == io.swagger.v3.oas.annotations.media.Schema.RequiredMode.NOT_REQUIRED) {
            return false;
        }
        return null;
    }
    private static void enrichGenericWrapperResponse(Operation operation, HandlerMethod handlerMethod) {
        if (operation == null || handlerMethod == null) {
            return;
        }
        MethodParameter returnParam = handlerMethod.getReturnType();
        ResolvableType returnType = ResolvableType.forMethodParameter(returnParam);
        Schema<?> responseSchema = buildGenericResponseSchema(returnType, handlerMethod);
        if (responseSchema != null) {
            applyJsonOkResponse(operation, responseSchema);
        }
    }

    private static void enrichGenericWrapperResponse(OpenAPI openApi, Operation operation, HandlerMethod handlerMethod) {
        if (operation == null || handlerMethod == null) {
            return;
        }
        MethodParameter returnParam = handlerMethod.getReturnType();
        ResolvableType returnType = ResolvableType.forMethodParameter(returnParam);
        Schema<?> responseSchema = buildGenericResponseComponentRef(openApi, returnType, handlerMethod);
        if (responseSchema == null) {
            responseSchema = buildGenericResponseSchema(returnType, handlerMethod);
        }
        if (responseSchema != null) {
            applyJsonOkResponse(operation, responseSchema);
        }
    }

    private static Schema<?> buildGenericResponseComponentRef(
            OpenAPI openApi, ResolvableType returnType, HandlerMethod handlerMethod) {
        Class<?> rawClass = returnType.resolve();
        if (rawClass == null) {
            return null;
        }
        if (org.springframework.http.ResponseEntity.class.isAssignableFrom(rawClass)) {
            return buildGenericResponseComponentRef(openApi, returnType.getGeneric(0), handlerMethod);
        }
        if (AjaxResult.class.isAssignableFrom(rawClass)) {
            ResolvableType dataType = effectiveAjaxResultDataType(returnType.getGeneric(0), handlerMethod);
            String componentName = ensureAjaxResultComponent(openApi, dataType, handlerMethod);
            return refSchema(componentName);
        }
        if (TableDataInfo.class.isAssignableFrom(rawClass)) {
            ResolvableType rowType = effectiveTableRowType(returnType.getGeneric(0), handlerMethod);
            String componentName = ensureTableDataInfoComponent(openApi, rowType, handlerMethod);
            return refSchema(componentName);
        }
        return null;
    }

    private static Schema<?> buildGenericResponseSchema(ResolvableType returnType, HandlerMethod handlerMethod) {
        Class<?> rawClass = returnType.resolve();
        if (rawClass == null) {
            return null;
        }
        if (org.springframework.http.ResponseEntity.class.isAssignableFrom(rawClass)) {
            return buildGenericResponseSchema(returnType.getGeneric(0), handlerMethod);
        }
        if (AjaxResult.class.isAssignableFrom(rawClass)) {
            ResolvableType dataType = effectiveAjaxResultDataType(returnType.getGeneric(0), handlerMethod);
            return buildAjaxResultSchema(dataType, handlerMethod);
        }
        if (TableDataInfo.class.isAssignableFrom(rawClass)) {
            ResolvableType rowType = effectiveTableRowType(returnType.getGeneric(0), handlerMethod);
            return buildTableDataInfoSchema(rowType, handlerMethod);
        }
        return null;
    }

    private static Schema<?> buildAjaxResultSchema(ResolvableType dataType, HandlerMethod handlerMethod) {
        ObjectSchema schema = new ObjectSchema();
        schema.description("AjaxResult \u54cd\u5e94\u5305\u88c5");
        schema.addProperty(AjaxResult.CODE_TAG, new IntegerSchema().description("\u72b6\u6001\u7801").example(200));
        schema.addProperty(AjaxResult.MSG_TAG, new StringSchema().description("\u8fd4\u56de\u5185\u5bb9").example("\u64cd\u4f5c\u6210\u529f"));
        if (shouldEmitAjaxDataProperty(dataType)) {
            schema.addProperty(AjaxResult.DATA_TAG,
                    buildSchemaForType(dataType, new HashSet<>(), handlerMethod).description("\u6570\u636e\u5bf9\u8c61"));
        }
        return schema;
    }

    private static Schema<?> buildTableDataInfoSchema(ResolvableType rowType, HandlerMethod handlerMethod) {
        ObjectSchema schema = new ObjectSchema();
        ArraySchema rowsSchema = new ArraySchema();
        rowsSchema.description("current page rows");
        rowsSchema.setItems(buildSchemaForType(rowType, new HashSet<>(), handlerMethod));
        schema.description("paged response");
        schema.addProperty("total", new IntegerSchema().format("int64").description("total records").example(100));
        schema.addProperty("rows", rowsSchema);
        schema.addProperty("code", new IntegerSchema().description("business status code").example(200));
        schema.addProperty("msg", new StringSchema().description("message").example("success"));
        return schema;
    }

    private static String ensureAjaxResultComponent(
            OpenAPI openApi, ResolvableType dataType, HandlerMethod handlerMethod) {
        String componentName = safeComponentName("AjaxResult" + schemaNameForType(dataType));
        Map<String, Schema> schemas = ensureSchemas(openApi);
        if (schemas.containsKey(componentName)) {
            return componentName;
        }
        ObjectSchema schema = new ObjectSchema();
        schema.description("AjaxResult \u54cd\u5e94\u5305\u88c5");
        schema.addProperty(AjaxResult.CODE_TAG, new IntegerSchema().description("\u72b6\u6001\u7801").example(200));
        schema.addProperty(AjaxResult.MSG_TAG, new StringSchema().description("\u8fd4\u56de\u5185\u5bb9").example("\u64cd\u4f5c\u6210\u529f"));
        if (shouldEmitAjaxDataProperty(dataType)) {
            Schema<?> dataSchema = buildSchemaForTypeWithComponentRefs(openApi, dataType, handlerMethod);
            dataSchema.description("\u6570\u636e\u5bf9\u8c61");
            schema.addProperty(AjaxResult.DATA_TAG, dataSchema);
        }
        schemas.put(componentName, schema);
        return componentName;
    }

    private static String ensureTableDataInfoComponent(
            OpenAPI openApi, ResolvableType rowType, HandlerMethod handlerMethod) {
        String componentName = safeComponentName("TableDataInfo" + schemaNameForType(rowType));
        Map<String, Schema> schemas = ensureSchemas(openApi);
        if (schemas.containsKey(componentName)) {
            return componentName;
        }
        ObjectSchema schema = new ObjectSchema();
        ArraySchema rowsSchema = new ArraySchema();
        rowsSchema.description("current page rows");
        rowsSchema.setItems(buildSchemaForTypeWithComponentRefs(openApi, rowType, handlerMethod));
        schema.description("paged response");
        schema.addProperty("total", new IntegerSchema().format("int64").description("total records").example(100));
        schema.addProperty("rows", rowsSchema);
        schema.addProperty("code", new IntegerSchema().description("business status code").example(200));
        schema.addProperty("msg", new StringSchema().description("message").example("success"));
        schemas.put(componentName, schema);
        return componentName;
    }

    @SuppressWarnings("rawtypes")
    private static Map<String, Schema> ensureSchemas(OpenAPI openApi) {
        if (openApi.getComponents() == null) {
            openApi.setComponents(new Components());
        }
        if (openApi.getComponents().getSchemas() == null) {
            openApi.getComponents().setSchemas(new java.util.LinkedHashMap<>());
        }
        return openApi.getComponents().getSchemas();
    }

    private static Schema<?> buildSchemaForTypeWithComponentRefs(
            OpenAPI openApi, ResolvableType type, HandlerMethod handlerMethod) {
        Class<?> rawClass = type.resolve();
        if (rawClass == null || Object.class.equals(rawClass)) {
            ResolvableType inferred = inferPayloadTypeFromHandlerParameters(handlerMethod);
            if (inferred != ResolvableType.NONE && inferred.resolve() != null && !Object.class.equals(inferred.resolve())) {
                return buildSchemaForTypeWithComponentRefs(openApi, inferred, handlerMethod);
            }
            return new ObjectSchema();
        }
        if (List.class.isAssignableFrom(rawClass)) {
            ArraySchema arraySchema = new ArraySchema();
            arraySchema.setItems(buildSchemaForTypeWithComponentRefs(openApi, type.getGeneric(0), handlerMethod));
            return arraySchema;
        }
        if (Map.class.isAssignableFrom(rawClass)) {
            return new ObjectSchema();
        }
        if (String.class.equals(rawClass)) {
            return new StringSchema();
        }
        if (Number.class.isAssignableFrom(rawClass) || rawClass.isPrimitive()) {
            return new Schema<>().type("number");
        }
        if (Boolean.class.equals(rawClass) || boolean.class.equals(rawClass)) {
            return new Schema<>().type("boolean");
        }
        if (isProjectDtoType(rawClass)) {
            String componentName = ensureProjectSchemaComponent(openApi, rawClass, handlerMethod);
            return refSchema(componentName);
        }
        return new ObjectSchema();
    }

    private static String ensureProjectSchemaComponent(OpenAPI openApi, Class<?> rawClass, HandlerMethod handlerMethod) {
        Map<String, Schema> schemas = ensureSchemas(openApi);
        try {
            AnnotatedType at = new AnnotatedType(rawClass).resolveAsRef(true).jsonViewAnnotation(null);
            ResolvedSchema resolved = ModelConverters.getInstance().readAllAsResolvedSchema(at);
            if (resolved != null && resolved.referencedSchemas != null) {
                resolved.referencedSchemas.forEach(schemas::putIfAbsent);
            }
            String refName = refToName(resolved != null && resolved.schema != null ? resolved.schema.get$ref() : null);
            if (refName != null) {
                if (!schemas.containsKey(refName) && resolved.schema != null && resolved.schema.get$ref() == null) {
                    schemas.put(refName, resolved.schema);
                }
                return refName;
            }
        } catch (RuntimeException ignored) {
            // Fallback to hand-built schema.
        }
        String fallbackName = safeComponentName(rawClass.getSimpleName());
        schemas.putIfAbsent(fallbackName, buildObjectSchema(rawClass, new HashSet<>(), handlerMethod));
        return fallbackName;
    }

    private static String schemaNameForType(ResolvableType type) {
        Class<?> rawClass = type.resolve();
        if (rawClass == null || Object.class.equals(rawClass) || isVoidType(type)) {
            return "Object";
        }
        if (List.class.isAssignableFrom(rawClass)) {
            return "List" + schemaNameForType(type.getGeneric(0));
        }
        if (Map.class.isAssignableFrom(rawClass)) {
            return "Map";
        }
        return rawClass.getSimpleName();
    }

    private static String safeComponentName(String name) {
        if (name == null || name.isEmpty()) {
            return "Object";
        }
        return name.replaceAll("[^A-Za-z0-9_.-]", "");
    }

    private static String refToName(String ref) {
        if (ref == null || ref.isEmpty()) {
            return null;
        }
        int index = ref.lastIndexOf('/');
        return index >= 0 ? ref.substring(index + 1) : ref;
    }

    private static Schema<?> refSchema(String componentName) {
        return new Schema<>().$ref("#/components/schemas/" + componentName);
    }

    private static Schema<?> buildSchemaForType(ResolvableType type, Set<Class<?>> visiting, HandlerMethod handlerMethod) {
        Class<?> rawClass = type.resolve();
        if (rawClass == null || Object.class.equals(rawClass)) {
            ResolvableType inferred = inferPayloadTypeFromHandlerParameters(handlerMethod);
            if (inferred != ResolvableType.NONE && inferred.resolve() != null && !Object.class.equals(inferred.resolve())) {
                return buildSchemaForType(inferred, visiting, handlerMethod);
            }
            return new ObjectSchema();
        }
        if (List.class.isAssignableFrom(rawClass)) {
            ArraySchema arraySchema = new ArraySchema();
            arraySchema.setItems(buildSchemaForType(type.getGeneric(0), visiting, handlerMethod));
            return arraySchema;
        }
        if (Map.class.isAssignableFrom(rawClass)) {
            return new ObjectSchema();
        }
        if (String.class.equals(rawClass)) {
            return new StringSchema();
        }
        if (Number.class.isAssignableFrom(rawClass) || rawClass.isPrimitive()) {
            return new Schema<>().type("number");
        }
        if (Boolean.class.equals(rawClass) || boolean.class.equals(rawClass)) {
            return new Schema<>().type("boolean");
        }
        if (isProjectDtoType(rawClass)) {
            Schema<?> fromConverter = buildDtoSchemaViaModelConverter(rawClass);
            if (fromConverter != null) {
                return fromConverter;
            }
            return buildObjectSchema(rawClass, visiting, handlerMethod);
        }
        return new ObjectSchema();
    }

    /**
     * 闁哄牜鍓熼妴宥夋儎椤旀槒鍘柣銏ｉ哺鐢挳宕ｉ敐鍫㈢闁?闁告帒妫濋妴澶屾偘瀹€鈧▓?DTO闁靛棔绠揙 闁秆冩搐鐎垫﹢宕?com.szh 濞戞挸顑戠槐閬嶆偨?swagger-core 閻熸瑱绲鹃悗鑺ョ閵夈倗鈹掑☉?@Schema 闁硅绻楅崼顏呯▔閳ь剟鎳涘ǎ顑藉亾?     */
    private static boolean isProjectDtoType(Class<?> rawClass) {
        if (rawClass == null || Object.class.equals(rawClass)) {
            return false;
        }
        if (AjaxResult.class.isAssignableFrom(rawClass) || TableDataInfo.class.isAssignableFrom(rawClass)) {
            return false;
        }
        String name = rawClass.getName();
        return name.startsWith("com.szh.");
    }

    /**
     * 濞达綀娉曢弫?ModelConverters 闁汇垻鍠愰崹姘熼垾宕団偓椋庣磼閹惧鈧垶鏁嶉崼婵囧創閻庢稒顨嗛宀€鎷犵€涙ɑ顫栭柨娑橆檧缁辫鲸娼诲▎鎾虫濞ｅ洦绻勯弳鈧柛鎰嚀娴犲牏鈧稒顨嗛宀勬晬瀹€鍕級闁?Knife4j 4.5 闁革负鍔岄幖閿嬫償閺傚灝妫橀柡浣瑰閵嗗啯绋?     * 閻?AjaxResult.data 闁汇劌瀚粊鍨附?$ref 闂傚嫬绉舵鍥及閸撗佷粵濞?string闁?     */
    private static Schema<?> buildDtoSchemaViaModelConverter(Class<?> rawClass) {
        try {
            AnnotatedType at = new AnnotatedType(rawClass).resolveAsRef(false).jsonViewAnnotation(null);
            ResolvedSchema resolved = ModelConverters.getInstance().readAllAsResolvedSchema(at);
            if (resolved != null && resolved.schema != null) {
                return resolved.schema;
            }
        } catch (RuntimeException ignored) {
            // Fallback to hand-built schema.
        }
        return null;
    }

    private static Schema<?> buildObjectSchema(Class<?> rawClass, Set<Class<?>> visiting, HandlerMethod handlerMethod) {
        if (!visiting.add(rawClass)) {
            return new ObjectSchema().description(rawClass.getSimpleName());
        }
        ObjectSchema objectSchema = new ObjectSchema();
        io.swagger.v3.oas.annotations.media.Schema classSchema =
                rawClass.getAnnotation(io.swagger.v3.oas.annotations.media.Schema.class);
        if (classSchema != null && !classSchema.description().isEmpty()) {
            objectSchema.description(classSchema.description());
        } else {
            objectSchema.description(rawClass.getSimpleName());
        }
        for (Field field : getAllFields(rawClass)) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            Schema<?> fieldSchema = buildSchemaForType(ResolvableType.forField(field), visiting, handlerMethod);
            applyFieldSchemaAnnotation(field, fieldSchema);
            objectSchema.addProperty(field.getName(), fieldSchema);
        }
        visiting.remove(rawClass);
        return objectSchema;
    }

    private static List<Field> getAllFields(Class<?> rawClass) {
        List<Field> fields = new java.util.ArrayList<>();
        Class<?> current = rawClass;
        while (current != null && !Object.class.equals(current)) {
            fields.addAll(Arrays.asList(current.getDeclaredFields()));
            current = current.getSuperclass();
        }
        return fields;
    }

    private static void applyFieldSchemaAnnotation(Field field, Schema<?> fieldSchema) {
        io.swagger.v3.oas.annotations.media.Schema annotation =
                field.getAnnotation(io.swagger.v3.oas.annotations.media.Schema.class);
        if (annotation == null) {
            return;
        }
        if (!annotation.description().isEmpty()) {
            fieldSchema.description(annotation.description());
        }
        if (!annotation.example().isEmpty()) {
            fieldSchema.example(annotation.example());
        }
    }

    private static boolean isVoidType(ResolvableType type) {
        Class<?> rawClass = type.resolve();
        return rawClass == null || Void.class.equals(rawClass) || void.class.equals(rawClass);
    }

    /**
     * 闁兼眹鍎扮欢閿嬪緞濮橆厽娈?list 闁规亽鍎辫ぐ娑㈠礃濞嗘劕鐏囬柛妯煎枎椤劗鐚剧拠鑼偓?{@code TableDataInfo}闁挎稑鏈涵楣冨垂?T 濞戞挶鍨归妵鎴︽晬鐏炶棄鐏熷ù鐘查叄椤╃粯绋夐鍡╁剨闁告艾鐗婂顖涚閸撲焦鐣遍柛蹇嬪劚瀵剟骞掗妸锔界劷閻炴稑鐬肩悮顐﹀垂?     *闁挎稑鐗呯粭?RuoYi闁靛棗鏈悡锛勬嫚閵忕媭鍤犻悹鐐┾偓鑼憿闁告帗顨夐妴鍐礂閸愵亞顦遍柛姘灱鐞氼偊濡村鍥ㄧ暠闁诡垼鍨欢銉︾▔閳ь剟鎳涙潏鍓х闁?     */
    private static ResolvableType effectiveTableRowType(ResolvableType declaredRow, HandlerMethod handlerMethod) {
        if (isUsefulPayloadType(declaredRow)) {
            return declaredRow;
        }
        ResolvableType inferred = inferPayloadTypeFromHandlerParameters(handlerMethod);
        return inferred != ResolvableType.NONE ? inferred : declaredRow;
    }

    /**
     * 闁告鍠庨～?{@code AjaxResult} 闁哄啰濮电涵楣冨垂鐎ｎ偅顦ч柟鎭掑妽閺?{@code data}闁挎稒澶嘜ST/PUT 缂佹稑顦崯鎾诲箼瀹ュ嫮绋婇柡鍕尫妤犲洭鎮介悢娲诲殩閻庣數銆嬬槐婵囩閸涱収鍤?GET/HEAD 闁规亽鍔嶉弻鍥Υ?     */
    private static ResolvableType effectiveAjaxResultDataType(ResolvableType declaredData, HandlerMethod handlerMethod) {
        if (isUsefulPayloadType(declaredData)) {
            return declaredData;
        }
        if (!isSafeHttpMethodForAjaxResultInference(handlerMethod)) {
            return declaredData;
        }
        ResolvableType inferred = inferPayloadTypeFromHandlerParameters(handlerMethod);
        return inferred != ResolvableType.NONE ? inferred : declaredData;
    }

    private static boolean isSafeHttpMethodForAjaxResultInference(HandlerMethod handlerMethod) {
        RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(
                handlerMethod.getMethod(), RequestMapping.class);
        if (mapping == null) {
            return true;
        }
        RequestMethod[] methods = mapping.method();
        if (methods.length == 0) {
            return false;
        }
        for (RequestMethod m : methods) {
            if (m == RequestMethod.POST
                    || m == RequestMethod.PUT
                    || m == RequestMethod.PATCH
                    || m == RequestMethod.DELETE) {
                return false;
            }
        }
        return true;
    }

    private static boolean shouldEmitAjaxDataProperty(ResolvableType dataType) {
        if (isVoidType(dataType)) {
            return false;
        }
        return isUsefulPayloadType(dataType);
    }

    private static boolean isUsefulPayloadType(ResolvableType type) {
        if (type == null || type == ResolvableType.NONE) {
            return false;
        }
        Class<?> rawClass = type.resolve();
        if (rawClass == null || Void.class.equals(rawClass) || void.class.equals(rawClass)) {
            return false;
        }
        return !Object.class.equals(rawClass);
    }

    private static ResolvableType inferPayloadTypeFromHandlerParameters(HandlerMethod handlerMethod) {
        for (MethodParameter param : handlerMethod.getMethodParameters()) {
            Class<?> pt = param.getParameterType();
            if (isPayloadInferenceSource(pt)) {
                return ResolvableType.forClass(pt);
            }
        }
        return ResolvableType.NONE;
    }

    private static boolean isPayloadInferenceSource(Class<?> pt) {
        if (pt == null || pt.isPrimitive()) {
            return false;
        }
        if (!pt.getName().startsWith("com.szh.")) {
            return false;
        }
        if (jakarta.servlet.ServletRequest.class.isAssignableFrom(pt)
                || jakarta.servlet.ServletResponse.class.isAssignableFrom(pt)) {
            return false;
        }
        if (org.springframework.web.multipart.MultipartFile.class.isAssignableFrom(pt)) {
            return false;
        }
        String simple = pt.getSimpleName();
        if (simple.endsWith("QueryDTO")) {
            return false;
        }
        return true;
    }

    private static void applyJsonOkResponse(Operation operation, Schema<?> responseSchema) {
        if (operation.getResponses() == null) {
            operation.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses());
        }
        ApiResponse apiResponse = operation.getResponses().get("200");
        if (apiResponse == null) {
            apiResponse = new ApiResponse().description("\u64cd\u4f5c\u6210\u529f");
            operation.getResponses().addApiResponse("200", apiResponse);
        }
        apiResponse.content(new io.swagger.v3.oas.models.media.Content()
                .addMediaType(org.springframework.http.MediaType.APPLICATION_JSON_VALUE,
                        new io.swagger.v3.oas.models.media.MediaType().schema(responseSchema)));
    }

    private static boolean isAuthExcluded(String path) {
        return GLOBAL_AUTH_EXCLUDED_PATH_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private static HandlerMethod resolveHandlerMethod(
            RequestMappingHandlerMapping handlerMapping,
            String openApiPath,
            RequestMethod requestMethod) {
        if (handlerMapping == null || openApiPath == null || requestMethod == null) {
            return null;
        }
        String normalized = normalizeUrlPath(openApiPath);
        PathContainer pathContainer = PathContainer.parsePath(normalized);

        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = entry.getKey();
            if (info == null) {
                continue;
            }
            Set<RequestMethod> mappingMethods = info.getMethodsCondition().getMethods();
            if (!mappingMethods.isEmpty() && !mappingMethods.contains(requestMethod)) {
                continue;
            }
            PathPatternsRequestCondition ppc = info.getPathPatternsCondition();
            if (ppc != null) {
                for (PathPattern pattern : ppc.getPatterns()) {
                    if (pattern.matches(pathContainer)) {
                        return entry.getValue();
                    }
                }
            }
            PatternsRequestCondition prc = info.getPatternsCondition();
            if (prc != null) {
                AntPathMatcher matcher = new AntPathMatcher();
                for (String pat : prc.getPatterns()) {
                    if (matcher.match(pat, normalized)) {
                        return entry.getValue();
                    }
                }
            }
        }
        return null;
    }

    private static String normalizeUrlPath(String path) {
        if (path == null || path.isEmpty()) {
            return "/";
        }
        String p = path;
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        while (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }

    private static RequestMethod toSpringRequestMethod(PathItem.HttpMethod httpMethod) {
        if (httpMethod == null) {
            return null;
        }
        try {
            return RequestMethod.valueOf(httpMethod.name());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * 婵烇綀顕ф慨鐐哄箺濡娲ｅǎ鍥ｅ墲娴?     */
    public Info apiInfo() {
        return new Info()
                .title(platformConfig.getSwaggerTitle())
                .description(platformConfig.getSwaggerDescription())
                .contact(new Contact().name(platformConfig.getName()))
                .version(platformConfig.getVersion());
    }

    /**
     * 閻?{@link #registerAjaxResultLinkedHashMapModelConverterFirst()}闁?     */
    private enum AjaxResultLinkedHashMapModelConverter implements ModelConverter {
        INSTANCE;

        @Override
        public Schema<?> resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
            Type t = type.getType();
            Class<?> raw = resolveRawClass(t);
            if (raw == null || !AjaxResult.class.isAssignableFrom(raw)) {
                if (chain.hasNext()) {
                    return chain.next().resolve(type, context, chain);
                }
                return null;
            }
            Type dataSlot = extractDataTypeArgument(t);
            Type dataResolved = isVoidDataSlot(dataSlot) ? null : normalizeDataType(dataSlot);
            return buildAjaxResultSchema(type, context, dataResolved);
        }

        private static Schema<?> buildAjaxResultSchema(
                AnnotatedType parent, ModelConverterContext context, Type dataTypeOrNull) {
            ObjectSchema schema = new ObjectSchema();
            schema.description("\u64cd\u4f5c\u6d88\u606f\u63d0\u9192");
            schema.addProperty(AjaxResult.CODE_TAG,
                    new IntegerSchema().description("\u72b6\u6001\u7801").example(200));
            schema.addProperty(AjaxResult.MSG_TAG,
                    new StringSchema().description("\u8fd4\u56de\u5185\u5bb9").example("\u64cd\u4f5c\u6210\u529f"));
            if (dataTypeOrNull != null) {
                AnnotatedType nested = new AnnotatedType(dataTypeOrNull)
                        .resolveAsRef(parent.isResolveAsRef())
                        .jsonViewAnnotation(parent.getJsonViewAnnotation())
                        .ctxAnnotations(parent.getCtxAnnotations());
                Schema<?> dataSchema = context.resolve(nested);
                if (dataSchema != null) {
                    schema.addProperty(AjaxResult.DATA_TAG, dataSchema.description("\u6570\u636e\u5bf9\u8c61"));
                }
            }
            return schema;
        }

        private static Class<?> resolveRawClass(Type t) {
            if (t instanceof Class<?>) {
                return (Class<?>) t;
            }
            if (t instanceof ParameterizedType pt) {
                return resolveRawClass(pt.getRawType());
            }
            return null;
        }

        private static Type extractDataTypeArgument(Type t) {
            if (t instanceof ParameterizedType pt) {
                Type[] args = pt.getActualTypeArguments();
                if (args.length > 0) {
                    return args[0];
                }
            }
            return Object.class;
        }

        private static Type normalizeDataType(Type type) {
            if (type == null) {
                return Object.class;
            }
            if (type instanceof WildcardType wt) {
                Type[] upper = wt.getUpperBounds();
                if (upper.length > 0 && upper[0] != Object.class) {
                    return normalizeDataType(upper[0]);
                }
                return Object.class;
            }
            if (type instanceof TypeVariable<?> tv) {
                Type[] bounds = tv.getBounds();
                if (bounds.length > 0) {
                    return normalizeDataType(bounds[0]);
                }
                return Object.class;
            }
            return type;
        }

        private static boolean isVoidDataSlot(Type t) {
            if (t == null) {
                return true;
            }
            if (t == Void.class || t == void.class) {
                return true;
            }
            return false;
        }
    }
}


package org.ikigaidigital.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.ikigaidigital.responses.ProblemResponse;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@RegisterReflectionForBinding(ProblemResponse.class)
@ImportRuntimeHints(OpenApiConfiguration.JacksonMixinHints.class)
@OpenAPIDefinition(info = @Info(title = "Time Deposit API", version = "1.0",
        description = "The Problem schema lists every error code."), servers = @Server(url = "/"))
public class OpenApiConfiguration implements WebMvcConfigurer {

    private final boolean documentationServed;

    OpenApiConfiguration(@Value("${time-deposits.api-documentation:false}") boolean documentationServed) {
        this.documentationServed = documentationServed;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        if (!documentationServed) {
            registry.addInterceptor(new HiddenDocumentation())
                    .addPathPatterns("/v3/api-docs/**", "/v3/api-docs.yaml", "/swagger-ui.html", "/swagger-ui/**");
        }
    }

    private static final class HiddenDocumentation implements HandlerInterceptor {

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                throws NoResourceFoundException {
            throw new NoResourceFoundException(HttpMethod.valueOf(request.getMethod()), request.getRequestURI(),
                    request.getRequestURI());
        }
    }

    static final class JacksonMixinHints implements RuntimeHintsRegistrar {

        private static final List<String> MIXIN_PACKAGES = List.of("io.swagger.v3.core.jackson.mixin",
                "org.springdoc.core.mixins");

        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(classLoader);
            for (String mixinPackage : MIXIN_PACKAGES) {
                try {
                    for (Resource mixin : resolver.getResources("classpath*:" + mixinPackage.replace('.', '/') + "/*.class")) {
                        String className = mixinPackage + "." + mixin.getFilename().replace(".class", "");
                        hints.reflection().registerType(TypeReference.of(className), MemberCategory.ACCESS_DECLARED_FIELDS,
                                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS, MemberCategory.INVOKE_DECLARED_METHODS);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
    }
}

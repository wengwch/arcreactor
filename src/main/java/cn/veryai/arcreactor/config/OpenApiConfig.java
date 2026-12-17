package cn.veryai.arcreactor.config;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import cn.veryai.arcreactor.service.EnvironmentProfileService;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.annotation.CurrentSecurityContext;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

  @Bean
  OpenAPI arcreactorOpenApi() {
    // Spring Security supplies the current user for user-facing operations.
    SpringDocUtils.getConfig().addAnnotationsToIgnore(CurrentSecurityContext.class);
    SpringDocUtils.getConfig().replaceWithSchema(RentalPlan.Unit.class,
        new StringSchema()._enum(RentalPlan.Unit.PURCHASABLE.stream().map(Enum::name).toList()));
    return new OpenAPI()
        .info(new Info()
            .title("Arcreactor API")
            .version("v1")
            .description("api 为用户接口。iapi 为内部服务接口，目标用户 ID 通过接口参数传入。"));
  }

  @Bean
  GlobalOpenApiCustomizer apiAuthenticationDocumentation(EnvironmentProfileService environmentProfileService) {
    boolean local = environmentProfileService.isLocalProfile();
    SecurityScheme userScheme = local
        ? new SecurityScheme()
            .type(SecurityScheme.Type.APIKEY)
            .in(SecurityScheme.In.HEADER)
            .name("X-TEST-USERID")
            .description("仅用于 local 环境，填写测试用户 ID，长度不超过 255 字符。")
        : bearerScheme("填写用户的 JWT access token。");
    SecurityScheme serviceScheme = bearerScheme("填写服务客户端通过 client_credentials 获取的 access token。");

    return openApi -> {
      documentAuthentication(openApi, "/api/", local ? "testUserId" : "bearerAuth", userScheme,
          local ? "缺少有效的 X-TEST-USERID" : "缺少有效的 Bearer JWT");
      if (!local) {
        documentAuthentication(openApi, "/iapi/", "serviceBearer", serviceScheme, "缺少有效的 Bearer JWT");
      }
    };
  }

  private static SecurityScheme bearerScheme(String description) {
    return new SecurityScheme()
        .type(SecurityScheme.Type.HTTP)
        .scheme("bearer")
        .bearerFormat("JWT")
        .description(description);
  }

  private static void documentAuthentication(OpenAPI openApi, String prefix, String schemeName,
      SecurityScheme scheme, String unauthorizedDescription) {
    if (openApi.getPaths() == null
        || openApi.getPaths().keySet().stream().noneMatch(path -> path.startsWith(prefix))) {
      return;
    }
    if (openApi.getComponents() == null) {
      openApi.setComponents(new Components());
    }
    openApi.getComponents().addSecuritySchemes(schemeName, scheme);
    openApi.getPaths().forEach((path, pathItem) -> {
      if (!path.startsWith(prefix)) {
        return;
      }
      pathItem.readOperationsMap().forEach((method, operation) -> {
        if (SecurityConfig.isPublicApiOperation(path, HttpMethod.valueOf(method.name()))) {
          return;
        }
        if (operation.getSecurity() == null) {
          operation.addSecurityItem(new SecurityRequirement().addList(schemeName));
        }
        if (operation.getResponses() != null) {
          operation.getResponses().putIfAbsent("401", new ApiResponse().description(unauthorizedDescription));
        }
      });
    });
  }
}

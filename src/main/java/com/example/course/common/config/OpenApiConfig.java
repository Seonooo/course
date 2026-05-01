package com.example.course.common.config;

import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;

import com.example.course.common.auth.LoginUser;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration
public class OpenApiConfig {

  private static final String SECURITY_SCHEME_NAME = "X-User-Id";

  @Bean
  public OpenAPI courseOpenApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("강의 플랫폼 API")
                .description(
                    "MVP 평가 과제. 상세 명세(SoT)는 docs/api-spec.md를 참조하세요. "
                        + "Swagger UI는 라이브 테스트 surface로만 제공됩니다.")
                .version("1.0.0"))
        .components(
            new Components()
                .addSecuritySchemes(
                    SECURITY_SCHEME_NAME,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name(SECURITY_SCHEME_NAME)
                        .description(
                            "간이 인증용 사용자 식별 헤더 (운영 금지). "
                                + "회원가입(POST /api/users) 응답의 id를 입력하세요.")));
  }

  /**
   * {@link LoginUser} 파라미터를 가진 핸들러에만 X-User-Id SecurityRequirement를 자동 부착한다. 컨트롤러에 별도 어노테이션을 달지 않아도
   * 인증이 필요한 메서드에만 자물쇠가 표시되고 Authorize 값이 자동 첨부된다.
   */
  @Bean
  public OperationCustomizer loginUserSecurityRequirementCustomizer() {
    return (operation, handlerMethod) -> {
      for (MethodParameter param : handlerMethod.getMethodParameters()) {
        if (param.hasParameterAnnotation(LoginUser.class)) {
          operation.addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME));
          break;
        }
      }
      return operation;
    };
  }
}

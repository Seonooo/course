package com.example.course.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

@Configuration
public class OpenApiConfig {

  @Bean
  public OpenAPI courseOpenApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("강의 플랫폼 API")
                .description(
                    "MVP 평가 과제. 상세 명세(SoT)는 docs/api-spec.md를 참조하세요. "
                        + "Swagger UI는 라이브 테스트 surface로만 제공됩니다.")
                .version("1.0.0"));
  }
}

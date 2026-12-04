# Imagem da API (KAN-34). O .jar é gerado antes, fora do Docker (`./mvnw package`): ele não depende da
# arquitetura, então o build arm64 (VM Oracle) não precisa compilar nada emulado.
#   ./mvnw -B -ntp -DskipTests package && docker build -t bruzfin-api services/api
FROM eclipse-temurin:25-jre-noble AS layers
WORKDIR /build
COPY target/bruzfin-api-*.jar app.jar
# Camadas do Spring Boot: dependências mudam pouco e ficam em cache entre versões.
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:25-jre-noble
RUN groupadd --system bruzfin && useradd --system --gid bruzfin --no-create-home bruzfin
WORKDIR /app
COPY --from=layers /build/extracted/dependencies/ ./
COPY --from=layers /build/extracted/spring-boot-loader/ ./
COPY --from=layers /build/extracted/snapshot-dependencies/ ./
COPY --from=layers /build/extracted/application/ ./
USER bruzfin
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
# A imagem não tem curl: o healthcheck usa o /dev/tcp do bash.
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080 && printf "GET /actuator/health/readiness HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n" >&3 && grep -q "\"status\":\"UP\"" <&3'
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]

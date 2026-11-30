# Imagem do back-end para produção (deploy/compose.yml). Os testes rodam antes, no job "test" do CI,
# então aqui o build pula os testes.
#
#   docker build -t wannawatch-api backend

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
# Dependências numa camada própria: só baixam de novo quando o pom muda. O ~/.m2 (Maven do wrapper +
# dependências) fica dentro da camada, sem --mount=type=cache: o cache do GitHub (type=gha) guarda as
# camadas mas não os cache mounts, e aí o package achava o ~/.m2 vazio e baixava tudo de novo.
COPY mvnw pom.xml ./
COPY .mvn .mvn
# O download pelo wrapper falha de vez em quando no CI: uma segunda tentativa resolve.
RUN ./mvnw -q -B dependency:go-offline \
    || (sleep 10 && ./mvnw -q -B dependency:go-offline)
COPY src src
RUN (./mvnw -q -B package -DskipTests || (sleep 10 && ./mvnw -q -B package -DskipTests)) \
    && mv target/wannawatch-*.jar /app.jar \
    && java -Djarmode=tools -jar /app.jar extract --layers --launcher --destination /extracted

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
USER app
ENV BACKEND_PORT=8081 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8081
HEALTHCHECK --interval=30s --timeout=5s --start-period=120s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8081/actuator/health || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]

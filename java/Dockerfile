FROM ghcr.io/graalvm/native-image-community:25i6-25.0.5.1-ol9@sha256:7d303a2e4e267a65d26bb1f5df5ea647ce24f158b4ec2f908a661928b6764e3a AS build
RUN microdnf install -y unzip && microdnf clean all
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -Pnative -DskipTests package

FROM debian:trixie-slim@sha256:8aa5a7bf5a1955bddbe7d74fcdd0b91ab30e74362a8b73af672b0481b35b44a0
COPY --from=build /build/target/time-deposit-kata /app/time-deposit-kata
USER 65532
EXPOSE 8080 8081
HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=3 \
    CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/8081 && printf 'GET /actuator/health/readiness HTTP/1.0\\r\\n\\r\\n' >&3 && grep -q '\"UP\"' <&3"]
ENTRYPOINT ["/app/time-deposit-kata"]

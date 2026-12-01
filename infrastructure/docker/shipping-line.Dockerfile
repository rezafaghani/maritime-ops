FROM docker.io/library/eclipse-temurin:25.0.5_8-jdk AS build
WORKDIR /workspace
COPY backend/ backend/
COPY contracts/openapi/ contracts/openapi/
RUN backend/mvnw -B -f backend/pom.xml -pl services/shipping-line-service package -DskipTests

FROM docker.io/library/eclipse-temurin:25.0.5_8-jre
LABEL org.opencontainers.image.title="MaritimeOps Shipping Line Service" \
      org.opencontainers.image.licenses="Apache-2.0"
WORKDIR /app
RUN mkdir logs && touch logs/.keep && chown -R 10001:10001 logs
COPY --from=build /workspace/backend/services/shipping-line-service/target/shipping-line-service-0.1.0-SNAPSHOT.jar /app/service.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/service.jar"]

# syntax=docker/dockerfile:1

# ---- Stage 1: build the Vite React 19 ops console -------------------------
FROM node:22-alpine AS frontend-build
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# ---- Stage 2: build the Spring Boot platform-api jar with the SPA bundled --
FROM maven:3.9-eclipse-temurin-21 AS backend-build
WORKDIR /workspace
# Resolve dependencies in a cached layer before copying sources.
COPY backend/pom.xml backend/pom.xml
COPY backend/batch-jobs/pom.xml backend/batch-jobs/pom.xml
COPY backend/batch-runner/pom.xml backend/batch-runner/pom.xml
COPY backend/platform-api/pom.xml backend/platform-api/pom.xml
RUN mvn -q -f backend/pom.xml -pl platform-api -am dependency:go-offline
COPY backend backend
COPY data/samples data/samples
COPY --from=frontend-build /frontend/dist/ backend/platform-api/src/main/resources/static/
RUN mvn -q -f backend/pom.xml -pl platform-api -am -DskipTests package

# ---- Stage 3: runtime ------------------------------------------------------
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --create-home --home-dir /app app
COPY --from=backend-build /workspace/backend/platform-api/target/platform-api-1.0.0.jar /app/app.jar
USER app
ENV PORT=8080
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=30s --retries=6 \
  CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]

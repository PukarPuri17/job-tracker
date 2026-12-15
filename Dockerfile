# One image for the whole app: the React build is served by Spring Boot from the same origin,
# so cookies and CSRF work exactly as in development and no CORS setup is needed.

# 1) Build the front end
FROM node:24-alpine AS frontend
WORKDIR /build
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# 2) Build the back end with the front end bundled as static files
FROM eclipse-temurin:21-jdk AS backend
WORKDIR /build
COPY backend/.mvn/ .mvn/
COPY backend/mvnw backend/pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY backend/src/ src/
COPY --from=frontend /build/dist/ src/main/resources/static/
RUN ./mvnw -B -q package -DskipTests

# 3) Small runtime image, running as a non-root user
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 app
WORKDIR /app
COPY --from=backend /build/target/*.jar app.jar
USER app
# 60%, not 75%: the embedding model (ONNX Runtime) uses native memory outside the Java heap
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

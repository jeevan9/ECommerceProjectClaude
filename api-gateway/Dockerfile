# ===== API Gateway Dockerfile =====
FROM eclipse-temurin:17-jre-alpine AS base
LABEL maintainer="ecommerce-team"

# Create non-root user for security
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

WORKDIR /app

# Copy the fat JAR (built by Spring Boot Maven Plugin)
COPY target/api-gateway-1.0.0.jar app.jar

# Change ownership
RUN chown -R appuser:appgroup /app

# Switch to non-root user
USER appuser

# Expose gateway port (single entry point for all clients)
EXPOSE 8080

# JVM tuning for containers:
# -XX:+UseContainerSupport: respect Docker memory limits
# -XX:MaxRAMPercentage=75: use 75% of container memory for heap
# -XX:+UseG1GC: low-latency GC — important for a gateway
ENTRYPOINT ["java", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-XX:+UseG1GC", \
  "-XX:+HeapDumpOnOutOfMemoryError", \
  "-XX:HeapDumpPath=/app/dumps/", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-Dspring.profiles.active=docker", \
  "-jar", "app.jar"]

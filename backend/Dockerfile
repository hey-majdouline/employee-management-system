# syntax=docker/dockerfile:1

# ---------- Étape 1 : build Maven ----------
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /workspace

# Cache des dépendances
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package

# ---------- Étape 2 : image d'exécution JRE ----------
FROM eclipse-temurin:25-jre
WORKDIR /app

# Utilisateur non-root
RUN useradd --system --uid 10001 --create-home ems \
    && mkdir -p /app/data/storage /app/logs \
    && chown -R ems:ems /app

COPY --from=build /workspace/target/ems-backend-1.0.0.jar /app/app.jar

USER ems
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Duser.timezone=UTC"

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=5 \
    CMD ["sh", "-c", "wget -qO- http://localhost:8080/actuator/health | grep -q '\"status\":\"UP\"' || exit 1"]

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]

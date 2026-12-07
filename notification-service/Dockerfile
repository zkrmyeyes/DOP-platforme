# Build : docker build -f notification-service/Dockerfile -t dop/notification-service .   (depuis la racine)

# ---------- Étape 1 : compilation ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY . .
RUN --mount=type=cache,target=/root/.m2,id=m2,sharing=locked mvn -B -ntp -Dmaven.wagon.http.retryHandler.count=5 -pl notification-service -am package -DskipTests

# ---------- Étape 2 : image finale ----------
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build /build/notification-service/target/notification-service-*.jar app.jar
USER 10001
EXPOSE 8087
ENTRYPOINT ["java","-jar","/app/app.jar"]

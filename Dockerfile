FROM node:22-alpine AS web
WORKDIR /web
COPY web/package*.json ./
RUN npm ci
COPY web/ .
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS api
WORKDIR /api
COPY api/ .
COPY --from=web /web/dist src/main/resources/static
RUN mvn -B package

FROM eclipse-temurin:21-jre
COPY --chmod=644 --from=api /api/target/addressbook-*.jar /app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app.jar"]

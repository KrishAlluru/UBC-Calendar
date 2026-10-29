# Stage 1: build the Vue app into web/dist
FROM node:26-alpine AS web
WORKDIR /web
COPY web/package.json web/package-lock.json ./
RUN npm ci
COPY web/ ./
RUN npm run build

# Stage 2: build the Javalin server with the Vue app as its static files
FROM eclipse-temurin:25-jdk AS server
WORKDIR /app
COPY gradlew settings.gradle.kts ./
COPY gradle/ gradle/
COPY server/ server/
COPY --from=web /web/dist/ server/src/main/resources/public/
RUN ./gradlew :server:installDist --no-daemon

# Stage 3: small runtime image
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=server /app/server/build/install/server/ ./
ENV PORT=7070
EXPOSE 7070
CMD ["bin/server"]

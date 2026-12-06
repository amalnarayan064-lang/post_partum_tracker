FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /app
COPY src ./src
RUN mkdir -p out && find src -name "*.java" > sources.txt && javac -d out @sources.txt

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=build /app/out ./out
COPY web ./web
RUN mkdir -p data
ENV HOST=0.0.0.0
ENV PORT=8080
EXPOSE 8080
CMD ["java", "-cp", "out", "com.bloomcare.Main"]

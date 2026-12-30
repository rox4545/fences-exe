FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY src src
RUN javac -encoding UTF-8 -d out src/*.java

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/out out
COPY web web
USER 1000
CMD ["java", "-XX:MaxRAMPercentage=70", "-cp", "out", "Server"]

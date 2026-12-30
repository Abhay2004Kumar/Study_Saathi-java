FROM eclipse-temurin:21-jre
WORKDIR /app
RUN mkdir -p /app/uploads && chown 10001:10001 /app/uploads
COPY --chown=10001:10001 target/backend-java-1.0.0.jar /app/backend.jar
USER 10001:10001
EXPOSE 3000
ENTRYPOINT ["java","-jar","/app/backend.jar"]

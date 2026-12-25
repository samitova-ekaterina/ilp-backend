# Two stages: the first one splits the application file into the layers of Spring Boot, the final image holds only Java and those layers.
FROM eclipse-temurin:25-jre AS layers
WORKDIR /layers
# The file that ./gradlew bootJar leaves in build/libs; the plain file next to it has no libraries and cannot be started.
COPY build/libs/ libs/
RUN cp "$(ls libs/*.jar | grep -v plain)" application.jar \
    && java -Djarmode=tools -jar application.jar extract --layers --destination extracted

FROM eclipse-temurin:25-jre
# Not root: whoever breaks in through the application gets the rights of an ordinary user only.
RUN useradd --system --create-home ilp
USER ilp
WORKDIR /home/ilp
# The folders of the uploaded files and of the log. A new volume takes its owner from here; without the folder it would belong to root.
RUN mkdir files logs
ENV ILP_STORAGE_FOLDER=/home/ilp/files
# The libraries change rarely and come first; the code of the application changes with every commit and comes last.
COPY --from=layers /layers/extracted/dependencies/ ./
COPY --from=layers /layers/extracted/spring-boot-loader/ ./
COPY --from=layers /layers/extracted/snapshot-dependencies/ ./
COPY --from=layers /layers/extracted/application/ ./
# The memory of the container is small and fixed, so Java is told which share of it the heap may take.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "application.jar"]

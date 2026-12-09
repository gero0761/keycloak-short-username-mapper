# Kleines Image nur mit der Plugin-Jar. Wird als Init-Container im Keycloak-Pod genutzt:
# kopiert /plugins/*.jar nach /providers (emptyDir, im Keycloak-Container unter /opt/keycloak/providers eingehängt).
# Keycloak selbst läuft weiter mit dem offiziellen Image.
FROM docker.io/library/maven:3-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package

FROM docker.io/library/busybox:stable
COPY --from=build /src/target/hbbk-keycloak-extensions.jar /plugins/hbbk-keycloak-extensions.jar
USER 65534
CMD ["sh", "-c", "cp /plugins/*.jar /providers/ && ls -l /providers"]

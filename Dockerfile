FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN for i in 1 2 3 4 5 6; do mvn -q -B org.apache.maven.plugins:maven-dependency-plugin:3.8.1:go-offline && exit 0; sleep $((i * 15)); done; exit 1
COPY src src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:21-jre
# Schriften mit den Laufweiten von Times New Roman/Arial: Die helden.jar setzt den Heldenbogen in diesen Maßen.
# Ohne sie nimmt Java DejaVu (breiter) und Beschriftungen überlappen die Werte.
RUN apt-get update && apt-get install -y --no-install-recommends fonts-liberation tigervnc-standalone-server openbox novnc procps libxtst6 libxi6 libxrender1 libxext6 tini && rm -rf /var/lib/apt/lists/*
COPY fonts.conf /etc/fonts/local.conf
ENV LANG=C.UTF-8 LC_ALL=C.UTF-8 DATA_DIR=/data MEISTER_PORT=8080 SPIELER_PORT=8081 TZ=Europe/Vienna
COPY --from=build /src/target/heldenhort.jar /app/heldenhort.jar
EXPOSE 8080 8081
VOLUME /data
ENV PUID=99 PGID=100 UMASK=0002
COPY --chmod=755 docker-entrypoint.sh /app/docker-entrypoint.sh
COPY --chmod=755 erschaffer.sh /app/erschaffer.sh
# Startet als root, setzt die Rechte der eigenen Ordner und läuft dann als PUID:PGID.
# user.home liegt im Volume, damit die Einstellungen der helden.jar Updates überleben.
ENTRYPOINT ["tini", "--", "/app/docker-entrypoint.sh"]

# Planificatorul de sarcini intr-un container (continuarea lucrarii de laborator nr. 7).
#
#   docker build -t planificator:1.0 .
#   Interfata grafica in browser (http://localhost:6090):
#       docker run --rm -p 6090:6080 -v planificator-date:/data planificator:1.0
#   (portul 6080 al calculatorului e ocupat de containerul din Lab 7, de aceea 6090)
#   Fara interfata, jurnalul in consola:
#       docker run --rm -e MOD=consola -v planificator-date:/data planificator:1.0

# ---------- Etapa 1: compilarea ----------
FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /src
COPY src ./src
RUN javac --release 21 -encoding UTF-8 -d /out src/planificator/*.java

# ---------- Etapa 2: imaginea finala (fara compilator) ----------
FROM alpine:3.23
# Imaginile eclipse-temurin pentru Alpine sunt "headless": nu contin libawt_xawt.so, biblioteca
# cu care Swing deseneaza ferestre, iar aplicatia ar cadea cu HeadlessException. De aceea, ca in
# Lab 7, mediul de rulare este pachetul openjdk25-jre din Alpine, care are suport grafic.
# Pe langa el: ecran virtual (Xvfb) + server VNC + noVNC (VNC in browser) + fonturi.
RUN apk add --no-cache openjdk25-jre xvfb x11vnc novnc websockify font-dejavu tzdata \
 && printf '<meta http-equiv="refresh" content="0; url=vnc.html?autoconnect=true&resize=scale">' \
    > /usr/share/novnc/index.html
COPY --from=build /out /app
COPY docker/start.sh /start.sh
RUN sed -i 's/\r$//' /start.sh

# Jurnalul, iesirile proceselor si lista sarcinilor raman in volum dupa oprirea containerului.
# Containerul ar folosi ora UTC; TZ se poate schimba la pornire: docker run -e TZ=America/New_York ...
ENV PLANIFICATOR_DATE=/data DISPLAY=:0 MOD=grafic TZ=Europe/Chisinau
VOLUME /data
WORKDIR /data
EXPOSE 6080
CMD ["sh", "/start.sh"]

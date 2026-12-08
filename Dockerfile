# Planificatorul de sarcini intr-un container (continuarea lucrarii de laborator nr. 7).
#
#   docker build -t planificator:1.0 .
#   Interfata grafica in browser (http://localhost:6080):
#       docker run --rm -p 6080:6080 -v planificator-date:/data planificator:1.0
#   Fara interfata, jurnalul in consola:
#       docker run --rm -e MOD=consola -v planificator-date:/data planificator:1.0

# ---------- Etapa 1: compilarea ----------
FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /src
COPY src ./src
RUN javac -encoding UTF-8 -d /out src/planificator/*.java

# ---------- Etapa 2: imaginea finala (fara compilator) ----------
FROM eclipse-temurin:25-jre-alpine
# Ecran virtual (Xvfb) + server VNC + noVNC (VNC in browser) + fonturi
RUN apk add --no-cache xvfb x11vnc novnc websockify font-dejavu \
 && printf '<meta http-equiv="refresh" content="0; url=vnc.html?autoconnect=true&resize=scale">' \
    > /usr/share/novnc/index.html
COPY --from=build /out /app
COPY docker/start.sh /start.sh
RUN sed -i 's/\r$//' /start.sh

# Jurnalul, iesirile proceselor si lista sarcinilor raman in volum dupa oprirea containerului.
ENV PLANIFICATOR_DATE=/data DISPLAY=:0 MOD=grafic
VOLUME /data
WORKDIR /data
EXPOSE 6080
CMD ["sh", "/start.sh"]

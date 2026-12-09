#!/bin/sh
# Modul consola: fara ecran, jurnalul apare in "docker logs".
if [ "$MOD" = "consola" ]; then
    exec java -cp /app planificator.Main --consola
fi

# Modul grafic, ca in lucrarea nr. 7:
# 1. ecran virtual (containerul nu are monitor)
Xvfb :0 -screen 0 1280x800x24 &
# asteptam pana cand ecranul virtual e gata (apare fisierul socket-ului X)
for i in 1 2 3 4 5 6 7 8 9 10; do [ -e /tmp/.X11-unix/X0 ] && break; sleep 0.5; done
# 2. server VNC care transmite imaginea ecranului virtual
x11vnc -display :0 -forever -shared -nopw -quiet &
# 3. noVNC: ecranul devine o pagina web pe portul 6080
websockify --web /usr/share/novnc 6080 localhost:5900 &
# 4. aplicatia; exec o face procesul principal, ca sa primeasca semnalul de la "docker stop"
exec java -cp /app planificator.Main --gui

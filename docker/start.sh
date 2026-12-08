#!/bin/sh
# Modul consolă: fără ecran, jurnalul apare în „docker logs”.
if [ "$MOD" = "consola" ]; then
    exec java -cp /app planificator.Main --consola
fi

# Modul grafic, ca în lucrarea nr. 7:
# 1. ecran virtual (containerul nu are monitor)
Xvfb :0 -screen 0 1280x800x24 &
sleep 1
# 2. server VNC care transmite imaginea ecranului virtual
x11vnc -display :0 -forever -shared -nopw -quiet &
# 3. noVNC: ecranul devine o pagină web pe portul 6080
websockify --web /usr/share/novnc 6080 localhost:5900 &
# 4. aplicația; exec o face procesul principal, ca să primească semnalul de la „docker stop”
exec java -cp /app planificator.Main --gui

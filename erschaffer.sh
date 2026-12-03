#!/bin/bash
# Root-Helfer für den Erschaffungsdialog der helden.jar: je Konto ein eigener Benutzer (60000+id), X-Server nur über Unix-Socket.
# Befehle kommen über die FIFO /run/heldenhort/cmd: „start <konto>“ / „stop <konto>“.
PGID="${PGID:-100}"
L=/run/heldenhort
mkdir -p $L /tmp/.X11-unix "$DATA_DIR/erschaffer"
chmod 1777 /tmp/.X11-unix
chown root:"$PGID" "$DATA_DIR/erschaffer"; chmod 711 "$DATA_DIR/erschaffer"
# Der Dialog hat Dateiauswahlen: fremde Benutzer dürfen nicht in die Daten schauen (nobody:users weiterhin)
for d in db helden home jar regeln; do [ -d "$DATA_DIR/$d" ] && chmod o-rwx "$DATA_DIR/$d"; done
find "$DATA_DIR" -maxdepth 1 -type f -exec chmod o-rwx {} + 2>/dev/null
chown root:"$PGID" $L; chmod 755 $L
# Reste vom letzten Lauf (Container neu gestartet statt neu angelegt): sonst gelten alte Sitzungen als offen
rm -f -- "${L:?}"/*/vnc /tmp/.X[0-9]*-lock /tmp/.X11-unix/X*
rm -f -- "${L:?}/cmd"; mkfifo $L/cmd; chown root:"$PGID" $L/cmd; chmod 660 $L/cmd

sitzung() { # läuft als eigener Hintergrundprozess, endet mit dem Dialog
  id=$1; uid=$((60000 + id)); h="$DATA_DIR/erschaffer/$id"
  mkdir -p "$h" $L/$id; chown -R $uid:"$PGID" "$h" $L/$id; chmod 2770 "$h"; chmod 2770 $L/$id
  rm -f -- "${L:?}/${id:?}/vnc"
  install -m 644 "$DATA_DIR/jar/helden.jar" $L/helden.jar
  # Gruppe PGID: nur Socket und eigener Ordner; helden/db/… sind für die Gruppe lesbar, darum eigene Gruppe für den Prozess
  als=(setpriv --reuid=$uid --regid=$uid --clear-groups --no-new-privs env -i "PATH=$PATH" "HOME=$h" LANG=C.UTF-8 LC_ALL=C.UTF-8 "TZ=$TZ" DISPLAY=:$id)
  cd "$h"
  umask 0007
  "${als[@]}" Xvnc :$id -geometry 1280x800 -depth 24 -SecurityTypes None -rfbport -1 -rfbunixpath $L/$id/vnc -rfbunixmode 0660 -nolisten tcp -AlwaysShared -desktop Heldenerschaffung >$L/$id/x.log 2>&1 &
  x=$!
  for i in $(seq 100); do [ -S $L/$id/vnc ] && break; sleep 0.1; done
  "${als[@]}" openbox >/dev/null 2>&1 &
  "${als[@]}" java -Xmx512m -Djava.awt.headless=false -Duser.home="$h" -cp /app/heldenhort.jar heldenhort.Erschaffer $L/helden.jar "$h" 2>&1 | sed -u "s/^/Erschaffer $id: /"
  kill $x 2>/dev/null
  pkill -KILL -u $uid 2>/dev/null
  rm -f -- "${L:?}/${id:?}/vnc" "/tmp/.X${id:?}-lock" "/tmp/.X11-unix/X${id:?}"
  wait
}

while true; do
  while read -r wort id; do
    case "$id" in ''|*[!0-9]*) continue;; esac
    case "$wort" in
      start) [ -S $L/$id/vnc ] || sitzung "$id" & ;;
      stop) pkill -TERM -u $((60000 + id)) java 2>/dev/null ;;
    esac
  done < $L/cmd
done

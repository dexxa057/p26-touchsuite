#!/system/bin/sh
# À exécuter sur le P26 via Shizuku (rish / aShell / Termux-Shizuku) après un redémarrage du téléphone
# sans avoir besoin de brancher un câble USB ni de rooter avec Magisk !
chmod 755 /data/local/tmp/p26-touchd
/data/local/tmp/p26-touchd --daemon
cat /data/local/tmp/p26_touchd.log

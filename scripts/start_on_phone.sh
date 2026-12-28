#!/system/bin/sh
# Dépannage manuel pour les anciennes versions. La v3.7.8 intègre Shizuku.
if pidof p26-touchd >/dev/null; then exit 0; fi
chmod 755 /data/local/tmp/p26-touchd || exit 1
/data/local/tmp/p26-touchd --daemon --no-replace || exit 1
cat /data/local/tmp/p26_touchd.log

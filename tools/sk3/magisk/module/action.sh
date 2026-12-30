#!/system/bin/sh
# Magisk's Action button on the module: back to the version used before this one. The way back when
# Neon Home itself can't be reached (Settings > System > Earlier versions is the ordinary one);
# pressed again it returns to the version just left.
sh /data/adb/neon-os/version.sh previous

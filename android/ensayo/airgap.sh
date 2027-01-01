#!/system/bin/sh
# Rehearsal only. 10.0.2.2 is an on-link address: it can stay reachable for a
# while after airplane mode, unlike the real service, which needs a resolver.
cut=0
while :; do
    if [ "$(settings get global airplane_mode_on)" = 1 ]; then
        [ $cut = 0 ] && iptables -I OUTPUT -p tcp -d 10.0.2.2 -m multiport --dports 18189,19099 -j REJECT && cut=1
    elif [ $cut = 1 ]; then
        iptables -D OUTPUT -p tcp -d 10.0.2.2 -m multiport --dports 18189,19099 -j REJECT && cut=0
    fi
    sleep 0.2
done

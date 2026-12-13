#!/usr/bin/env bash
# gerado por tools/build.py — NAO EDITE A MAO (edite data/entries.yaml)
# ipset + iptables (mais leve para listas grandes)
set -u
ipset create nomh_v4 hash:net family inet -exist
ipset flush nomh_v4
ipset add nomh_v4 101.47.136.26 -exist
ipset add nomh_v4 117.55.199.202 -exist
ipset add nomh_v4 135.148.233.189 -exist
ipset add nomh_v4 145.223.161.51 -exist
ipset add nomh_v4 150.109.14.11 -exist
ipset add nomh_v4 208.92.158.20 -exist
ipset add nomh_v4 40.160.11.26 -exist
ipset add nomh_v4 40.160.50.86 -exist
ipset add nomh_v4 43.102.213.84 -exist
ipset add nomh_v4 43.102.227.139 -exist
ipset add nomh_v4 43.102.25.44 -exist
ipset add nomh_v4 43.102.3.250 -exist
ipset add nomh_v4 43.116.106.73 -exist
ipset add nomh_v4 43.116.44.83 -exist
ipset add nomh_v4 43.116.69.52 -exist
ipset add nomh_v4 43.116.71.191 -exist
ipset add nomh_v4 43.117.144.161 -exist
ipset add nomh_v4 43.159.147.245 -exist
ipset add nomh_v4 43.173.109.64 -exist
ipset add nomh_v4 47.251.105.207 -exist
ipset add nomh_v4 47.251.5.25 -exist
ipset add nomh_v4 47.251.54.180 -exist
ipset add nomh_v4 47.251.69.129 -exist
ipset add nomh_v4 47.88.27.122 -exist
ipset add nomh_v4 103.247.20.0/24 -exist
ipset add nomh_v4 107.151.196.0/23 -exist
ipset add nomh_v4 128.14.216.0/24 -exist
iptables -w -C OUTPUT -m set --match-set nomh_v4 dst -j DROP 2>/dev/null || iptables -w -I OUTPUT 1 -m set --match-set nomh_v4 dst -j DROP
iptables -w -C FORWARD -m set --match-set nomh_v4 dst -j DROP 2>/dev/null || iptables -w -I FORWARD 1 -m set --match-set nomh_v4 dst -j DROP
echo "no-on-my-home: ipset nomh_v4 aplicado"

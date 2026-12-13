#!/usr/bin/env bash
# gerado por tools/build.py — NAO EDITE A MAO (edite data/entries.yaml)
# iptables (Linux/Android com root). Rode como root: bash iptables.sh apply|clear
set -u
CHAIN="NOMH"
apply() {
  iptables -w -N "$CHAIN" 2>/dev/null || iptables -w -F "$CHAIN"
  ip6tables -w -N "$CHAIN" 2>/dev/null || ip6tables -w -F "$CHAIN"
  iptables -w -A "$CHAIN" -d 101.47.136.26 -j DROP
  iptables -w -A "$CHAIN" -d 117.55.199.202 -j DROP
  iptables -w -A "$CHAIN" -d 135.148.233.189 -j DROP
  iptables -w -A "$CHAIN" -d 145.223.161.51 -j DROP
  iptables -w -A "$CHAIN" -d 150.109.14.11 -j DROP
  iptables -w -A "$CHAIN" -d 208.92.158.20 -j DROP
  iptables -w -A "$CHAIN" -d 40.160.11.26 -j DROP
  iptables -w -A "$CHAIN" -d 40.160.50.86 -j DROP
  iptables -w -A "$CHAIN" -d 43.102.213.84 -j DROP
  iptables -w -A "$CHAIN" -d 43.102.227.139 -j DROP
  iptables -w -A "$CHAIN" -d 43.102.25.44 -j DROP
  iptables -w -A "$CHAIN" -d 43.102.3.250 -j DROP
  iptables -w -A "$CHAIN" -d 43.116.106.73 -j DROP
  iptables -w -A "$CHAIN" -d 43.116.44.83 -j DROP
  iptables -w -A "$CHAIN" -d 43.116.69.52 -j DROP
  iptables -w -A "$CHAIN" -d 43.116.71.191 -j DROP
  iptables -w -A "$CHAIN" -d 43.117.144.161 -j DROP
  iptables -w -A "$CHAIN" -d 43.159.147.245 -j DROP
  iptables -w -A "$CHAIN" -d 43.173.109.64 -j DROP
  iptables -w -A "$CHAIN" -d 47.251.105.207 -j DROP
  iptables -w -A "$CHAIN" -d 47.251.5.25 -j DROP
  iptables -w -A "$CHAIN" -d 47.251.54.180 -j DROP
  iptables -w -A "$CHAIN" -d 47.251.69.129 -j DROP
  iptables -w -A "$CHAIN" -d 47.88.27.122 -j DROP
  iptables -w -A "$CHAIN" -d 103.247.20.0/24 -j DROP
  iptables -w -A "$CHAIN" -d 107.151.196.0/23 -j DROP
  iptables -w -A "$CHAIN" -d 128.14.216.0/24 -j DROP
  for H in OUTPUT FORWARD; do
    iptables -w -C "$H" -j "$CHAIN" 2>/dev/null || iptables -w -I "$H" 1 -j "$CHAIN"
  done
  echo "no-on-my-home: regras aplicadas ($(iptables -w -S "$CHAIN" | wc -l) regras)"
}
clear() {
  for H in OUTPUT FORWARD; do iptables -w -D "$H" -j "$CHAIN" 2>/dev/null; done
  iptables -w -F "$CHAIN" 2>/dev/null; iptables -w -X "$CHAIN" 2>/dev/null
  echo "no-on-my-home: regras removidas"
}
case "${1:-apply}" in apply) apply ;; clear) clear ;; *) echo "uso: $0 apply|clear"; exit 2 ;; esac

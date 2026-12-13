#!/usr/bin/env bash
# ============================================================================
#  apply.sh — aplica a no-on-my-home no PROPRIO aparelho Android (via adb root)
#
#  Uso:
#     bash android/apply.sh <IP-ou-serial>            # aplica lists/ips.txt + cidrs.txt
#     bash android/apply.sh <IP> --clear              # remove as regras
#     bash android/apply.sh <IP> --dry-run            # mostra sem aplicar
#     bash android/apply.sh <IP> --chain NOME         # cadeia propria (padrao: NOMH)
#
#  Nao altera nenhuma regra existente do Android: cria uma cadeia separada e a
#  pendura no topo de OUTPUT e FORWARD. `--clear` desfaz tudo.
# ============================================================================
set -uo pipefail

TARGET="${1:-}"; [ -z "$TARGET" ] && { sed -n '2,14p' "$0"; exit 2; }; shift
CLEAR=0; DRY=0; CHAIN=NOMH
for a in "$@"; do case "$a" in
  --clear) CLEAR=1 ;;
  --dry-run) DRY=1 ;;
  --chain) shift; CHAIN="${1:-NOMH}" ;;
  *) echo "flag desconhecida: $a"; exit 2 ;;
esac; done

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# adb: $ADB do ambiente > PATH > platform-tools ao lado ou acima do repo
ADB="${ADB:-$(command -v adb || true)}"
if [ -z "$ADB" ] || [ ! -x "$ADB" ]; then
  for c in "$ROOT/platform-tools-latest-windows/platform-tools/adb.exe"            "$ROOT"/../platform-tools*/platform-tools/adb.exe            "$ROOT"/../*/platform-tools*/platform-tools/adb.exe; do
    [ -x "$c" ] && ADB="$c" && break
  done
fi
[ -x "${ADB:-}" ] || { echo "adb nao encontrado. Defina ADB=/caminho/para/adb ou instale platform-tools."; exit 1; }
export MSYS_NO_PATHCONV=1

D="$TARGET"; case "$D" in *:*) ;; *) D="$TARGET:5555" ;; esac
"$ADB" connect "$D" >/dev/null 2>&1
"$ADB" -s "$D" root >/dev/null 2>&1; sleep 2; "$ADB" connect "$D" >/dev/null 2>&1
ME="$("$ADB" -s "$D" shell id 2>/dev/null | tr -d '\r')"
case "$ME" in uid=0*) ;; *) echo "sem root neste aparelho ($ME). Use firewall de app."; exit 1 ;; esac

sh_() { if [ "$DRY" = 1 ]; then echo "  $1"; else "$ADB" -s "$D" shell "$1" < /dev/null; fi; }

if [ "$CLEAR" = 1 ]; then
  echo "removendo $CHAIN de $D ..."
  for H in OUTPUT FORWARD; do sh_ "iptables -w -D $H -j $CHAIN 2>/dev/null"; done
  sh_ "iptables -w -F $CHAIN 2>/dev/null; iptables -w -X $CHAIN 2>/dev/null"
  echo "pronto. Regras restantes: $( [ "$DRY" = 1 ] && echo '-' || "$ADB" -s "$D" shell "iptables -w -S $CHAIN 2>/dev/null | wc -l" | tr -d '\r')"
  exit 0
fi

n=0
sh_ "iptables -w -N $CHAIN 2>/dev/null || iptables -w -F $CHAIN"
while read -r ip; do
  case "$ip" in ''|\#*) continue ;; esac
  sh_ "iptables -w -A $CHAIN -d $ip -j DROP" >/dev/null
  n=$((n+1))
done < "$ROOT/lists/ips.txt"
while read -r cidr; do
  case "$cidr" in ''|\#*) continue ;; esac
  sh_ "iptables -w -A $CHAIN -d $cidr -j DROP" >/dev/null
  n=$((n+1))
done < "$ROOT/lists/cidrs.txt"

for H in OUTPUT FORWARD; do
  sh_ "iptables -w -C $H -j $CHAIN 2>/dev/null || iptables -w -I $H 1 -j $CHAIN" >/dev/null
done

if [ "$DRY" = 0 ]; then
  echo "aplicado em $D: $n destinos na cadeia $CHAIN"
  "$ADB" -s "$D" shell "iptables -w -S $CHAIN | head -4; echo '...'; iptables -w -S $CHAIN | wc -l" | tr -d '\r'
  echo
  echo "atencao: regras de iptables NAO sobrevivem ao reboot — reaplique com este script."
else
  echo "(dry-run) $n destinos seriam bloqueados"
fi

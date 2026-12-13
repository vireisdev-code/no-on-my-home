#!/usr/bin/env python3
"""Gera as listas e os formatos de bloqueio a partir de data/entries.yaml.

    python3 tools/build.py            # regenera lists/ e formats/
    python3 tools/build.py --check    # falha (exit 1) se a saida estiver desatualizada

Sem dependencias externas (o YAML usado aqui e um subconjunto simples e e lido pelo
parser deste arquivo) para que o CI rode em qualquer runner.
"""
import argparse
import ipaddress
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENTRIES = os.path.join(ROOT, 'data', 'entries.yaml')
EXCLUDED = os.path.join(ROOT, 'data', 'excluded.yaml')
STAMP = 'gerado por tools/build.py — NAO EDITE A MAO (edite data/entries.yaml)'

CATEGORIES = ('backend', 'payload', 'proxy-relay', 'telemetry')
CONFIDENCE = ('high', 'medium', 'low')
ACTIONS = ('block', 'domain-only', 'monitor')


# --------------------------------------------------------------------------- YAML minimo
def load(path):
    """Le o subconjunto de YAML deste repositorio: lista de mapas com escalares."""
    if not os.path.isfile(path):
        return []
    items, cur, key = [], None, None
    for raw in open(path, encoding='utf-8'):
        line = raw.rstrip('\n')
        if not line.strip() or line.lstrip().startswith('#'):
            continue
        if re.match(r'^(entries|excluded):\s*$', line):
            continue
        m = re.match(r'^\s*-\s+([A-Za-z_]+):\s*(.*)$', line)
        if m:
            cur = {}
            items.append(cur)
            key = m.group(1)
            cur[key] = scalar(m.group(2))
            continue
        m = re.match(r'^\s+([A-Za-z_]+):\s*(.*)$', line)
        if m and cur is not None:
            key = m.group(1)
            cur[key] = scalar(m.group(2))
    return items


def scalar(v):
    v = v.strip()
    if v == '':
        return ''
    if v[0] == '"' and v.endswith('"'):
        return v[1:-1].replace('\\"', '"')
    if v in ('true', 'false'):
        return v == 'true'
    return v


# --------------------------------------------------------------------------- helpers
def is_ip(value):
    try:
        ipaddress.ip_address(value)
        return True
    except ValueError:
        return False


def is_cidr(value):
    try:
        ipaddress.ip_network(value, strict=False)
        return True
    except ValueError:
        return False


def header(lines):
    return '\n'.join(['# ' + l if l else '#' for l in lines])


def write(path, content):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        f.write(content if content.endswith('\n') else content + '\n')
    return path


# --------------------------------------------------------------------------- selecoes
def select(entries, kind=None, categories=None, actions=None):
    out = []
    for e in entries:
        if kind and e.get('type') != kind:
            continue
        if categories and e.get('category') not in categories:
            continue
        if actions and (e.get('action') or 'block') not in actions:
            continue
        out.append(e)
    return out


def values(entries):
    return sorted({e['value'] for e in entries})


# --------------------------------------------------------------------------- formatos
def gen(entries, excluded):
    files = {}
    blocked = select(entries, actions=('block',))
    ips = values(select(blocked, 'ipv4'))
    cidrs = values(select(blocked, 'cidr'))
    domains = values(select(blocked, 'domain'))
    # dominios 'domain-only' tambem entram na lista de dominios (nunca na de IP)
    domains_all = values(select(entries, 'domain'))
    aggressive = values(select(blocked, 'cidr')) + values(select(blocked, 'aggressive-cidr'))

    files['lists/ips.txt'] = header([STAMP, 'IPs (bloqueio direto) — %d entradas' % len(ips)]) + '\n' + '\n'.join(ips)
    files['lists/cidrs.txt'] = header([STAMP, 'faixas CIDR — %d entradas' % len(cidrs)]) + '\n' + '\n'.join(cidrs)
    files['lists/domains.txt'] = header([STAMP, 'dominios — %d entradas' % len(domains_all)]) + '\n' + '\n'.join(domains_all)
    files['lists/aggressive-cidrs.txt'] = header([
        STAMP,
        'ATENCAO: faixas grandes de cloud (Alibaba/Tencent). Podem derrubar servicos',
        'legitimos hospedados neles (CDN, APIs). Use so se souber o que esta fazendo.',
    ]) + '\n' + '\n'.join(aggressive) if aggressive else ''

    # lista unificada com metadados (para auditoria humana)
    lines = [STAMP, 'category | value | org/asn | service | evidence']
    for e in sorted(entries, key=lambda x: (x.get('category', ''), x['value'])):
        org = e.get('org') or ''
        asn = e.get('asn') or ''
        lines.append('%-11s | %-40s | %-34s | %-52s | %s' % (
            e.get('category', ''), e['value'], (org + ' ' + asn).strip()[:34],
            (e.get('service') or '')[:52], e.get('evidence') or ''))
    files['lists/indicators.txt'] = '\n'.join(lines)

    # ------------------------------------------------------------ hosts / DNS
    hl = [STAMP, 'formato hosts: cole em /etc/hosts, no AdGuard Home (filtro) ou no Pi-hole']
    hl += ['0.0.0.0 ' + d for d in domains_all]
    hl += ['0.0.0.0 ' + d.replace('www.', '') for d in domains_all if d.startswith('www.')]
    files['formats/hosts.txt'] = '\n'.join(hl)

    dml = [STAMP, 'dnsmasq: salve em /etc/dnsmasq.d/no-on-my-home.conf']
    dml += ['address=/%s/0.0.0.0' % d for d in domains_all]
    dml += ['address=/%s/::' % d for d in domains_all]
    files['formats/dnsmasq.conf'] = '\n'.join(dml)

    ubl = [STAMP, 'unbound: inclua com include: "/etc/unbound/no-on-my-home.conf"']
    for d in domains_all:
        ubl += ['local-zone: "%s." always_nxdomain' % d]
    files['formats/unbound.conf'] = '\n'.join(ubl)

    agh = [STAMP, 'AdGuard Home: Filtros > DNS blocklists > Adicionar lista > "lista personalizada" e cole']
    agh += ['||%s^' % d for d in domains_all]
    agh += ['%s' % ip for ip in ips]
    agh += ['%s' % c for c in cidrs]
    files['formats/adguardhome.txt'] = '\n'.join(agh)

    pih = [STAMP, 'Pi-hole: adlists > colar as linhas de dominio (formato hosts)']
    pih += ['0.0.0.0 ' + d for d in domains_all]
    pih += list(ips)
    files['formats/pihole.txt'] = '\n'.join(pih)

    # ------------------------------------------------------------ Linux: iptables
    ip4 = [i for i in ips]
    itl = ['#!/usr/bin/env bash', '# ' + STAMP,
           '# iptables (Linux/Android com root). Rode como root: bash iptables.sh apply|clear']
    itl += ['set -u',
            'CHAIN="NOMH"',
            'apply() {',
            '  iptables -w -N "$CHAIN" 2>/dev/null || iptables -w -F "$CHAIN"',
            '  ip6tables -w -N "$CHAIN" 2>/dev/null || ip6tables -w -F "$CHAIN"']
    for i in ip4:
        itl.append('  iptables -w -A "$CHAIN" -d %s -j DROP' % i)
    for c in cidrs:
        itl.append('  iptables -w -A "$CHAIN" -d %s -j DROP' % c)
    itl += ['  for H in OUTPUT FORWARD; do',
            '    iptables -w -C "$H" -j "$CHAIN" 2>/dev/null || iptables -w -I "$H" 1 -j "$CHAIN"',
            '  done',
            '  echo "no-on-my-home: regras aplicadas ($(iptables -w -S "$CHAIN" | wc -l) regras)"',
            '}',
            'clear() {',
            '  for H in OUTPUT FORWARD; do iptables -w -D "$H" -j "$CHAIN" 2>/dev/null; done',
            '  iptables -w -F "$CHAIN" 2>/dev/null; iptables -w -X "$CHAIN" 2>/dev/null',
            '  echo "no-on-my-home: regras removidas"',
            '}',
            'case "${1:-apply}" in apply) apply ;; clear) clear ;; *) echo "uso: $0 apply|clear"; exit 2 ;; esac']
    files['formats/iptables.sh'] = '\n'.join(itl)

    # ------------------------------------------------------------ Android (adb root)
    an = ['#!/system/bin/sh', '# ' + STAMP,
          '# Android (stick/box) via adb root — ver android/README.md',
          '# uso: adb push android.sh /data/local/tmp/ && adb shell su 0 sh /data/local/tmp/android.sh [apply|clear]',
          'CHAIN=NOMH',
          'apply() {',
          '  iptables -w -N $CHAIN 2>/dev/null || iptables -w -F $CHAIN']
    for i in ip4:
        an.append('  iptables -w -A $CHAIN -d %s -j DROP' % i)
    for c in cidrs:
        an.append('  iptables -w -A $CHAIN -d %s -j DROP' % c)
    an += ['  for H in OUTPUT FORWARD; do',
           '    iptables -w -C $H -j $CHAIN 2>/dev/null || iptables -w -I $H 1 -j $CHAIN',
           '  done',
           '  echo "no-on-my-home: $(iptables -w -S $CHAIN | wc -l) regras ativas"',
           '}',
           'clear() {',
           '  for H in OUTPUT FORWARD; do iptables -w -D $H -j $CHAIN 2>/dev/null; done',
           '  iptables -w -F $CHAIN 2>/dev/null; iptables -w -X $CHAIN 2>/dev/null',
           '  echo "no-on-my-home: limpo"',
           '}',
           'case "$1" in clear) clear ;; *) apply ;; esac']
    files['formats/android.sh'] = '\n'.join(an)

    # ------------------------------------------------------------ nftables
    nft = ['# ' + STAMP, '# nftables: nft -f nftables.nft']
    nft += ['table inet nomh {', '\tset nomh_v4 {', '\t\ttype ipv4_addr', '\t\tflags interval', '\t\telements = {']
    el = ['\t\t\t' + ', '.join(ip4[i:i + 4]) for i in range(0, len(ip4), 4)]
    nft += [e + (',' if n < len(el) - 1 else '') for n, e in enumerate(el)]
    nft += ['\t\t}', '\t}', '\tchain output {', '\t\ttype filter hook output priority 0; policy accept;',
            '\t\tip daddr @nomh_v4 drop', '\t}', '\tchain forward {',
            '\t\ttype filter hook forward priority 0; policy accept;', '\t\tip daddr @nomh_v4 drop', '\t}', '}']
    if cidrs:
        nft += ['# faixas CIDR (adicione no set se quiser)', '# ' + ' '.join(cidrs)]
    files['formats/nftables.nft'] = '\n'.join(nft)

    # ------------------------------------------------------------ ipset
    ips_ = ['#!/usr/bin/env bash', '# ' + STAMP,
            '# ipset + iptables (mais leve para listas grandes)', 'set -u', 'ipset create nomh_v4 hash:net family inet -exist',
            'ipset flush nomh_v4']
    ips_ += ['ipset add nomh_v4 %s -exist' % i for i in ip4 + cidrs]
    ips_ += ['iptables -w -C OUTPUT -m set --match-set nomh_v4 dst -j DROP 2>/dev/null || ' +
             'iptables -w -I OUTPUT 1 -m set --match-set nomh_v4 dst -j DROP',
             'iptables -w -C FORWARD -m set --match-set nomh_v4 dst -j DROP 2>/dev/null || ' +
             'iptables -w -I FORWARD 1 -m set --match-set nomh_v4 dst -j DROP']
    ips_ += ['echo "no-on-my-home: ipset nomh_v4 aplicado"']
    files['formats/ipset.sh'] = '\n'.join(ips_)

    # ------------------------------------------------------------ ufw
    ufw = ['#!/usr/bin/env bash', '# ' + STAMP,
           '# ufw: bloqueia saida (ufw route/out) — rode como root', 'set -u']
    ufw += ['ufw deny out to %s' % v for v in ip4 + cidrs]
    files['formats/ufw.sh'] = '\n'.join(ufw)

    # ------------------------------------------------------------ MikroTik
    mt = ['# ' + STAMP, '# MikroTik RouterOS: cole no terminal (address-list + regra de firewall)',
          '/ip firewall address-list']
    mt += ['add address=%s list=no-on-my-home comment="%s%s"' % (
        e['value'], (e.get('category') or '')[:18],
        ' ' + (e.get('org') or '')[:22]) for e in blocked if e.get('type') in ('ipv4', 'cidr')]
    mt += ['/ip firewall filter',
           'add action=drop chain=forward comment="no-on-my-home" src-address-list=no-on-my-home',
           'add action=drop chain=output comment="no-on-my-home" dst-address-list=no-on-my-home']
    files['formats/mikrotik.rsc'] = '\n'.join(mt)

    # ------------------------------------------------------------ Windows
    wps = ['# ' + STAMP, '# PowerShell (admin): bloqueia saida do Windows para esses destinos',
           '$ips = @(']
    wps += ['  "%s"' % v for v in ip4]
    wps += [')', 'foreach ($ip in $ips) {',
            '  New-NetFirewallRule -DisplayName "no-on-my-home $ip" -Direction Outbound `',
            '    -RemoteAddress $ip -Action Block -Profile Any -ErrorAction SilentlyContinue | Out-Null',
            '}', 'Write-Host "no-on-my-home: $($ips.Count) regras"']
    files['formats/windows-firewall.ps1'] = '\n'.join(wps)

    # ------------------------------------------------------------ pfsense / OPNsense
    files['formats/pfsense-alias.txt'] = header([
        STAMP, 'pfSense/OPNsense: Firewall > Aliases > URL Table (IPs) apontando para lists/ips.txt',
        'ou cole esta lista em um alias do tipo Network(s):',
    ]) + '\n' + '\n'.join(ip4)

    # ------------------------------------------------------------ excluidos
    ex = [STAMP, 'Avaliados e NAO incluidos (falsos positivos classicos)', '']
    for e in sorted(excluded, key=lambda x: x['value']):
        ex.append('%-22s %-46s %s' % (e['value'], (e.get('org') or '')[:46], e.get('reason') or ''))
    files['lists/excluded.txt'] = '\n'.join(ex)

    return files


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='falha se a saida nao corresponder ao YAML')
    args = ap.parse_args()

    entries = load(ENTRIES)
    excluded = load(EXCLUDED)
    files = gen(entries, excluded)
    stale = []
    for rel, content in sorted(files.items()):
        path = os.path.join(ROOT, rel)
        if not content:
            continue
        if args.check:
            cur = open(path, encoding='utf-8').read() if os.path.isfile(path) else None
            if cur != (content if content.endswith('\n') else content + '\n'):
                stale.append(rel)
        else:
            write(path, content)
    counts = dict(
        entradas=len(entries),
        ips=len(select(select(entries, actions=('block',)), 'ipv4')),
        cidrs=len(select(select(entries, actions=('block',)), 'cidr')),
        dominios=len(select(entries, 'domain')),
        excluidos=len(excluded),
    )
    if args.check:
        if stale:
            print('DESATUALIZADO (rode tools/build.py): ' + ', '.join(stale))
            return 1
        print('OK — saida em dia (%s)' % ', '.join('%s=%s' % kv for kv in counts.items()))
        return 0
    print('gerado: %d arquivos (%s)' % (len(files), ', '.join('%s=%s' % kv for kv in counts.items())))
    return 0


if __name__ == '__main__':
    sys.exit(main())

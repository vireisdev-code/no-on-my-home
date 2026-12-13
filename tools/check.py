#!/usr/bin/env python3
"""Valida data/*.yaml antes de gerar as listas (roda no CI e no pre-commit).

    python3 tools/check.py

Regras:
  * campos obrigatorios: value, type, category, confidence, service, evidence, source, first_seen
  * type ∈ {ipv4, cidr, domain}; category ∈ {backend, payload, proxy-relay, telemetry}
  * confidence ∈ {high, medium, low}; action (opcional) ∈ {block, domain-only, monitor}
  * o valor tem de ser coerente com o type, e CIDR tem de ser endereco de rede
  * IP publico (sem faixas privadas/reservadas), sem duplicatas
  * nada que esteja em excluded.yaml pode estar em entries.yaml
  * o "source" tem de apontar para um arquivo existente no repositorio
"""
import ipaddress
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from build import ACTIONS, CATEGORIES, CONFIDENCE, EXCLUDED, ENTRIES, ROOT, load  # noqa: E402

REQUIRED = ('value', 'type', 'category', 'confidence', 'service', 'evidence', 'source', 'first_seen')
DOMAIN = re.compile(r'^(?=.{4,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,24}$')
PRIVATE = ('10.', '127.', '169.254.', '172.16.', '172.17.', '172.18.', '172.19.', '172.2', '172.30.',
           '172.31.', '192.168.', '0.', '255.')

errors, warnings = [], []


def err(msg):
    errors.append(msg)


def main():
    entries = load(ENTRIES)
    excluded = load(EXCLUDED)
    if not entries:
        err('data/entries.yaml vazio ou ilegivel')

    seen = {}
    for e in entries:
        v = e.get('value', '')
        tag = v or '<sem value>'
        for k in REQUIRED:
            if not e.get(k):
                err('%s: campo obrigatorio faltando: %s' % (tag, k))
        t = e.get('type')
        if t not in ('ipv4', 'cidr', 'domain'):
            err('%s: type invalido: %r' % (tag, t))
        if e.get('category') not in CATEGORIES:
            err('%s: category invalida: %r (use %s)' % (tag, e.get('category'), '/'.join(CATEGORIES)))
        if e.get('confidence') not in CONFIDENCE:
            err('%s: confidence invalida: %r' % (tag, e.get('confidence')))
        if e.get('action') and e['action'] not in ACTIONS:
            err('%s: action invalida: %r' % (tag, e['action']))
        if v:
            if v in seen:
                err('%s: duplicado (ja em %s)' % (v, seen[v]))
            seen[v] = e.get('service', '?')
            if t == 'ipv4':
                try:
                    ip = ipaddress.ip_address(v)
                except ValueError:
                    err('%s: nao e IPv4 valido' % v)
                    continue
                if ip.version != 4:
                    err('%s: type=ipv4 mas o valor e IPv6' % v)
                if not ip.is_global:
                    err('%s: IP nao global (privado/reservado) — nao faz sentido numa blacklist' % v)
                if not e.get('asn'):
                    warnings.append('%s: sem ASN (rode tools/enrich.py)' % v)
            elif t == 'cidr':
                try:
                    net = ipaddress.ip_network(v, strict=True)
                except ValueError as ex:
                    err('%s: CIDR invalido ou nao canonico (%s)' % (v, ex))
                else:
                    if net.prefixlen < 16:
                        warnings.append('%s: faixa muito ampla (/%d) — confirme se e intencional'
                                        % (v, net.prefixlen))
                    for bad in PRIVATE:
                        if v.startswith(bad):
                            err('%s: faixa privada/reservada' % v)
            elif t == 'domain':
                if v.startswith('www.') or v.startswith('*'):
                    warnings.append('%s: use o dominio raiz, sem www./curinga' % v)
                if not DOMAIN.match(v):
                    err('%s: dominio invalido' % v)
        src = e.get('source') or ''
        if src and not os.path.exists(os.path.join(ROOT, src)):
            err('%s: source inexistente: %s' % (tag, src))

    ex_values = {e.get('value') for e in excluded}
    for e in excluded:
        if not e.get('value') or not e.get('reason'):
            err('excluded.yaml: item sem value/reason')
    for v in sorted(seen):
        if v in ex_values:
            err('%s: esta em entries.yaml E em excluded.yaml' % v)

    for w in warnings:
        print('AVISO: ' + w)
    for e in errors:
        print('ERRO:  ' + e)
    if errors:
        print('\n%d erro(s), %d aviso(s) — nao gere as listas.' % (len(errors), len(warnings)))
        return 1
    print('\nOK: %d entradas validas (%d excluidas), %d aviso(s).'
          % (len(entries), len(excluded), len(warnings)))
    return 0


if __name__ == '__main__':
    sys.exit(main())

#!/usr/bin/env python3
"""Enriquece uma lista de IPs com ASN/dono/pais (ip-api.com) e imprime o YAML pronto
para colar em data/entries.yaml.

    python3 tools/enrich.py 43.116.106.73 47.88.27.122
    cat ips-soltos.txt | python3 tools/enrich.py --stdin
    python3 tools/enrich.py --category proxy-relay --service "app X" 1.2.3.4

Flags:
    --category  backend | payload | proxy-relay | telemetry   (padrao: proxy-relay)
    --service   texto do campo service                        (padrao: "a preencher")
    --confidence high | medium | low                          (padrao: high)
    --evidence  texto do campo evidence
    --date      data do first_seen (padrao: hoje)
    --stdin     le os IPs da entrada padrao (um por linha, # = comentario)

Sem dependencias externas. Usa http (o endpoint gratuito exige http).
"""
import datetime
import json
import sys
import urllib.request

ENDPOINT = 'http://ip-api.com/batch?fields=query,status,countryCode,regionName,city,isp,org,as,hosting,proxy,mobile'


def query(ips):
    out = []
    for i in range(0, len(ips), 100):                      # 100 por requisicao (limite do servico)
        chunk = ips[i:i + 100]
        req = urllib.request.Request(
            ENDPOINT, data=json.dumps(chunk).encode(),
            headers={'Content-Type': 'application/json'})
        with urllib.request.urlopen(req, timeout=40) as r:
            out += json.load(r)
    return out


def main(argv):
    opt = dict(category='proxy-relay', service='a preencher', confidence='high',
               evidence='a preencher', date=datetime.date.today().isoformat(), stdin=False)
    ips = []
    i = 0
    while i < len(argv):
        a = argv[i]
        if a.startswith('--'):
            key = a[2:]
            if key == 'stdin':
                opt['stdin'] = True
                i += 1
                continue
            if key not in opt:
                print('flag desconhecida: ' + a, file=sys.stderr)
                return 2
            opt[key] = argv[i + 1]
            i += 2
            continue
        ips.append(a)
        i += 1
    if opt['stdin']:
        ips += [l.strip() for l in sys.stdin if l.strip() and not l.startswith('#')]
    if not ips:
        print(__doc__)
        return 2

    for r in query(ips):
        q = r.get('query')
        if r.get('status') != 'success':
            print('# %s: nao resolvido pelo ip-api (%s)' % (q, r.get('message')), file=sys.stderr)
            continue
        asn = (r.get('as') or '').split(' ', 1)
        print('  - value: %s' % q)
        print('    type: ipv4')
        print('    category: %s' % opt['category'])
        print('    org: %s' % json.dumps(r.get('org') or r.get('isp') or '', ensure_ascii=False))
        print('    asn: %s' % (asn[0] if asn else ''))
        print('    country: %s' % r.get('countryCode', ''))
        print('    hosting: %s' % ('true' if r.get('hosting') else 'false'))
        print('    service: %s' % json.dumps(opt['service'], ensure_ascii=False))
        print('    confidence: %s' % opt['confidence'])
        print('    first_seen: %s' % opt['date'])
        print('    evidence: %s' % json.dumps(opt['evidence'], ensure_ascii=False))
        print('    source: docs/METODOLOGIA.md')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))

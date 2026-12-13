# Como funciona (visão geral do projeto)

Este documento explica **o que cada parte faz, como as peças se conectam e como adicionar uma entrada**.
Se você só quer usar a lista, veja o [README](../README.md). Se quer replicar em outro aparelho,
veja [REPLICAR-EM-OUTRO-APARELHO.md](REPLICAR-EM-OUTRO-APARELHO.md).

```
                    (1) FONTE DA VERDADE            (2) GERADOR             (3) CONSUMIDORES
┌──────────────────────────────┐   build.py   ┌────────────────────┐   ┌─────────────────────────┐
│ data/entries.yaml            │─────────────▶│ lists/  (txt)      │──▶│ DNS filtrado (AdGuard,  │
│  · value   (ip/cidr/dominio) │              │ formats/ (iptables,│   │  Pi-hole, dnsmasq…)     │
│  · category / confidence     │              │  nftables, ufw,    │   ├─────────────────────────┤
│  · org / asn / country       │◀─────┐       │  AdGuard, hosts,   │──▶│ guard/NomhGuard.apk     │
│  · service / evidence        │      │       │  android.sh, …)    │   │  (no próprio aparelho)  │
│  · source (prova no repo)    │      │       └────────────────────┘   ├─────────────────────────┤
└──────────────────────────────┘      │                                 │ roteador / firewall     │
        ▲                             │  check.py valida                └─────────────────────────┘
        │                             │  (schema, duplicata, faixa
        │  tools/enrich.py            │   privada, source existente)
        │  (IP → ASN/dono/país)       └── CI (.github/workflows/validate.yml)
```

## 1. A fonte da verdade: `data/entries.yaml`

Nada é escrito à mão nas listas finais. Toda entrada nasce aqui, com **prova**:

```yaml
  - value: 43.116.106.73          # IP, CIDR (103.247.20.0/24) ou domínio (business.dnsyc.top)
    type: ipv4                    # ipv4 | cidr | domain
    category: proxy-relay         # backend | payload | proxy-relay | telemetry
    org: "Alibaba.com LLC"        # quem é o dono do IP (ip-api)
    asn: AS45102
    country: SG
    hosting: true
    service: "core.rss (SDK szbx)"                        # qual software abusivo usa isso
    confidence: high                                      # high | medium | low
    first_seen: 2026-12-12
    evidence: "ESTAB 192.168.101.17:33852 -> 43.116.106.73:156 (PID 4512)"   # o que foi visto
    source: docs/CASO-MCD-123.md                          # onde a prova está (arquivo do repo)
```

`action` é opcional: `block` (padrão) · `domain-only` (ex.: domínio que resolve para CDN) · `monitor`
(documentado mas fora das listas).

E `data/excluded.yaml` guarda o que foi **avaliado e recusado**, com motivo — Cloudflare, Akamai, GCP,
CloudFront, resolvedor de DNS do próprio usuário. Isso é o que impede a lista de virar um "bloqueia tudo"
que quebra a internet de quem usa.

## 2. O gerador: `tools/`

| Ferramenta | O que faz |
|---|---|
| `tools/check.py` | valida tudo: campos obrigatórios, `type` × formato do valor, category/confidence válidos, CIDR canônico, IP público (recusa privado/reservado), duplicata, conflito com `excluded.yaml`, `source` existente |
| `tools/build.py` | lê os YAMLs e escreve `lists/` e `formats/` (determinístico: mesma entrada → mesma saída) |
| `tools/build.py --check` | usado no CI: falha se alguém esqueceu de regerar as listas |
| `tools/enrich.py` | `IP → YAML com ASN, dono, país, hosting` (consulta ip-api em lote) |

Ciclo completo de uma contribuição:

```bash
python3 tools/enrich.py --category proxy-relay --service "app X" \
        --evidence "ESTAB 10.0.0.2:5555 -> 1.2.3.4:701 (PID/app.x)" 1.2.3.4   # 1. gera o YAML
# 2. cola em data/entries.yaml e ajusta o source
python3 tools/check.py     # 3. valida
python3 tools/build.py     # 4. regenera lists/ e formats/
git commit -am "feat: 1.2.3.4 (app X)" && git push                        # 5. CI valida de novo
```

## 3. As listas e os formatos

`lists/` — dados crus: `ips.txt`, `cidrs.txt`, `domains.txt`, `indicators.txt` (com categoria/dono/prova,
para leitura humana), `excluded.txt`, `aggressive-cidrs.txt` (faixas grandes, com aviso).

`formats/` — o **mesmo** conteúdo pronto para cada consumidor:

| Arquivo | Consumidor | Aplicação |
|---|---|---|
| `adguardhome.txt` | AdGuard Home | *Filtros → DNS blocklists → lista personalizada* |
| `pihole.txt` | Pi-hole | *Adlists* |
| `hosts.txt` | `/etc/hosts`, apps de DNS | `0.0.0.0 dominio` |
| `dnsmasq.conf`, `unbound.conf` | resolvedores locais | copiar e recarregar |
| `iptables.sh`, `ipset.sh`, `nftables.nft`, `ufw.sh` | Linux | `sudo bash formats/iptables.sh apply` / `clear` |
| `mikrotik.rsc`, `pfsense-alias.txt` | roteadores | colar / URL Table |
| `windows-firewall.ps1` | Windows | PowerShell admin |
| `android.sh` | Android com root | `adb push` + `su 0 sh` |

## 4. O guard: bloqueio que vive no aparelho

Sem acesso ao roteador, a lista precisa morar no aparelho — e `iptables` **vive só na memória**, então
qualquer reboot apagava tudo. O `guard/` resolve isso:

```
BootReceiver ──► job imediato ─┐
                               ├──► SyncJobService (JobScheduler, 1 h, persistido)
                               │        1. HTTPS  raw.githubusercontent.com/.../lists/ips.txt + cidrs.txt
                               │        2. valida linha a linha (regex IPv4/CIDR)
                               │        3. monta apply.sh (flush da cadeia + -A por destino)
                               │        4. adbd local 127.0.0.1:5555 → `su 0 sh apply.sh`
                               │        5. grava status.txt (resultado, origem, sha256, duração)
                               └──► iptables -N NOMH … OUTPUT/FORWARD -j NOMH
```

Três decisões de projeto que explicam o resto:

1. **`su` não funciona a partir do app.** O Android marca processos de app com `no_new_privs`: o kernel
   ignora o bit setuid do `su` e a resposta é `su: not allowed`. O que funciona é o caminho do próprio
   `adbd`: ele roda como `shell`, e `shell` pode `su 0`. Por isso o guard implementa um **cliente ADB
   mínimo** (`AdbLocal.java`) e conversa com `127.0.0.1:5555`.
2. **Lista vazia ou download quebrado não altera nada.** O código sai antes de tocar nas regras. Um
   problema de rede nunca desbloqueia o aparelho.
3. **Cadeia própria (`NOMH`), pendurada em `OUTPUT`/`FORWARD`.** Nunca mexe nas regras do Android, e
   remover é `iptables -D` + `-F` + `-X` (ou desinstalar o app depois de limpar).

### O que acontece em cada situação

| Situação | Comportamento |
|---|---|
| Lista nova no GitHub | no próximo ciclo (≤ 1 h) ou no boot: aplica e registra o novo sha256 |
| IP removido da lista | sai da cadeia no próximo ciclo (a cadeia é reconstruída do zero) |
| Reboot / queda de energia | `BOOT_COMPLETED` → job imediato (~50 s) → regras voltam |
| Sem internet no boot | job falha, mantém o que houver, tenta de novo no próximo ciclo |
| `adbd` fora do ar | `status.txt` mostra `ERRO`; nenhuma regra é alterada |
| Alguém limpa o `iptables` | a próxima sincronização repõe (e o boot também) |
| Agente desinstalado | regras ficam até o reboot; remova com o comando do `guard/README.md` |

### Verificação rápida

```bash
adb shell cat /sdcard/Android/data/io.nomh.guard/files/status.txt   # resultado + sha256 + duração
adb shell am broadcast -n io.nomh.guard/.CmdReceiver -a io.nomh.guard.SYNC
adb logcat -s NomhGuard
adb shell "su 0 iptables -w -S NOMH | wc -l"    # 1 (cabeçalho) + N destinos
```

## 5. Custo e limites

- Tráfego do agente: 2 requisições/hora (~1,4 KB) ⇒ **~35 KB/dia**. Sem serviço em primeiro plano, sem wake lock.
- Aplicar 27 regras leva ~700 ms.
- **IPv4 apenas.** IPv6 exigiria `ip6tables` (não implementado).
- O agente depende do `adbd` local escutando (`persist.adb.tcp.port=5555`). Em aparelho **sem** ADB sem
  autenticação, troque a estratégia: DNS filtrado + firewall de app (ver o guia de replicação).
- A confiança final é **no repositório**: se a conta do GitHub for comprometida, a lista também. Mitigação:
  `CONFIG --es base <url>` aponta para um espelho, e o `sha256` no `status.txt` mostra o que foi aplicado.

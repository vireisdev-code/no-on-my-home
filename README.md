# no-on-my-home

> **Blacklist de IPs, faixas e domínios de quem monetiza o seu aparelho pelas suas costas** — redes de venda
> de banda (PCDN/proxy residencial), SDKs de "earn", servidores de push de APK e backends de telemetria agressiva
> encontrados **em campo**, com evidência de cada entrada.

[![validate](https://github.com/vireisdev-code/no-on-my-home/actions/workflows/validate.yml/badge.svg)](../../actions)
`42 entradas` · `24 IPs` · `3 CIDRs` · `15 domínios` · `8 exclusões documentadas`

---


## Documentação

| Documento | Para quê |
|---|---|
| [`docs/COMO-FUNCIONA.md`](docs/COMO-FUNCIONA.md) | arquitetura: fonte da verdade → gerador → formatos → agente no aparelho; como adicionar uma entrada; o que acontece em cada situação |
| [`docs/REPLICAR-EM-OUTRO-APARELHO.md`](docs/REPLICAR-EM-OUTRO-APARELHO.md) | **playbook completo** para um aparelho novo: identificar, auditar (com os 5 sinais de abuso), decidir, limpar, DNS, bloquear, verificar e registrar |
| [`docs/METODOLOGIA.md`](docs/METODOLOGIA.md) | critérios de aceitação/exclusão de uma entrada e níveis de confiança |
| [`docs/CASO-MCD-123.md`](docs/CASO-MCD-123.md) | o caso real que originou a lista, com provas (installer, MD5, netstat, bancos) |
| [`guard/README.md`](guard/README.md) | o agente: requisitos, build, comandos, testes de campo e limites |
| [`android/README.md`](android/README.md) | aplicar manualmente no aparelho (adb root) e a questão da persistência |

## O que é

Uma lista **curada e auditável** — não um dump de feeds de terceiros. Cada entrada traz:

| Campo | Exemplo |
|---|---|
| `category` | `backend` (comando/controle), `payload` (hospeda APK), `proxy-relay` (nó de saída), `telemetry` |
| `org` / `asn` / `country` | `Alibaba.com LLC`, `AS45102`, `SG` |
| `service` | `netservice: CONFIG_DOMAINNAME=business.dnsyc.top` |
| `confidence` | `high` (conexão observada) / `medium` (string de app) / `low` |
| `evidence` | o que exatamente foi observado (`ESTAB 192.168.101.17:33852 -> 43.116.106.73:156`) |
| `source` | onde a prova está neste repositório |

Origem: auditoria de um TV stick Android (`MCD-123`, firmware `userdebug`) que **instalava apps sozinho** e rodava
quatro SDKs de venda de banda. O laudo completo está em [`docs/CASO-MCD-123.md`](docs/CASO-MCD-123.md).

## Por que existe

Um aparelho de ~R$ 200 vinha de fábrica com:

- um **instalador silencioso** rodando com UID de sistema (`com.android.netservice`, falando com `business.dnsyc.top`)
  que baixou e instalou um app de IPTV (`ZAPPtv`) sem o dono pedir — provado por MD5;
- **quatro SDKs de venda de banda**: Titan Network, Honeygain, l-agent e "szbx" — dezenas de conexões simultâneas
  para IPs na China/EUA e centenas de GB trafegados pela conexão da casa;
- uma família de **daemons com watchdog** que se reinstalavam entre si.

Sem acesso ao roteador, a defesa possível é em três camadas: **desativar os apps** (feito), **DNS filtrado**
(AdGuard) e **bloqueio de destino no próprio aparelho** — é para a terceira que este repositório serve.

## Como usar

### Listas cruas (`lists/`)

| Arquivo | Conteúdo |
|---|---|
| [`lists/ips.txt`](lists/ips.txt) | IPs para bloqueio direto |
| [`lists/cidrs.txt`](lists/cidrs.txt) | faixas CIDR |
| [`lists/domains.txt`](lists/domains.txt) | domínios |
| [`lists/indicators.txt`](lists/indicators.txt) | lista unificada **com categoria, dono e evidência** (para leitura humana) |
| [`lists/excluded.txt`](lists/excluded.txt) | avaliados e **não** bloqueados, com o motivo |
| [`lists/aggressive-cidrs.txt`](lists/aggressive-cidrs.txt) | faixas grandes de cloud — leia o aviso antes de usar |

### Formatos prontos (`formats/`)

| Plataforma | Arquivo | Como aplicar |
|---|---|---|
| Android / box / TV (root) | [`formats/android.sh`](formats/android.sh) | `adb push formats/android.sh /data/local/tmp/ && adb shell su 0 sh /data/local/tmp/android.sh` |
| Linux (iptables) | [`formats/iptables.sh`](formats/iptables.sh) | `sudo bash formats/iptables.sh apply` (e `clear` para remover) |
| Linux (ipset) | [`formats/ipset.sh`](formats/ipset.sh) | `sudo bash formats/ipset.sh` |
| Linux (nftables) | [`formats/nftables.nft`](formats/nftables.nft) | `sudo nft -f formats/nftables.nft` |
| Linux (ufw) | [`formats/ufw.sh`](formats/ufw.sh) | `sudo bash formats/ufw.sh` |
| AdGuard Home | [`formats/adguardhome.txt`](formats/adguardhome.txt) | *Filtros → DNS blocklists → Adicionar lista personalizada* e cole |
| Pi-hole | [`formats/pihole.txt`](formats/pihole.txt) | *Adlists* (domínios) + *Local DNS* (IPs) |
| dnsmasq | [`formats/dnsmasq.conf`](formats/dnsmasq.conf) | `cp` para `/etc/dnsmasq.d/no-on-my-home.conf` |
| unbound | [`formats/unbound.conf`](formats/unbound.conf) | `include:` no `unbound.conf` |
| MikroTik | [`formats/mikrotik.rsc`](formats/mikrotik.rsc) | cole no terminal (cria *address-list* + regras) |
| pfSense / OPNsense | [`formats/pfsense-alias.txt`](formats/pfsense-alias.txt) | alias tipo *URL Table* apontando para `lists/ips.txt` |
| Windows | [`formats/windows-firewall.ps1`](formats/windows-firewall.ps1) | PowerShell admin |
| hosts | [`formats/hosts.txt`](formats/hosts.txt) | `/etc/hosts` (só domínios) |


## Agente no aparelho (bloqueio que sobrevive a reboot e se auto-atualiza)

Se você não tem acesso ao roteador, use o **[`guard/`](guard/README.md)**: um APK de ~21 KB que baixa
`lists/` deste repositório, aplica no `iptables` do próprio Android, reaplica no boot e sincroniza a cada hora.

```bash
bash guard/build.sh                     # compila (JDK 17 + Android SDK)
adb install -r guard/NomhGuard.apk
adb shell am broadcast -n io.nomh.guard/.CmdReceiver -a io.nomh.guard.SYNC
adb shell cat /sdcard/Android/data/io.nomh.guard/files/status.txt
```

Validado em campo: 27 destinos aplicados, regras voltam **sozinhas** após reboot (~50 s), e uma entrada
adicionada/removida no repositório se propaga em um ciclo de sincronização. Detalhes, requisitos e limites
em [`guard/README.md`](guard/README.md).

### Só quero o DNS (mais simples e cobre o mundo todo)

O SDK precisa resolver o domínio de comando; sem resolução, ele morre. Use um resolvedor filtrado em **todas** as
suas redes — por exemplo o **AdGuard DNS**:

```bash
# Android (TV/box): DNS-over-TLS fixo, sobrevive a reboot
adb shell "settings put global private_dns_mode hostname"
adb shell "settings put global private_dns_specifier dns.adguard.com"
```

E adicione `formats/adguardhome.txt` (ou `formats/hosts.txt`) como lista personalizada, se usar AdGuard Home.

> ⚠️ **DNS não bloqueia conexão por IP literal.** Os servidores de APK do caso MCD-123 são acessados como
> `http://40.160.50.86:38513/...` — só bloqueio de IP/rota resolve. Por isso as duas camadas se somam.

## O que este repositório **não** faz

- Não bloqueia IP dinâmico, CGNAT nem IP residencial de vítima (nó de proxy sai do IP de quem foi infectado).
- Não substitui remover o app malicioso do aparelho. IP muda; app desativado, não.
- Não é feed de reputação genérico: **entrada só entra com evidência** (conexão observada, string extraída do APK,
  URL de tarefa de push) e com `org`/`asn` conferido para evitar bloquear CDN compartilhada.
- Não faz varredura, ataque ou retaliação. A lista serve para **proteger o próprio aparelho/rede**.

## Estrutura

```
no-on-my-home/
├── data/
│   ├── entries.yaml      fonte da verdade (curada: categoria, ASN, evidência, confiança)
│   └── excluded.yaml     avaliados e não bloqueados, com motivo
├── lists/                geradas — NÃO edite à mão
├── formats/              geradas — NÃO edite à mão
├── tools/
│   ├── build.py          data/*.yaml -> lists/ + formats/
│   ├── check.py          valida schema/formato/duplicatas (roda no CI)
│   └── enrich.py         IP -> YAML com ASN/dono/país (ip-api)
├── docs/
│   ├── COMO-FUNCIONA.md            arquitetura e ciclo de atualização
│   ├── REPLICAR-EM-OUTRO-APARELHO.md  playbook para aparelho novo
│   ├── METODOLOGIA.md              como cada entrada é descoberta e aceita
│   └── CASO-MCD-123.md             o caso real, com provas
├── android/              aplicar no próprio aparelho (via adb root)
├── guard/                APK que aplica sozinho, sobrevive a reboot e se auto-atualiza
└── .github/workflows/    validação automática a cada push
```

## Contribuindo

Abra um PR alterando **`data/entries.yaml`** (nunca `lists/`, `formats/`) e rode:

```bash
python3 tools/check.py && python3 tools/build.py
```

Faltando ASN/dono? `python3 tools/enrich.py <ip>`. Critérios completos em
[`CONTRIBUTING.md`](CONTRIBUTING.md) e [`docs/METODOLOGIA.md`](docs/METODOLOGIA.md).

## Licença

- **Código** (`tools/`, `android/`, workflow): MIT — [`LICENSE`](LICENSE)
- **Dados** (`data/`, `lists/`, `formats/`, `docs/`): CC0 1.0 (domínio público) — [`LICENSE-DATA`](LICENSE-DATA)

Use, copie e derive como quiser; se citar, um link para este repositório basta.

---

### English (short)

`no-on-my-home` is a **curated IP / CIDR / domain blocklist of SDKs that monetize your device behind your back**
(residential-proxy/PCDN "earn" SDKs, silent APK-push servers, aggressive telemetry backends), all discovered in the
field on a cheap Android TV stick. Every entry ships with category, owning org, ASN, confidence and the exact
evidence. Ready-made formats: iptables, ipset, nftables, ufw, AdGuard Home, Pi-hole, dnsmasq, unbound, MikroTik,
pfSense, Windows Firewall, Android. List entries only get merged with evidence — see `docs/METODOLOGIA.md`.

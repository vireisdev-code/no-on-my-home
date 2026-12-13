# Changelog

Formato: [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) · versionamento semântico para a lista
(MAJOR = mudança de critério/formato, MINOR = novas entradas/categorias, PATCH = correções).

## [1.2.0] — 2026-12-12

### Adicionado
- **`docs/COMO-FUNCIONA.md`** — arquitetura completa (fonte da verdade → `tools/` → `formats/` → agente),
  regras de projeto do guard (por que `adbd` local, por que lista vazia não altera nada, cadeia própria),
  tabela "o que acontece em cada situação", custo e limites.
- **`docs/REPLICAR-EM-OUTRO-APARELHO.md`** — playbook em 8 fases para qualquer aparelho: identificação,
  acesso, auditoria com os **5 sinais de canal de abuso**, matriz de decisão (o que desativar e o que nunca
  desativar), limpeza, DNS, bloqueio por IP, verificação com reboot, e como registrar a descoberta aqui.
  Inclui anexo por tipo de aparelho (box aberto, Google TV certificado, Fire TV, projetor, celular) e
  árvore de problemas.

## [1.1.0] — 2026-12-12

### Adicionado
- **`guard/`** — NOMH Guard, APK (~21 KB) que baixa `lists/` deste repositório e aplica no `iptables`
  do próprio aparelho: sincroniza a cada hora (JobScheduler persistido), reaplica no boot
  (`BootReceiver`) e grava `status.txt` com o SHA-256 da lista aplicada.
  Passa pelo `adbd` local porque `no_new_privs` impede apps de usar `su` direto.
  Testado em campo: 27 destinos, regras voltam sozinhas após reboot, adição/remoção de entrada
  no repositório se propaga no ciclo seguinte.
- `docs/METODOLOGIA.md`: nota sobre quem consome a lista (DNS, roteador, agente no aparelho).

## [1.0.0] — 2026-12-12

Primeira versão pública, derivada da auditoria do TV stick **MCD-123** (ver `docs/CASO-MCD-123.md`).

### Adicionado
- 24 IPs em `lists/ips.txt` (backends de push, hospedagem de APK e relays de PCDN).
- 3 faixas CIDR em `lists/cidrs.txt` (`103.247.20.0/24`, `107.151.196.0/23`, `128.14.216.0/24`).
- 15 domínios em `lists/domains.txt` (C2 do `netservice`/`domain`/`titan.edgewise`/`androidsub.processes`).
- 8 exclusões documentadas em `data/excluded.yaml` (Cloudflare, Akamai, GCP, CloudFront, Hetzner/open-meteo, AdGuard DNS, 1.1.1.1).
- Formatos: iptables, ipset, nftables, ufw, AdGuard Home, Pi-hole, dnsmasq, unbound, MikroTik, pfSense, Windows, hosts, Android.
- Ferramentas: `tools/build.py`, `tools/check.py`, `tools/enrich.py`; applier `android/apply.sh`.
- CI de validação a cada push/PR.

### Notas
- Entradas `proxy-relay` são alugadas em nuvem (Alibaba/Tencent/Zenlayer) e podem mudar de dono — revise antes de
  reclamar de falso positivo (ver `docs/METODOLOGIA.md` §7).
- Faixas `/16` ficam fora das listas padrão (`lists/aggressive-cidrs.txt`).

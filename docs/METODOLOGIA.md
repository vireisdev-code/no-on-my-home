# Metodologia — como uma entrada entra (ou não) na lista

Este documento existe para que qualquer pessoa consiga **reproduzir** uma entrada e **contestá-la**. Se um IP aqui
derrubou algo legítimo, isso é bug: abra uma issue.

## 1. Fontes aceitas

| Fonte | Confiança típica | Como se coleta |
|---|---|---|
| Conexão TCP/UDP observada no aparelho (`netstat`, `ss`, pcap) | `high` | `adb shell netstat -tnp` → PID → pacote (`pm list packages -U`) |
| Resolução DNS observada (`getprop net.dns`, `dumpsys dnsresolver`, captura) | `high` | consulta do próprio aparelho + `dig`/`gethostbyname` do PC para o IP final |
| URL de tarefa de push / download dentro do banco do app | `high` | SQLite do app (`TASK_INFO_BEAN`, `DOWN_LOAD_TASK_BEAN`) |
| String de URL/domínio **dentro do APK** (`.dex`, `.so`, `shared_prefs`) | `medium` | `unzip` + regex, ou `strings` no `.so` |
| Configuração do app (`shared_prefs/*.xml`, `config.xml`) | `high` quando é o app falando | leitura direta do arquivo |
| Relato de terceiro sem evidência | **não aceito** | — |

Toda entrada precisa de `evidence` **textual e específica** — "conexão ESTAB da porta local X para o IP:porta Y no
processo Z" vale; "é malicioso" não vale.

## 2. Classificação (`category`)

| `category` | Significado | Exemplo deste repo |
|---|---|---|
| `backend` | comando/controle, heartbeat, geo/DNS de controle | `business.dnsyc.top`, `d.rdnss.cloud` |
| `payload` | hospeda/entrega APK ou configuração | `40.160.50.86:38513` (OVH), `file.tickvid.com` |
| `proxy-relay` | nó para onde o SDK de banda/proxy abre conexão | `43.x` (Tencent/Alibaba), `128.14.216.x` (Zenlayer) |
| `telemetry` | coleta/analytics usada de forma abusiva (não bloqueada por padrão) | — |

## 3. Enriquecimento obrigatório para IP

`org`, `asn`, `country`, `hosting` — via [`tools/enrich.py`](../tools/enrich.py) (ip-api). Serve para três coisas:
1. **evitar falso positivo** (CDN/cloud compartilhada);
2. dar ao usuário a chance de bloquear a faixa inteira se fizer sentido;
3. mostrar o padrão (ex.: todos os relays em AS45102/AS132203).

## 4. Critérios de exclusão (por que não bloqueamos)

Vai para [`data/excluded.yaml`](../data/excluded.yaml) com motivo escrito quando:

- é **CDN/edge compartilhado** (Cloudflare, Akamai, CloudFront, Fastly, Google) — bloquear quebra milhares de sites;
- é **cloud genérica** (Google Cloud, AWS, Azure) sem exclusividade — a menos que a faixa seja dedicada ao serviço;
- é **serviço legítimo que o próprio app do usuário usa** (ex.: resolvedor DNS, API de clima);
- o IP é **nó de saída residencial de vítima** (o SDK usa a conexão de outra pessoa infectada): bloquear não impede o
  SDK de funcionar, só pune terceiros. Nesse caso, bloqueie o **relay/backend**, não o exit node;
- o IP já foi **realocado** (confira `whois`/`org` antes de manter uma entrada antiga).

Se o IP é de CDN mas o **domínio** é do serviço abusivo, a entrada aceita é a versão de domínio com
`action: domain-only` (ex.: `pcdn.titannet.io`, que resolve para CloudFront).

## 5. Níveis de confiança

| `confidence` | Critério |
|---|---|
| `high` | Visto em conexão/DNS no aparelho **e** ligado a um pacote identificado |
| `medium` | String de URL/domínio dentro de APK/config, sem conexão observada |
| `low` | Indício indireto (relato + ASN coerente). **Não entra em `lists/`** por padrão; fica documentado |

## 6. Faixas agressivas

`/16` ou maiores nunca entram nas listas padrão. Vão para `lists/aggressive-cidrs.txt` com aviso explícito.
Justificativa: as faixas usadas pelos serviços de PCDN são de aluguel (Alibaba/Tencent/Zenlayer) e mudam de cliente.

## 7. Ciclo de vida de uma entrada

1. Descoberta → `tools/enrich.py` → PR em `data/entries.yaml`.
2. `tools/check.py` valida (schema, formato, duplicata, faixa privada, `source` existente).
3. `tools/build.py` regenera `lists/` e `formats/`; o CI confirma que estão em dia.
4. Revisão manual: a entrada tem evidência concreta? Algum `excluded.yaml` conflita?
5. **Revisão periódica**: IP de relay muda de dono. Se o `org`/`asn` mudou, a entrada sai ou é reavaliada
   (mitigação: `first_seen` + `docs/CASO-*` com a data).

## 8. O que a lista NÃO pretende ser

- Um feed de reputação geral da internet (para isso existem Spamhaus, AbuseIPDB, etc.).
- Um bloqueio de anúncios (para isso use uma blocklist de ads; este repo é sobre **software que monetiza o aparelho**).
- Uma acusação a empresas: os ASNs listados são **infraestrutura alugada**; o alvo é o **serviço** que a usa.

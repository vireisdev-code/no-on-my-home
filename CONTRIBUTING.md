# Como contribuir

Obrigado por ajudar. Este repositório é pequeno de propósito: **curadoria com evidência**, não volume.

## Regra de ouro

> Você **não** edita `lists/` nem `formats/`. Esses arquivos são gerados. Você edita `data/entries.yaml`.

```bash
git clone https://github.com/vireisdev-code/no-on-my-home
cd no-on-my-home
python3 tools/check.py            # valida o YAML
python3 tools/build.py            # regenera lists/ e formats/
git diff                          # confira o que mudou nas listas
```

## Adicionando uma entrada

1. Colete a evidência (ver [`docs/METODOLOGIA.md`](../docs/METODOLOGIA.md)):
   - conexão observada (`netstat`/pcap) com **PID → pacote**;
   - ou string de URL dentro do APK (`unzip` + regex, `strings no .so`);
   - ou entrada de banco/prefs do app.
2. Enriquça o IP (ASN/dono/país) e cole o resultado em `data/entries.yaml`:

   ```bash
   python3 tools/enrich.py --category proxy-relay --service "app X (SDK Y)" \
       --evidence "ESTAB 10.0.0.2:54321 -> 1.2.3.4:701 (PID 1234/app.x)" 1.2.3.4
   ```
3. Preencha `source:` apontando para um arquivo **existente** do repositório (ex.: `docs/CASO-<algo>.md` com o
   extrato da captura).
4. Rode `check.py` e `build.py`, commit, PR.

## Checklist do PR

- [ ] `python3 tools/check.py` passa sem erro
- [ ] `python3 tools/build.py` rodado e `lists/`/`formats/` commitados junto
- [ ] `evidence` descreve **o que foi visto** (porta, processo, arquivo), não opinião
- [ ] `org`/`asn` conferidos (`tools/enrich.py`)
- [ ] não é CDN/cloud compartilhada — se for, veja o item abaixo
- [ ] se for CDN, use `action: domain-only` (bloqueio por domínio) e explique
- [ ] se for nó residencial de vítima (exit node de proxy), **não** inclua: documente em `excluded.yaml`
- [ ] nada de IP privado, faixa reservada ou curinga de domínio

## Removendo uma entrada (falso positivo)

Abra uma issue com: IP/domínio, o que quebrou, e (se possível) o dono atual via `whois`/ASN. Se o IP mudou de dono ou
virou infraestrutura compartilhada, ele sai de `entries.yaml` e entra em `excluded.yaml` com o motivo — esse histórico
é parte do valor do projeto.

## Estilo

- `value`: IP sem máscara (`1.2.3.4`) ou CIDR canônico (`103.247.20.0/24`) ou domínio raiz sem `www.`
- `service`: `pacote (SDK/o que é)` — ex.: `com.titan.edgewise (Titan Network PCDN)`
- `evidence`: uma frase, no formato `o que / onde / porta`, sem adjetivos
- `category`: `backend` | `payload` | `proxy-relay` | `telemetry`
- `confidence`: `high` (conexão/DNS observado) | `medium` (string no APK) | `low` (indício; não entra em `lists/`)

## Não aceitamos

- Listas compradas/copiadas de terceiros sem verificação.
- Varredura de portas, força bruta, "hackback" ou qualquer ação ofensiva.
- Endereço de pessoa física, exit node residencial, ou qualquer coisa que puna a vítima em vez do serviço.

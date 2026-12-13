# Replicar em outro aparelho — playbook completo

Roteiro para levar o que foi feito no TV stick **MCD-123** para **qualquer outro aparelho**: identificar,
auditar, decidir, limpar, bloquear e registrar a descoberta neste repositório.

Tempo: 30–60 min por aparelho (a auditoria é o que leva tempo; a limpeza é script).

> Princípio: **primeiro observar, depois desligar.** Toda etapa é reversível; nenhuma exige reflash.
> Se o aparelho for de outra pessoa, peça autorização antes de desativar qualquer coisa.

---

## Fase 0 — Identificar o alvo

Anote tudo; isso define o caminho:

```bash
adb connect <IP>:5555
adb shell getprop | grep -E "ro.product.(model|brand|device)|ro.build.(version.release|version.sdk|type|tags)|ro.debuggable|ro.adb.secure"
adb shell getprop ro.product.cpu.abilist          # arm64-v8a? armeabi-v7a?
adb shell settings get secure android_id
```

| Propriedade | Por que importa |
|---|---|
| `ro.build.version.sdk` | API real (29 = Android 10, 30 = 11, 33 = 13…). Builds falsificados são comuns: **confie no sdk** |
| `ro.build.type` | `userdebug`/`eng` = build aberta ⇒ `adb root` e `su` prováveis |
| `ro.build.tags` | `test-keys` = não é firmware de produção |
| `ro.debuggable` | `1` ⇒ root fácil |
| `ro.adb.secure` | vazio ⇒ **adbd sem autenticação** (qualquer um na LAN vira shell) |
| `ro.product.brand` | `google` num stick chinês é firmware *whitelabel* se passando por Android TV |
| `persist.adb.tcp.port` | `5555` ⇒ adb na rede sobrevive a reboot (necessário para o guard) |

**Registre a tela inicial**: `adb exec-out screencap -p > antes.png` (prova do estado original).

---

## Fase 1 — Abrir o acesso

1. **Modo desenvolvedor**: *Configurações → Sistema → Sobre* → toque 7× em **"Android TV OS build"** (em
   celular: "Número da versão").
2. **Depuração USB**: *Opções do desenvolvedor* → ligar.
3. **ADB na rede**: com o cabo USB conectado, `adb tcpip 5555`; depois
   `adb shell setprop persist.adb.tcp.port 5555` (sobrevive a reboot).
   > Em Android 11+ (Chromecast, alguns boxes) a porta 5555 fica fechada: use **Depuração sem fio**
   > (`adb pair <ip:porta> <código>` → `adb connect`), sabendo que o pareamento cai a cada reboot.
4. **Root**: teste `adb root`, depois `adb shell id`. Se não houver, teste
   `adb shell "su 0 id"` (alguns firmwares têm `su` utilizável pelo shell do adb, não por apps).

| Resultado | Estratégia possível |
|---|---|
| `adb root` funciona / `su 0` funciona p/ shell | **tudo**: limpar pacotes, `iptables`, guard |
| Sem root, mas `pm disable-user` funciona | limpar/desativar apps + DNS; sem `iptables` (use firewall de app) |
| Sem root e sem `pm disable-user` | só DNS filtrado + não instalar nada fora da loja |

---

## Fase 2 — Auditar (o coração do trabalho)

### 2.1 Coleta bruta

```bash
mkdir -p audit-<modelo>; cd audit-<modelo>
adb shell dumpsys package                  > dumpsys.txt
adb shell pm list packages -f              > paths.txt
adb shell pm list packages -i -3           > installers.txt      # QUEM instalou cada app de terceiro
adb shell pm list packages -U               > uids.txt            # uid por pacote (1000 = android.uid.system)
adb shell pm list packages -3               > third-party.txt
adb shell netstat -tnp                      > netstat.txt         # conexões agora (precisa root p/ PID)
adb shell ps -A -o PID,PPID,USER,ARGS       > ps.txt
adb shell pm list packages -d               > disabled.txt
adb shell settings get secure enabled_accessibility_services
adb shell settings get secure enabled_notification_listeners
adb shell dumpsys device_policy | head -20
```

### 2.2 Os cinco sinais que denunciam canal de abuso

| # | Sinal | Como detectar | O que significa |
|---|---|---|---|
| 1 | **App de terceiro instalado por outro app** | `pm list packages -i` → installer ≠ `com.android.packageinstaller`/`vending`/`aegon`/`aptoide` | alguém instalou por push/silencioso |
| 2 | **`uid 1000` sem ser sistema** | cruzar `uids.txt` com `pkgFlags` de `dumpsys` (sem `SYSTEM`) | o app roda como o próprio sistema |
| 3 | **`INSTALL_PACKAGES` em app comum** | `dumpsys package <pkg> \| grep INSTALL_PACKAGES` | pode instalar/remover sem perguntar |
| 4 | **Conexões para ASN de cloud em portas altas** | `netstat -tnp` + `tools/enrich.py` nos IPs | nó de proxy/PCDN, C2 ou telemetria |
| 5 | **`libjiagu*.so` / pastas `.jiagu` / nomes `com.android.*` em `/data/app`** | `ls /data/data/<pkg>`, `unzip -l base.apk` | ofuscação e falsificação de nome |

Sinais complementares: receivers `BootReceiver`/`ServiceWatchdogReceiver`/`DauHeartbeatReceiver` repetidos;
`sharedUserId=android.uid.system` em app instalado em `/data/app`; contadores de bytes em `shared_prefs`
(`*_total_down`, `earnsdk*`); `dynamic_url_*` em prefs; `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

### 2.3 Abrir os dados dos suspeitos (root)

```bash
for p in <pacotes>; do
  adb shell "ls -la /data/data/$p/ /data/data/$p/databases /data/data/$p/shared_prefs" 2>/dev/null
  adb shell "cat /data/data/$p/shared_prefs/*.xml"
  mkdir -p "db/$p"; for f in $(adb shell "ls /data/data/$p/databases 2>/dev/null" | tr -d '\r'); do
    adb pull "/data/data/$p/databases/$f" "db/$p/$f"; done
done
```
Leia os SQLite no PC (`python3 -c "import sqlite3; …"`): tabelas com nomes como `TASK_INFO_BEAN`,
`APP_MONITOR_BEAN`, `DOWN_LOAD_TASK_BEAN` revelam **o que foi/o que será instalado** e **o que foi espionado**.

### 2.4 Provar a origem de um app instalado sem permissão

O par definitivo é **`installerPackageName` + hash**:

```bash
adb shell pm list packages -i | grep <app>        # installer=<quem instalou>
adb shell pm path <app>                            # caminho do APK
adb pull <caminho> apk/<app>.apk && md5sum apk/<app>.apk
```
E, no banco do instalador, a URL da tarefa com o **mesmo MD5** — é prova de que o arquivo veio daquele canal.

### 2.5 Descobrir *novos* apps suspeitos em aparelho desconhecido

1. Rode `netstat -tnp` **três vezes** com 5 min de intervalo (processos sobem e descem).
2. Para cada PID, descubra o dono: `pm list packages -U` + `ps`.
3. Ignore o que é do sistema e do Google (`com.google.*`, `com.android.*` em `/system`, `gms`, `adbd`, `netd`).
4. O que sobrar, enriqueça: `python3 tools/enrich.py <ips>` — **cloud barata em portas altas** é o padrão de
   PCDN/proxy; **domínio em `.top/.xyz/.shop/.life`** ou Alibaba/OVH é padrão de push/C2.
5. Abra prefs/DB desses apps (§2.3). Nomes de campo entregam tudo: `heartbeat`, `dynamic_url`, `earn`,
   `blacklist`, `kill`, `total_down`.
6. Confirme o comportamento com reboot: se o app volta sozinho e reconecta, tem `BootReceiver`/watchdog.

---

## Fase 3 — Decidir antes de desligar

| Categoria | Exemplos | Ação |
|---|---|---|
| Canal de push / instalador silencioso | `com.android.netservice`, `com.lssa.service` | **desativar**; guardar APK/DB como prova |
| SDK de venda de banda / proxy | Titan, Honeygain, l-agent, "szbx" | **desativar** e `pm clear` (apaga prefs/contadores) |
| Launcher de anúncios | pacote com `adplayer`/`ads` no nome interno | **desativar** |
| Daemons com watchdog | `*processes`, `*daemon`, `*providers.*` falsos | **desativar** (o watchdog morre com o pacote) |
| App empacotado/ofuscado | `libjiagu*.so` | **desativar**; não tente "limpar" o APK |
| Apps do usuário/lojas | Kodi, VLC, lojas de APK | **manter** (decisão do dono) |
| **Sistema crítico** | `systemui`, `settings`, `inputmethod`, `bluetooth`, `*.tvinput`, `*launcher` original, `telephony` | **nunca desativar** |
| Firmware/OTA do fabricante | `*.update`, `*FOTA*` | desativar **só** se o canal for a origem do problema (o OTA pode repor tudo) |

Antes de desativar algo que parece "do sistema", confira: `dumpsys package <pkg> | grep -E "codePath|sharedUser"`.
`codePath=/data/app/...` + `uid 1000` = **app instalado depois, se passando por sistema** (pode desativar).

---

## Fase 4 — Limpar

```bash
# 1) desativar (reversível: pm enable --user 0 <pkg>)
for p in <lista>; do adb shell "pm disable-user --user 0 $p; am force-stop $p"; done

# 2) remover o que não é do sistema
adb shell pm uninstall --user 0 <app-instalado-sem-permissao>

# 3) apagar dados (tokens, filas, contadores) — irrelevante para malware, não para você
for p in <lista>; do adb shell "pm clear $p"; done

# 4) apagar payloads em fila
adb shell "rm -f /sdcard/Android/data/<pkg>/cache/APP/*.apk /sdcard/Android/data/<pkg>/cache/APP/*.tmp"

# 5) conferir processos e conexões (deve sobrar só o legítimo)
adb shell "ps -A -o PID,USER,NAME | grep -Ei 'netservice|domain|lssa|androidsub|daemon|processes'"
adb shell netstat -tnp | grep ESTAB
```

**Remover da imagem (`/system`)** só se: `getprop ro.boot.veritymode` **vazio** e `/` montado `ext4`.
Aí: `pm uninstall <pkg>` (tira a atualização em `/data/app`) → `mount -o rw,remount /` → **renomear**
`x.apk` → `x.apk.disabled` → `sync` → `mount -o ro,remount /` → **reiniciar e verificar**.
Renomear (em vez de apagar) mantém a reversão num `mv` e evita partição inconsistente.

---

## Fase 5 — DNS filtrado (vale para a casa toda ou só o aparelho)

```bash
# Android: Private DNS (DNS-over-TLS), sobrevive a reboot
adb shell "settings put global private_dns_mode hostname"
adb shell "settings put global private_dns_specifier dns.adguard.com"      # ou dns-family.adguard.com
adb shell "dumpsys dnsresolver | grep -E 'Private DNS mode|status\{'"      # STRICT + 4x success
adb shell "ping -c1 -W4 ad.doubleclick.net"                                 # 127.0.0.1 = bloqueando
```

Lembre: **DNS não bloqueia IP literal** (é assim que os APKs do canal eram baixados). Precisa da Fase 6.

---

## Fase 6 — Bloqueio por IP no aparelho

Duas opções, ambas usando este repositório:

**A) Agente automático (Android com adb local sem chave)** — recomendado:

```bash
bash guard/build.sh && adb install -r guard/NomhGuard.apk
adb shell am broadcast -n io.nomh.guard/.CmdReceiver -a io.nomh.guard.SYNC
adb shell cat /sdcard/Android/data/io.nomh.guard/files/status.txt
```

**B) Manual, agora (qualquer Android com root)**:

```bash
bash android/apply.sh <IP>            # aplica lists/ips.txt + cidrs.txt
bash android/apply.sh <IP> --clear    # remove
```
Reaplique após cada reboot (regras de `iptables` são voláteis) ou agende no PC.

**C) Aparelho sem root** → firewall de app (VPN local, ex. NetGuard/RethinkDNS) importando `lists/ips.txt`,
ou só DNS filtrado.

---

## Fase 7 — Verificar e provar

```bash
adb reboot
# depois do boot, SEM tocar em nada:
adb shell "su 0 iptables -w -S NOMH | wc -l"      # regras voltaram?
adb shell "pm list packages -d"                     # os desativados continuam?
adb shell "ps -A -o NAME | grep -Ei '<suspeitos>'"  # vazio
adb shell netstat -tnp | grep ESTAB                 # só tráfego legítimo
adb exec-out screencap -p > depois.png              # comparar com antes.png
adb logcat -b crash -d                              # vazio
```

Teste funcional do bloqueio (contador do `iptables` deve subir):
```bash
adb shell "su 0 iptables -w -L NOMH -n -v | grep <ip-bloqueado>"
adb shell "ping -c1 -W3 <ip-bloqueado>"      # 100% loss
adb shell "su 0 iptables -w -L NOMH -n -v | grep <ip-bloqueado>"   # pkts 0 -> 1
```
E confirme que o normal continua: `ping google.com`, o app de TV do dono, a loja.

---

## Fase 8 — Registrar a descoberta no repositório

Por aparelho novo, crie `docs/CASO-<modelo>.md` com: identificação, o que instalou sem permissão (com o
`installer` e o hash), os SDKs de banda encontrados, as conexões observadas (IP:porta + processo) e o que
foi feito. Depois, para cada destino novo:

```bash
python3 tools/enrich.py --category proxy-relay --service "app X (SDK Y)" \
        --evidence "ESTAB 10.0.0.2:1234 -> 1.2.3.4:701 (PID/app.x)" 1.2.3.4
# colar em data/entries.yaml com source: docs/CASO-<modelo>.md
python3 tools/check.py && python3 tools/build.py && git commit -am "feat: <app>"
```

Isso faz o bloqueio chegar a **todos** os aparelhos que já usam o guard — sem tocar em cada um.

---

## Anexo A — Por tipo de aparelho

| Tipo | O que muda |
|---|---|
| **TV box/stick com firmware aberto** (o caso MCD-123: `userdebug`, `test-keys`, `ro.adb.secure` vazio) | tudo funciona. O agente se aplica. Não deixe a porta 5555 exposta fora da LAN: não há senha |
| **Google TV/Android TV certificado** (Chromecast, onn., Sony, TCL) | sem `adb root`; `su` não existe. Faça limpeza via `pm disable-user` (funciona em muitos), DNS e firewall de app. Wireless debugging cai a cada reboot |
| **Fire TV (Fire OS)** | root inexistente; `pm disable-user` funciona para vários apps; `settings put global private_dns_*` funciona; bloqueio por IP só com VPN local |
| **Projetor Android (HY300 e similares)** | mesma família de firmware dos boxes; muitos com `su`. Cuidado: desativar app de keystone/autofoco pode inutilizar a imagem |
| **Celular Xiaomi/Realme etc.** | `MIUI` bloqueia `pm disable-user` em apps de sistema sem root; foque em DNS + remover apps instalados por push (`installer` ≠ loja) |
| **Roteador/ONT do provedor** | não é Android: use `formats/mikrotik.rsc`/`pfsense-alias.txt`/alias de IP, ou o DNS dele |

## Anexo B — Árvore de problemas

| Sintoma | Causa provável | Ação |
|---|---|---|
| `cannot connect ... 10061` | depuração desligada ou porta fechada | religar dev mode; `adb tcpip 5555`; Android 11+ → wireless pairing |
| `adb [10061]` mas USB funciona | adbd só em USB | `adb tcpip 5555` + `persist.adb.tcp.port` |
| `su: invalid uid/gid '-c'` | `su` do firmware não aceita `-c` | `su 0 <cmd>` |
| app recebe `su: not allowed` | `no_new_privs` do Android | usar adbd local (guard) ou executar pelo PC |
| `pm disable-user` → `not allowed` | pacote protegido pelo fabricante | root/`pm disable` noutro usuário, ou ignore (DNS cobre) |
| desativei algo e a TV ficou estranha | dependência oculta | `pm enable --user 0 <pkg>` (ordem inversa) e reinicie |
| tela preta após trocar a home | home nova não subiu | `pm enable --user 0 <launcher original>` + `input keyevent HOME` |
| sem internet após mexer em DNS | `private_dns_mode=hostname` sem resposta | `settings put global private_dns_mode off` |
| guard com `ERRO` e regras 0 | `adbd` não escutando em 5555 | `adb tcpip 5555`; conferir `persist.adb.tcp.port` |
| guard aplica mas nada bloqueia | tráfego IPv6 | regras em `ip6tables` (não coberto hoje) |

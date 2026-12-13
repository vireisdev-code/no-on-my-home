# Caso MCD-123 — TV stick Android que instalava apps sozinho e vendia banda

Resumo técnico do caso que originou esta lista. Auditoria em **2026-12-12** em um TV stick Android TV
(`ro.product.model=MCD-123`, `ro.product.device=titan-p1`, SoC Allwinner, Android 10 real/`sdk 29`,
build `eng` `userdebug` `test-keys`, `ro.adb.secure` vazio). O laudo completo (com dumps, bancos SQLite e APKs)
fica no computador do autor; tudo o que sustenta as entradas está resumido aqui.

## 1. Como descobrimos o problema

O dono notou o app **ZAPPtv** (`com.yyt.zapptv`) instalado sem ter pedido. A pergunta era "quem instalou?", e a
resposta estava no campo `installerPackageName`:

```
$ adb shell pm list packages -i | grep zapptv
package:com.yyt.zapptv  installer=com.android.netservice
```

`com.android.netservice` é **app de sistema** (`/system/app/netserevice-release/`) rodando como
`sharedUserId=android.uid.system` (uid 1000). Ou seja: o instalador não foi o Google Play, nem o usuário, nem um
PC na rede — foi um componente do firmware.

## 2. A prova de que o ZAPPtv veio desse canal

O app guarda a fila de tarefas de push em SQLite (`/data/data/com.android.netservice/databases/sofa-db`):

```sql
-- tabela TASK_INFO_BEAN
(2, 1, 691, 1794882309856,
 'http://40.160.50.86:38513/ib01/zapptv-v1.0.33-202611041202_1794882249524.apk',
 'application/vnd.android.package-archive', 2,        -- STATUS=2 (instalada)
 'zapptv-v1.0.33-202611041202.apk',
 '9ad005ca1ddc237377d03a0a1502e1b0', 13545029)
```

E o APK instalado no aparelho tinha **exatamente** esse MD5 e esse tamanho:

```
$ adb shell pm path com.yyt.zapptv   -> /data/app/com.yyt.zapptv-...==/base.apk
$ md5sum base.apk                    -> 9ad005ca1ddc237377d03a0a1502e1b0
$ stat -c %s base.apk                -> 13545029
```

Outras tarefas na mesma fila: `Asistant_2.0.1-release.apk` (`file.tickvid.com/push/`), `SettingAssistant v1.2.3`,
`Domain-1.0.6` e `BackUp-2.0` (OVH `40.160.11.26:38513`, `135.148.233.189:38513`).

## 3. O controlador (`com.android.netservice`, uid 1000)

`shared_prefs/config.xml`:

```
CONFIG_DOMAINNAME            business.dnsyc.top        -> 47.88.27.122 / 47.251.105.207 (Alibaba)
CONFIG_HEARTBEAT_DOMAINNAME  heartbeat.dnsyc.top       -> 47.251.69.129
SYSYTEM_TOKEN                (JWT cifrado)
DEVICE_CPUID / MAC           24621f9201081465… / 9C:00:D3:75:45:89
HERAT_INTERVAL_TIME          1800000        (heartbeat 30 min)
APPRUNING_INTERVAL_TIME      300000         (poda de apps a cada 5 min)
CHECKBLACKLIST_INTERVAL_TIME  …              (lista de apps a matar)
KILLCBLACKLIST_LASTTIME      …
```

Tabelas do banco: `TASK_INFO_BEAN` (o que baixar), `APP_CONFIG_BEAN` (o que instalar/abrir/auto-iniciar),
`APP_MONITOR_BEAN` (**quais apps o dono abriu** — registrou `io.freemytv` e `com.ttxapps.wifiadb`),
`DEVICE_MONITOR_BEAN`, `RECORD_EVENT_BEAN` (MAC + CPUID + conteúdo), `BLACK_APP_MONITOR_BEAN`,
`ADS_INFO_BEAN`, `SHORTCUT_INFO_BEAN`.

Permissões pedidas: `INTERNET`, `CHANGE_WIFI_STATE`, `SYSTEM_ALERT_WINDOW`, `KILL_BACKGROUND_PROCESSES`,
`REQUEST_INSTALL_PACKAGES`, `DISABLE_KEYGUARD`.

## 4. Cadeia de instalação observada

```
netservice (uid 1000) ──► androidsub.processes (uid 1000, APK empacotado com 360 Jiagu, backend api-v1.pixelmind.vip)
                          └─► providers.downloadprocess (uid 1000) ──► wbd.streamdaemon (uid 1000)
netservice ──► lssa.service (INSTALL_PACKAGES + DELETE_PACKAGES) ──► systemguard.android (SDK Honeygain),
                                                                    hopper.rsshub.stb (uid 1000)
netservice ──► android.domain (atualizou o próprio netservice 3.4.0 → 3.6.0)
netservice ──► apex.ui.launcher (`com.cy.adplayer`, launcher de anúncios, INSTALL_PACKAGES)
netservice ──► soft.backup (uid 1000) · titan.edgewise · yyt.zapptv
```

## 5. Venda de banda (o outro problema)

Quatro SDKs distintos rodando ao mesmo tempo:

| Pacote | SDK | Evidência |
|---|---|---|
| `com.titan.edgewise` | **Titan Network** (PCDN) | `dynamic_url_TERMUX` → `pcdn.titannet.io`; binários `client-arm32-0307-ak --uuid=…`, `bn8_latest`; contadores `client-arm32-0307-ak_total_down=511286310669` (**~511 GB**), `…_total_up=6164328698`, `earnsdk-*` |
| `com.systemguard.android` | **Honeygain** | receiver `com.honeygain.vobler.lib.BootReceiver` |
| `com.androidsub.processes` | **l-agent / VPN** | banco `mainp.db`: `vpn_api_perr_success`, `perr.l-agent.me`; `libjiagu*.so` (anti-análise) |
| `com.core.rss` | **"szbx"** | `libszbx_sdk.so`, `com.example.szbxsdk.*`, **16 conexões ESTAB** simultâneas |

`netstat -tnp` no momento da auditoria (extrato real):

```
43.116.106.73:156    43.116.71.191:182   43.159.147.245:123/209   43.173.109.64:176   (com.core.rss)
43.116.69.52:149     43.102.227.139:145  101.47.136.26:180        43.117.144.161:166  (com.core.rss)
43.116.44.83:119     43.102.3.250:110    43.102.213.84:151        43.102.25.44:160    (com.core.rss)
145.223.161.51:152   150.109.14.11:170   208.92.158.20:443        104.21.82.57:443    (com.core.rss)
117.55.199.202:41001                                              (client-arm32-0307-ak / Titan)
128.14.216.x:9919    (androidsub)         107.151.196/197.x:701-702, 103.247.20.x:19000 (downloadprocess/streamdaemon)
```

## 6. O aparelho era aberto por design

```
ro.build.type            userdebug        ro.build.tags     test-keys
ro.debuggable            1                /system/xbin/su   presente
ro.adb.secure            (vazio)          -> adbd NÃO pede chave: qualquer host da LAN vira root
```

Consequência: o canal de push podia ser comandado por qualquer um que alcançasse a porta 5555 na mesma rede.

## 7. O que foi feito (e por que a lista existe)

1. **Desativados** (`pm disable-user`) 14 pacotes do canal + 2 lojas paralelas; `com.yyt.zapptv` removido.
2. `pm clear` em todos (apagou token, fila de tarefas e histórico de apps abertos).
3. `netservice` **removido da imagem** (`pm uninstall` da atualização + `mv` do APK em `/system/app`), validado com
   reboot: o pacote deixou de existir.
4. **AdGuard DNS** fixo por Private DNS (DoT), persistente.
5. **Bloqueio de destino** no próprio aparelho — é o que este repositório entrega, porque o dono **não tem acesso ao
   roteador**.

## 8. Por que as entradas de `proxy-relay` são faixas e não IPs isolados

Os relays dos SDKs de PCDN são alugados em nuvem (AS45102 Alibaba, AS132203 Tencent, AS21859/AS62610 Zenlayer) e
mudam de endereço com frequência. Por isso:

- IPs isolados: guardados como `ipv4` (evidência histórica + bloqueio imediato);
- faixas `/24` e `/23` observadas: guardadas como `cidr`;
- faixas grandes (`/16`): só em `lists/aggressive-cidrs.txt`, com aviso.

E o oposto também vale: o IP residencial de quem está infectado (exit node) **não** é bloqueado — ver
`docs/METODOLOGIA.md` §4.

## 9. Reproduzindo uma investigação parecida

```bash
adb connect <IP>:5555
adb root
adb shell dumpsys package            > dumpsys.txt
adb shell pm list packages -i -3     > installers.txt     # installer=... revela quem instalou
adb shell pm list packages -U        > uids.txt           # uid 1000 = android.uid.system
adb shell netstat -tnp               > netstat.txt        # quem fala com onde agora
adb shell "ls /data/data/<pkg>/databases /data/data/<pkg>/shared_prefs"
python3 tools/enrich.py <ips-do-netstat>
```

Sinais que valem abrir investigação: app de terceiro com `installerPackageName` de outro app (não
`com.android.packageinstaller`/Play Store); `uid 1000` sem `pkgFlags SYSTEM`; `INSTALL_PACKAGES` concedido a app
que não é de sistema; conexões simultâneas para dezenas de portas altas em ASN de cloud chinês; `libjiagu*.so`.

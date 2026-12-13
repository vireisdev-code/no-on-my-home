# NOMH Guard — o agente que mantém o bloqueio vivo no aparelho

APK pequeno (~21 KB) que **baixa esta lista do GitHub, aplica no `iptables` do próprio aparelho,
reaplica no boot e se atualiza sozinho**.

Existe porque, sem acesso ao roteador, o bloqueio precisa morar no aparelho — e regras de `iptables`
**vivem só na memória**: qualquer reboot apaga tudo (foi exatamente o que o firmware malicioso
explorava com os `BootReceiver` dele).

## Como funciona

```
        .----------- a cada 1 hora (JobScheduler) -----------.
        |                                                    |
  [ BootReceiver ] ---> agenda job imediato no boot           |
        |                                                    v
        |                                        +-----------------------+
        '--------------------------------------> |  SyncJobService       |
                                                 |  1. baixa lists/ips   |
                                                 |     e lists/cidrs     |
                                                 |     (HTTPS, 2 arquivos)|
                                                 |  2. valida linhas     |
                                                 |  3. monta apply.sh    |
                                                 |  4. adb local (5555)  |
                                                 |     -> su 0 sh ...    |
                                                 |  5. grava status.txt  |
                                                 +-----------------------+
                                                            |
                                          iptables -N NOMH, -A ... -j DROP
                                          OUTPUT/FORWARD -> -j NOMH
```

Se o download falhar ou vier uma lista vazia, **as regras atuais são preservadas** (nunca se
bloqueia nada por engano nem se desbloqueia tudo por um erro de rede).

### Por que passa pelo `adbd` local em vez de chamar `su` direto

O Android marca todo processo de app com `no_new_privs`, então o kernel **ignora o bit setuid** do
`su`: um app que executa `/system/xbin/su` continua com o uid do app e recebe `su: not allowed`.
O que **funciona** é o caminho que o adbd usa: `adbd` roda como `shell`, e `shell` pode usar `su 0`.
Por isso o guard fala ADB com `127.0.0.1:5555` (implementação própria em `AdbLocal.java`, ~150 linhas).

Requisitos no aparelho:

| Requisito | Como verificar |
|---|---|
| ADB na rede ligado e persistente | `getprop persist.adb.tcp.port` → `5555` |
| `ro.adb.secure` vazio (ADB sem chave) | `getprop ro.adb.secure` → vazio |
| `su` funcional para o shell | `adb shell "su 0 id"` → `uid=0(root)` |

Testado em **TV stick MCD-123** (Android TV, build `userdebug`, Android 10/`sdk 29`).

## Compilar

```bash
export ANDROID_HOME=/caminho/do/android-sdk     # build-tools 34 + platforms;android-34
export JAVA_HOME=/caminho/do/jdk-17
bash guard/build.sh                             # -> guard/NomhGuard.apk
```

Sem Gradle: `aapt2 -> javac -> d8 -> zipalign -> apksigner`, igual ao resto do projeto.
A chave fica em `guard/nomh.keystore` (não versionada) — **guarde-a**: atualizações do agente
precisam da mesma chave para instalar por cima.

## Instalar e usar

```bash
adb install -r guard/NomhGuard.apk

# aplicar agora
adb shell am broadcast -n io.nomh.guard/.CmdReceiver -a io.nomh.guard.SYNC

# ver o estado (também aparece no app, na tela inicial)
adb shell cat /sdcard/Android/data/io.nomh.guard/files/status.txt
adb logcat -s NomhGuard

# conferir as regras no kernel
adb shell "su 0 iptables -w -S NOMH | head -5"
adb shell "su 0 iptables -w -S NOMH | wc -l"     # 1 (cadeia) + N destinos
```

Saída esperada no `status.txt`:

```
resultado: OK | 27 destinos de https://raw.githubusercontent.com/vireisdev-code/no-on-my-home/main/ | regras=28
sha da lista: 661e85c6078acff17c63a21ebc38c7aad97a2c35d3a2ff38bf8aec94d5a57f71
```

## Testes que este agente passou (2026-12-12)

| Teste | Resultado |
|---|---|
| Sync manual (broadcast) | 27 destinos → 28 linhas na cadeia |
| **Reboot** | regras voltaram **sozinhas** ~50 s após `sys.boot_completed` (nenhum comando externo) |
| **Lista cresce no GitHub** | IP novo publicado num branch apareceu em ~15 s após sincronizar (29 regras) |
| **Lista encolhe** | voltando para `main`, o IP de teste saiu (28 regras) |
| Bloqueio real | contador do `iptables` foi de 0 → 1 pacote ao tentar o C2; `ping` 100% perdido |
| Internet normal | `google.com` e `api.open-meteo.com` (clima do Free My TV) continuam respondendo |

## Configuração

| Broadcast | Para quê |
|---|---|
| `-a io.nomh.guard.SYNC` | sincroniza agora |
| `-a io.nomh.guard.STATUS` | escreve o estado no logcat |
| `-a io.nomh.guard.CONFIG --es base <url>` | troca a origem da lista (fork, branch de teste, espelho) — sempre com `/` no fim |

Sempre com `-n io.nomh.guard/.CmdReceiver` (broadcast explícito; o Android 8+ não entrega
broadcast implícito para apps em background).

## Custo

- 2 requisições HTTPS por hora (~1,4 KB) = **~35 KB/dia**. Nada de bateria: job de rede, sem serviço
  em primeiro plano, sem wake lock.
- 1 execução de `su` + ~28 regras de `iptables` por ciclo, em ~700 ms.

## Limites honestos

- **Não é um firewall de verdade**: bloqueia destino por IP/CIDR (IPv4). IPv6 exigiria `ip6tables`.
- Depende do `adbd` local estar escutando. Se um dia o `persist.adb.tcp.port` for removido, o agente
  para de conseguir root e o `status.txt` passa a mostrar `ERRO | ... Connection refused`.
- A confiança é **no repositório**: o agente obedece ao que está em `lists/`. Se a conta do GitHub for
  comprometida, a lista também é. Mitigação: `CONFIG` permite apontar para um espelho seu, e cada
  `status.txt` mostra o SHA-256 da lista aplicada.
- Se o fabricante empurrar uma atualização de firmware que restaure os apps do canal, o guard não
  reinstala nada — ele só bloqueia destinos. A limpeza de pacotes tem de ser refeita (ver
  `../android/README.md` e o guia do projeto).

## Desinstalar

```bash
adb shell "su 0 sh -c 'for H in OUTPUT FORWARD; do iptables -w -D \$H -j NOMH; done; iptables -w -F NOMH; iptables -w -X NOMH'"
adb uninstall io.nomh.guard
```
